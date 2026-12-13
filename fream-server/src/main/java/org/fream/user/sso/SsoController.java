package org.fream.user.sso;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.authentication.JwtUtils;
import org.fream.mediamanagement.Media;
import org.fream.mediamanagement.MediaCategory;
import org.fream.mediamanagement.MediaServiceInterface;
import org.fream.mediamanagement.MultipartFileUpload;
import org.fream.user.User;
import org.fream.user.sso.dto.SsoProviderForm;
import org.fream.user.sso.dto.SsoProviderPublicDto;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.StreamUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Controller for SSO Provider management and OpenID Connect login flow
 */
@RestController
@Slf4j
@RequestMapping("/api/sso")
public class SsoController {

    private final SsoProviderServiceInternal ssoProviderService;
    private final SsoAccountConverterInterface ssoAccountConverter;
    private final MediaServiceInterface mediaService;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final JwtUtils jwtUtils;

    // Temporary in-memory store for completed desktop client logins, keyed by state
    private final Map<String, Map<String, Object>> pendingClientLogins = new java.util.concurrent.ConcurrentHashMap<>();


    private final org.fream.permission.RoleService roleService;

    /**
     * Helper Method: Changed, added or removed mappings may only name roles the actor may assign
     * An SSO manager must not map a group to the admin role, unchanged mappings of someone higher are fine
     * @param providerId: UUID provider, null for new
     * @param form: SsoProviderForm
     * @param request: HttpServletRequest of the admin
     */
    private void requireMappableRoles(UUID providerId, SsoProviderForm form, jakarta.servlet.http.HttpServletRequest request) {
        if (form.roleMappings() == null) return;
        java.util.Set<SsoRoleMapping> before = providerId == null ? java.util.Set.of()
                : ssoProviderService.findById(providerId).filter(SsoProviderEntity.class::isInstance)
                        .map(p -> (java.util.Set<SsoRoleMapping>) new java.util.HashSet<>(((SsoProviderEntity) p).getRoleMappings()))
                        .orElse(java.util.Set.of());
        java.util.Set<SsoRoleMapping> after = new java.util.HashSet<>();
        for (SsoRoleMapping m : form.roleMappings()) {
            if (m != null && m.group() != null && m.roleId() != null) after.add(new SsoRoleMapping(m.group().trim(), m.roleId()));
        }
        java.util.Set<UUID> changed = new java.util.HashSet<>();
        before.stream().filter(m -> !after.contains(m)).forEach(m -> changed.add(m.roleId()));
        after.stream().filter(m -> !before.contains(m)).forEach(m -> changed.add(m.roleId()));
        // deleted roles in old mappings: nothing to check
        changed.removeIf(id -> roleService.findAll().stream().noneMatch(r -> r.getId().equals(id)) && before.stream().anyMatch(m -> m.roleId().equals(id)));
        roleService.requireAssignable(jwtAuthenticationFilter.getCurrentUserUUID(request), changed);
    }

    public SsoController(SsoProviderServiceInternal ssoProviderService,
                         SsoAccountConverterInterface ssoAccountConverter,
                         MediaServiceInterface mediaService,
                         JwtAuthenticationFilter jwtAuthenticationFilter, JwtUtils jwtUtils,
                         org.fream.permission.RoleService roleService) {
        this.roleService = roleService;
        this.ssoProviderService = ssoProviderService;
        this.ssoAccountConverter = ssoAccountConverter;
        this.mediaService = mediaService;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.jwtUtils = jwtUtils;
    }

    /**
     * Get all enabled SSO Providers for the login screen
     */
    @GetMapping("/providers/public")
    public ResponseEntity<?> getPublicProviders() {
        List<SsoProviderPublicDto> dtos = ssoProviderService.findAllEnabled().stream()
                .map(p -> new SsoProviderPublicDto(p.getId(), p.getName(), p.getBannerMediaId()))
                .toList();
        return ResponseEntity.ok(dtos);
    }

    /**
     * Stream SSO banner image on the login screen, unauthenticated
     */
    @GetMapping("/banner/{mediaId}")
    public void streamPublicBanner(@PathVariable UUID mediaId, HttpServletResponse response) {
        try {
            Optional<? extends Media> mediaOpt = mediaService.findById(mediaId);
            if (mediaOpt.isEmpty() || mediaOpt.get().getCategory() != MediaCategory.OTHER) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND, "Banner not found.");
                return;
            }

            Media media = mediaOpt.get();
            Path filePath = mediaService.getPhysicalPath(media);
            if (!Files.exists(filePath)) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND, "Banner file not found on disk.");
                return;
            }

            response.setContentType(media.getMimeType() != null ? media.getMimeType() : MediaType.IMAGE_PNG_VALUE);
            try (InputStream in = new FileSystemResource(filePath).getInputStream()) {
                StreamUtils.copy(in, response.getOutputStream());
            }
        } catch (Exception e) {
            log.error("Failed to stream SSO banner {}", mediaId, e);
        }
    }

    /**
     * Generate the OpenID authorization URL for redirecting the user
     */
    @GetMapping("/authorize/{providerId}")
    public ResponseEntity<?> getAuthorizationUrl(@PathVariable UUID providerId,
                                                 @RequestParam String redirectUri,
                                                 @RequestParam(required = false) String state) {
        try {
            String effectiveState = (state != null && !state.isBlank()) ? state : UUID.randomUUID().toString();
            String url = ssoAccountConverter.buildAuthorizationUrl(providerId, redirectUri, effectiveState);
            return ResponseEntity.ok(Map.of(
                    "authorizationUrl", url,
                    "state", effectiveState
            ));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(e.getMessage());
        } catch (Exception e) {
            log.error("Failed to build SSO authorization URL for provider {}", providerId, e);
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Failed to initialize SSO login: " + e.getMessage());
        }
    }

    /**
     * Handle OIDC callback code exchange and convert/authenticate internal User
     */
    @PostMapping("/callback/{providerId}")
    public ResponseEntity<?> handleCallback(@PathVariable UUID providerId,
                                            @RequestParam String code,
                                            @RequestParam String redirectUri) {
        try {
            User internalUser = ssoAccountConverter.authenticateWithCode(providerId, code, redirectUri);

            long expiresAt = jwtUtils.getExpirationTime();
            String token = jwtUtils.generateToken(internalUser.getId(), internalUser.getUsername(), expiresAt);

            return ResponseEntity.ok(Map.of(
                    "token", token,
                    "expiresAt", expiresAt,
                    "userId", internalUser.getId()
            ));
        } catch (org.fream.permission.PermissionException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getCode(), "message", e.getMessage()));
        } catch (Exception e) {
            log.error("SSO callback authentication failed for provider {}", providerId, e);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("SSO Authentication failed: " + e.getMessage());
        }
    }

    /**
     * Admin: List all SSO Providers including full configuration
     */
    @GetMapping("/providers")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_SSO)
    public ResponseEntity<?> getAllProviders() {
        return ResponseEntity.ok(ssoProviderService.findAll());
    }

    /**
     * Admin: Create a new SSO Provider
     */
    @PostMapping("/provider/create")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_SSO)
    public ResponseEntity<?> createProvider(@RequestBody SsoProviderForm form, jakarta.servlet.http.HttpServletRequest request) {
        requireMappableRoles(null, form, request);
        try {
            SsoProvider created = ssoProviderService.createProvider(form);
            return ResponseEntity.ok(created);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (Exception e) {
            log.error("Error creating SSO provider", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Failed to create SSO provider");
        }
    }

    /**
     * Admin: Update an existing SSO Provider
     */
    @PostMapping("/provider/{providerId}/edit")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_SSO)
    public ResponseEntity<?> updateProvider(@PathVariable UUID providerId, @RequestBody SsoProviderForm form,
                                            jakarta.servlet.http.HttpServletRequest request) {
        requireMappableRoles(providerId, form, request);
        try {
            SsoProvider updated = ssoProviderService.updateProvider(providerId, form);
            return ResponseEntity.ok(updated);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(e.getMessage());
        } catch (Exception e) {
            log.error("Error updating SSO provider {}", providerId, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Failed to update SSO provider");
        }
    }

    /**
     * Admin: Delete an SSO Provider
     */
    @DeleteMapping("/provider/{providerId}/delete")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_SSO)
    public ResponseEntity<?> deleteProvider(@PathVariable UUID providerId) {
        try {
            ssoProviderService.deleteProvider(providerId);
            return ResponseEntity.ok("SSO Provider deleted successfully");
        } catch (Exception e) {
            log.error("Error deleting SSO provider {}", providerId, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Failed to delete SSO provider");
        }
    }

    /**
     * Admin: Upload and set a banner image, MediaCategory.OTHER for an SSO Provider
     */
    @PostMapping("/provider/{providerId}/banner")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_SSO)
    public ResponseEntity<?> uploadBanner(@PathVariable UUID providerId,
                                          @RequestParam("file") MultipartFile file,
                                          HttpServletRequest request) {
        UUID currentUserUUID = jwtAuthenticationFilter.getCurrentUserUUID(request);
        if (currentUserUUID == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("User not authenticated!");
        }

        try {
            UUID mediaId = ssoProviderService.updateProviderBanner(providerId, MultipartFileUpload.of(file), currentUserUUID);
            return ResponseEntity.ok(Map.of("bannerMediaId", mediaId));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(e.getMessage());
        } catch (Exception e) {
            log.error("Failed to upload banner for SSO provider {}", providerId, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Failed to upload banner: " + e.getMessage());
        }
    }

    /**
     * Admin: Remove the banner from an SSO Provider
     */
    @DeleteMapping("/provider/{providerId}/banner")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.ADMIN_SSO)
    public ResponseEntity<?> removeBanner(@PathVariable UUID providerId) {
        try {
            ssoProviderService.removeProviderBanner(providerId);
            return ResponseEntity.ok("Banner removed successfully");
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(e.getMessage());
        } catch (Exception e) {
            log.error("Failed to remove banner for SSO provider {}", providerId, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Failed to remove banner");
        }
    }

    /**
     * Public OIDC callback endpoint for desktop/Tauri clients
     * Exchanges the code, stores the JWT under the state key, and renders a closeable HTML page
     */
    @GetMapping(value = "/client-callback", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> handleClientBrowserCallback(@RequestParam(required = false) String code,
                                                              @RequestParam(required = false) String state,
                                                              @RequestParam(required = false) String error,
                                                              HttpServletRequest request) {
        if (error != null || code == null || state == null || !state.contains(":")) {
            if (state != null) {
                pendingClientLogins.put(state, Map.of("error", error != null ? error : "Invalid callback parameters"));
            }
            return ResponseEntity.badRequest().body(buildCallbackHtml("Login Failed", "Authentication failed or was cancelled. You can close this window."));
        }

        try {
            UUID providerId = UUID.fromString(state.split(":")[0]);
            String redirectUri = request.getRequestURL().toString();

            User internalUser = ssoAccountConverter.authenticateWithCode(providerId, code, redirectUri);
            long expiresAt = jwtUtils.getExpirationTime();
            String token = jwtUtils.generateToken(internalUser.getId(), internalUser.getUsername(), expiresAt);

            pendingClientLogins.put(state, Map.of(
                    "status", "success",
                    "token", token,
                    "expiresAt", expiresAt,
                    "userId", internalUser.getId().toString()
            ));

            return ResponseEntity.ok(buildCallbackHtml("Login Successful", "You are now logged in to Fream. You can close this tab and return to the app."));
        } catch (org.fream.permission.PermissionException e) {
            // Refused on purpose, locked, no role, no new users, no group: the client shows the reason by its code
            pendingClientLogins.put(state, Map.of("status", "error", "error", e.getMessage(), "code", e.getCode()));
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(buildCallbackHtml("Login Refused", e.getMessage() + ". You can close this window."));
        } catch (Exception e) {
            log.error("Desktop SSO callback failed", e);
            pendingClientLogins.put(state, Map.of("status", "error", "error", e.getMessage()));
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(buildCallbackHtml("Login Failed", "SSO authentication failed: " + e.getMessage()));
        }
    }

    /**
     * Public polling endpoint for the Tauri client to retrieve its JWT token after browser login
     */
    @GetMapping("/client-poll")
    public ResponseEntity<?> pollClientLogin(@RequestParam String state) {
        Map<String, Object> result = pendingClientLogins.remove(state);
        return ResponseEntity.ok(Objects.requireNonNullElseGet(result, () -> Map.of("status", "pending")));
    }

    /**
     * Helper Method: Page shown after the login callback
     * @param title: String
     * @param message: String
     * @return String HTML
     */
    private String buildCallbackHtml(String title, String message) {
        return """
                <!DOCTYPE html>
                <html>
                <head><meta charset="UTF-8"><title>%s - Fream</title></head>
                <body style="background:#181a21">
                    <div>
                        <h2 style="margin-top:0;color:#ffffff;">%s</h2>
                        <p style="color:#ffffff">%s</p>
                        <script>setTimeout(() => window.close(), 3000);</script>
                    </div>
                </body>
                </html>
                """.formatted(title, title, message);
    }
}