package org.fream.authentication.quickconnect;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.authentication.JwtUtils;
import org.fream.user.User;
import org.fream.user.UserServiceInterface;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Quick connect endpoints, see QuickConnectService
 * POST start without login, new waiting session with secret and code
 * POST poll without login, secret in the body, pending with current code or token
 * GET lookup with login, device waiting behind a code
 * POST approve with login, logs that device in as the current user
 */
@Slf4j
@RestController
@RequestMapping("/api/auth/quick")
public class QuickConnectController {

    private final QuickConnectServiceInterface quickConnectService;
    private final JwtUtils jwtUtils;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final UserServiceInterface userService;
    private final org.fream.permission.PermissionService permissions;

    public QuickConnectController(QuickConnectServiceInterface quickConnectService, JwtUtils jwtUtils,
                                  JwtAuthenticationFilter jwtAuthenticationFilter, UserServiceInterface userService,
                                  org.fream.permission.PermissionService permissions) {
        this.permissions = permissions;
        this.quickConnectService = quickConnectService;
        this.jwtUtils = jwtUtils;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.userService = userService;
    }

    /**
     * Body of start
     * @param deviceName: String name of the waiting device
     */
    public record StartForm(String deviceName) {}

    /**
     * Body of poll
     * @param session: String session secret
     */
    public record PollForm(String session) {}

    /**
     * Starts a waiting session
     * @param form: StartForm with the device name, may be null
     * @return ResponseEntity with session, code and expiresInMs, 503 when too many wait
     */
    @PostMapping("/start")
    public ResponseEntity<?> start(@RequestBody(required = false) StartForm form) {
        return quickConnectService.start(form != null ? form.deviceName() : null)
                .<ResponseEntity<?>>map(started -> ResponseEntity.ok(Map.of(
                        "session", started.getKey(),
                        "code", started.getValue().code(),
                        "expiresInMs", started.getValue().expiresInMs()
                )))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body("Too many pending quick connects"));
    }

    /**
     * State of a waiting session for the waiting client
     * @param form: PollForm with the secret
     * @return ResponseEntity pending with code, expired, or the login token
     */
    @PostMapping("/poll")
    public ResponseEntity<?> poll(@RequestBody PollForm form) {
        QuickConnectServiceInterface.PollResult result = quickConnectService.poll(form != null ? form.session() : null);
        return switch (result) {
            case QuickConnectServiceInterface.PollResult.Pending pending -> ResponseEntity.ok(Map.of(
                    "status", "pending",
                    "code", pending.code().code(),
                    "expiresInMs", pending.code().expiresInMs()
            ));
            case QuickConnectServiceInterface.PollResult.Unknown ignored -> ResponseEntity.ok(Map.of("status", "expired"));
            case QuickConnectServiceInterface.PollResult.Approved approved -> issueToken(approved.userId());
        };
    }

    /**
     * Device waiting behind a code
     * @param request: HttpServletRequest of the logged in user
     * @param code: String code the user entered
     * @return ResponseEntity with deviceName, 404 invalid, 429 rate limited
     */
    @GetMapping("/lookup")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.QUICKCONNECT_APPROVE)
    public ResponseEntity<?> lookup(HttpServletRequest request, @RequestParam String code) {
        UUID user = jwtAuthenticationFilter.getCurrentUserUUID(request);
        return respond(quickConnectService.lookup(code, user));
    }

    /**
     * Logs the device behind a code in as the current user
     * @param request: HttpServletRequest of the logged in user
     * @param code: String code the user entered
     * @return ResponseEntity with deviceName, 404 invalid, 429 rate limited
     */
    @PostMapping("/approve")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.QUICKCONNECT_APPROVE)
    public ResponseEntity<?> approve(HttpServletRequest request, @RequestParam String code) {
        UUID user = jwtAuthenticationFilter.getCurrentUserUUID(request);
        QuickConnectServiceInterface.Lookup result = quickConnectService.approve(code, user);
        if (result.status() == QuickConnectServiceInterface.CodeCheck.OK) {
            log.info("User {} approved a quick connect for device '{}'", user, result.deviceName());
        }
        return respond(result);
    }

    /**
     * Helper Method: Lookup result as HTTP answer
     * @param result: Lookup of the service
     * @return ResponseEntity 200, 404 or 429
     */
    private ResponseEntity<?> respond(QuickConnectServiceInterface.Lookup result) {
        return switch (result.status()) {
            case OK -> ResponseEntity.ok(Map.of("deviceName", result.deviceName()));
            case INVALID -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "INVALID_CODE"));
            case RATE_LIMITED -> ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(Map.of("error", "RATE_LIMITED"));
        };
    }

    /**
     * Helper Method: Same response as the password login
     * @param userId: UUID of the approving user
     * @return ResponseEntity with token and user data
     */
    private ResponseEntity<?> issueToken(UUID userId) {
        Optional<? extends User> user = userService.findById(userId);
        if (user.isEmpty()) {
            return ResponseEntity.ok(Map.of("status", "expired"));
        }
        org.fream.permission.PermissionService.Effective effective = permissions.effective(userId);
        if (effective.locked()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("status", "error", "error", effective.lockCode(),
                    "message", effective.lockMessage()));
        }
        long expiresAt = jwtUtils.getExpirationTime();
        String token = jwtUtils.generateToken(userId, user.get().getUsername(), expiresAt);
        return ResponseEntity.ok(Map.of(
                "status", "success",
                "token", token,
                "expiresAt", expiresAt,
                "userId", userId.toString()
        ));
    }
}
