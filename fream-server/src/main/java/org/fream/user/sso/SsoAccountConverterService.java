package org.fream.user.sso;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import org.fream.user.User;
import org.fream.user.UserEntity;
import org.fream.user.UserServiceInterface;
import org.fream.user.sso.dto.SsoExternalUserInfo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigInteger;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.RSAPublicKeySpec;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

import static org.fream.user.UserService.generateRandomPassword;

/**
 * Service for handling OpenID Connect discovery, token exchange, and internal User conversion
 */
@Slf4j
@Service
public class SsoAccountConverterService implements SsoAccountConverterInterface {

    private final SsoProviderRepository providerRepository;
    private final SsoAccountLinkRepository accountLinkRepository;
    private final UserServiceInterface userService;
    private final PasswordEncoder passwordEncoder;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private final org.fream.permission.RoleService roleService;
    private final org.fream.permission.PermissionService permissions;

    public SsoAccountConverterService(SsoProviderRepository providerRepository,
                                      SsoAccountLinkRepository accountLinkRepository,
                                      UserServiceInterface userService,
                                      PasswordEncoder passwordEncoder,
                                      org.fream.permission.RoleService roleService,
                                      org.fream.permission.PermissionService permissions) {
        this.providerRepository = providerRepository;
        this.accountLinkRepository = accountLinkRepository;
        this.userService = userService;
        this.passwordEncoder = passwordEncoder;
        this.roleService = roleService;
        this.permissions = permissions;
    }

    /**
     * Login URL at the provider
     * @param providerId: UUID provider
     * @param redirectUri: String callback
     * @param state: String CSRF state
     * @return String URL
     */
    @Override
    public String buildAuthorizationUrl(UUID providerId, String redirectUri, String state) {
        SsoProvider provider = getEnabledProvider(providerId);
        Map<String, Object> discovery = fetchDiscoveryDocument(provider);

        String authEndpoint = (String) discovery.get("authorization_endpoint");
        if (authEndpoint == null || authEndpoint.isBlank()) {
            throw new IllegalStateException("OpenID discovery did not return an authorization_endpoint");
        }

        // Validate endpoint against issuer unless disabled
        if (!provider.isDoNotValidateEndpoints()) {
            validateEndpointHost(provider.getOpenIdEndpoint(), authEndpoint);
        }

        // Apply scheme and port overrides to authorization endpoint and callback redirect URI
        String finalAuthEndpoint = applyUrlOverrides(authEndpoint, provider);
        String finalRedirectUri = applyUrlOverrides(redirectUri, provider);

        // Build default scopes + additional scopes configured on the provider
        String scope = buildScopeString(provider);

        // If Pushed Authorization, PAR is supported and not disabled, attempt PAR first
        String parEndpoint = (String) discovery.get("pushed_authorization_request_endpoint");
        if (!provider.isDisablePushedAuthorization() && parEndpoint != null && !parEndpoint.isBlank()) {
            try {
                String requestUri = executePushedAuthorization(provider, parEndpoint, finalRedirectUri, scope, state);
                return finalAuthEndpoint
                        + "?client_id=" + urlEncode(provider.getClientId())
                        + "&request_uri=" + urlEncode(requestUri);
            } catch (Exception e) {
                log.warn("PAR failed for provider {}, falling back to standard authorization URL", provider.getName(), e);
            }
        }

        // Build standard authorization redirect URL
        return finalAuthEndpoint
                + "?response_type=code"
                + "&client_id=" + urlEncode(provider.getClientId())
                + "&redirect_uri=" + urlEncode(finalRedirectUri)
                + "&scope=" + urlEncode(scope)
                + "&state=" + urlEncode(state);
    }

    /**
     * Exchanges the code, reads the user info and syncs the user
     * @param providerId: UUID provider
     * @param code: String authorization code
     * @param redirectUri: String callback
     * @return User logged in
     */
    @Override
    @Transactional
    public User authenticateWithCode(UUID providerId, String code, String redirectUri) {
        SsoProvider provider = getEnabledProvider(providerId);
        Map<String, Object> discovery = fetchDiscoveryDocument(provider);

        String tokenEndpoint = (String) discovery.get("token_endpoint");
        if (tokenEndpoint == null || tokenEndpoint.isBlank()) {
            throw new IllegalStateException("OpenID discovery did not return a token_endpoint");
        }

        if (!provider.isDoNotValidateEndpoints()) {
            validateEndpointHost(provider.getOpenIdEndpoint(), tokenEndpoint);
        }

        String finalRedirectUri = applyUrlOverrides(redirectUri, provider);

        // Exchange authorization code for tokens
        Map<String, Object> tokenResponse = exchangeCodeForTokens(provider, tokenEndpoint, code, finalRedirectUri);
        String idToken = (String) tokenResponse.get("id_token");
        String accessToken = (String) tokenResponse.get("access_token");

        if (idToken == null || idToken.isBlank()) {
            throw new IllegalStateException("SSO Provider did not return an id_token");
        }

        // Verify JWT signature via jwks_uri and decode payload from id_token
        Map<String, Object> claims = new HashMap<>(verifyAndDecodeJwt(idToken, discovery, provider));

        // Validate issuer claim unless disabled
        if (!provider.isDoNotValidateIssuer()) {
            String tokenIssuer = (String) claims.get("iss");
            validateIssuer(provider.getOpenIdEndpoint(), tokenIssuer);
        }

        // Load additional profile information from userinfo_endpoint unless disabled
        if (!provider.isDoNotLoadProfile() && accessToken != null && !accessToken.isBlank()) {
            String userInfoEndpoint = (String) discovery.get("userinfo_endpoint");
            if (userInfoEndpoint != null && !userInfoEndpoint.isBlank()) {
                if (!provider.isDoNotValidateEndpoints()) {
                    validateEndpointHost(provider.getOpenIdEndpoint(), userInfoEndpoint);
                }
                Map<String, Object> userInfoClaims = fetchUserInfo(userInfoEndpoint, accessToken);
                claims.putAll(userInfoClaims);
            }
        }

        // Extract subject, preferred username, and external roles using configured roleClaim
        SsoExternalUserInfo externalInfo = extractExternalUserInfo(claims, provider);
        return convertAndSyncUser(provider, externalInfo);
    }

    /**
     * Finds or creates the user of an external account, syncs name and roles
     * @param provider: SsoProvider
     * @param externalUserInfo: SsoExternalUserInfo
     * @return User synced
     */
    @Override
    @Transactional
    public User convertAndSyncUser(SsoProvider provider, SsoExternalUserInfo externalUserInfo) {
        if (externalUserInfo.subjectId() == null || externalUserInfo.subjectId().isBlank()) {
            throw new IllegalArgumentException("External OpenID subject ('sub') cannot be empty");
        }

        // Check if external account is already linked to an internal User
        Optional<SsoAccountLinkEntity> existingLinkOpt = accountLinkRepository
                .findByProviderIdAndExternalSubjectId(provider.getId(), externalUserInfo.subjectId());

        UserEntity internalUser = null;

        if (existingLinkOpt.isPresent()) {
            SsoAccountLinkEntity existingLink = existingLinkOpt.get();
            Optional<? extends User> userOpt = userService.findById(existingLink.getInternalUserId());
            if (userOpt.isPresent() && userOpt.get() instanceof UserEntity foundEntity) {
                internalUser = foundEntity;
            } else {
                // Dangling link, internal user was deleted: delete and flush immediately to avoid unique constraint collision
                accountLinkRepository.delete(existingLink);
                accountLinkRepository.flush();
            }
        }

        // Roles the user's groups give at this provider
        Set<UUID> mappedRoles = mappedRoles(provider, externalUserInfo.roles());
        if (provider.isRequireMappedGroup() && mappedRoles.isEmpty()) {
            throw new org.fream.permission.PermissionException("NO_MAPPED_GROUP",
                    "Your account at " + provider.getName() + " has no group that may log in to Fream");
        }

        // Create new internal UserEntity if no linked account exists yet
        if (internalUser == null) {
            if (!provider.isAllowNewUsers()) {
                throw new org.fream.permission.PermissionException("NEW_USERS_DISABLED",
                        "New users cannot sign up through " + provider.getName());
            }
            internalUser = createNewInternalUser(externalUserInfo.preferredUsername());
            if (provider.isAssignDefaultRoles()) {
                roleService.assignDefaultRoles(internalUser);
            }

            SsoAccountLinkEntity newLink = new SsoAccountLinkEntity();
            newLink.setProviderId(provider.getId());
            newLink.setInternalUserId(internalUser.getId());
            newLink.setExternalSubjectId(externalUserInfo.subjectId());
            accountLinkRepository.save(newLink);
        }

        syncRoles(provider, internalUser, mappedRoles);

        // Update last online timestamp and save
        internalUser.setLastOnline(LocalDateTime.now());
        userService.save(internalUser);
        permissions.invalidateAll();

        org.fream.permission.PermissionService.Effective effective = permissions.effective(internalUser.getId());
        if (effective.locked()) {
            throw new org.fream.permission.PermissionException(effective.lockCode(), effective.lockMessage());
        }
        return internalUser;
    }

    /**
     * Fream roles of the groups, ignoring case, mappings to deleted roles are skipped
     */
    private Set<UUID> mappedRoles(SsoProvider provider, List<String> groups) {
        Set<UUID> result = new HashSet<>();
        if (!(provider instanceof SsoProviderEntity entity) || groups == null) {
            return result;
        }
        Set<UUID> existing = new HashSet<>();
        roleService.findAll().forEach(r -> existing.add(r.getId()));
        for (SsoRoleMapping mapping : entity.getRoleMappings()) {
            boolean member = groups.stream().anyMatch(g -> g != null && g.trim().equalsIgnoreCase(mapping.group()));
            if (member && existing.contains(mapping.roleId())) {
                result.add(mapping.roleId());
            }
        }
        return result;
    }

    /**
     * Roles from this provider = exactly the mapped ones, roles given by hand or by another provider stay, the last
     * admin does not lose the admin role through a sync, log in to the admin panel and fix the mapping
     */
    private void syncRoles(SsoProvider provider, UserEntity user, Set<UUID> mapped) {
        String source = org.fream.permission.RoleAssignment.sso(provider.getId());
        UUID adminRoleId = roleService.adminRole().getId();
        Set<org.fream.permission.RoleAssignment> remove = new HashSet<>();
        for (org.fream.permission.RoleAssignment a : user.getRoleAssignments()) {
            if (source.equals(a.source()) && !mapped.contains(a.roleId())) {
                remove.add(a);
            }
        }
        boolean losesAdmin = remove.stream().anyMatch(a -> a.roleId().equals(adminRoleId))
                && user.getRoleAssignments().stream().filter(a -> a.roleId().equals(adminRoleId)).count() == 1;
        if (losesAdmin && roleService.isLastAdmin(user)) {
            log.warn("[SSO] {} is the last admin: the admin role stays although {} no longer gives it",
                    user.getUsername(), provider.getName());
            remove.removeIf(a -> a.roleId().equals(adminRoleId));
        }
        user.getRoleAssignments().removeAll(remove);
        for (UUID roleId : mapped) {
            user.getRoleAssignments().add(new org.fream.permission.RoleAssignment(roleId, source));
        }
    }

    /**
     * SSO links of a user
     * @param internalUserId: UUID user
     * @return List of links
     */
    @Override
    @Transactional(readOnly = true)
    public List<? extends SsoAccountLink> getLinksForUser(UUID internalUserId) {
        return accountLinkRepository.findByInternalUserId(internalUserId);
    }

    /**
     * Build the space-delimited OIDC scope string from default scopes and additionalScopes
     */
    private String buildScopeString(SsoProvider provider) {
        Set<String> scopes = new LinkedHashSet<>();
        scopes.add("openid");
        if (!provider.isDoNotLoadProfile()) {
            scopes.add("profile");
            scopes.add("email");
        }

        // Parse additional scopes, one per line or whitespace-separated
        if (provider.getAdditionalScopes() != null && !provider.getAdditionalScopes().isBlank()) {
            String[] lines = provider.getAdditionalScopes().split("[\\r\\n\\s]+");
            for (String line : lines) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty()) {
                    scopes.add(trimmed);
                }
            }
        }

        return String.join(" ", scopes);
    }

    /**
     * Create a new internal UserEntity with a unique username and random password
     */
    private UserEntity createNewInternalUser(String baseUsername) {
        String cleanBase = (baseUsername != null && !baseUsername.isBlank())
                ? baseUsername.trim()
                : "sso_user";

        // Ensure username is unique in Fream database
        String candidate = cleanBase;
        int suffix = 1;
        while (userService.findByUsername(candidate).isPresent()) {
            candidate = cleanBase + "_" + suffix++;
        }

        UserEntity newUser = new UserEntity();
        newUser.setUsername(candidate);
        newUser.setEncPassword(passwordEncoder.encode(generateRandomPassword(32)));
        newUser.setSsoAccount(true);

        userService.save(newUser);
        return newUser;
    }

    /**
     * Fetch OpenID Connect discovery document.well-known/openid-configuration
     */
    private Map<String, Object> fetchDiscoveryDocument(SsoProvider provider) {
        String endpoint = provider.getOpenIdEndpoint().trim().replaceAll("/+$", "");

        if (!provider.isDisableHttpsDiscovery() && !endpoint.toLowerCase(Locale.ROOT).startsWith("https://")) {
            throw new IllegalStateException("HTTPS is required for OpenID discovery (or enable disableHttpsDiscovery)");
        }

        String discoveryUrl = endpoint.endsWith("/.well-known/openid-configuration")
                ? endpoint
                : endpoint + "/.well-known/openid-configuration";

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(discoveryUrl))
                    .GET()
                    .header("Accept", "application/json")
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("Failed to load OpenID discovery document: HTTP " + response.statusCode());
            }

            Map<String, Object> doc = objectMapper.readValue(response.body(), new TypeReference<>() {});

            if (!provider.isDoNotValidateIssuer()) {
                String discoveredIssuer = (String) doc.get("issuer");
                validateIssuer(endpoint, discoveredIssuer);
            }

            return doc;
        } catch (Exception e) {
            throw new IllegalStateException("Error fetching OpenID configuration from " + discoveryUrl + ": " + e.getMessage(), e);
        }
    }

    /**
     * Execute Pushed Authorization Request, PAR if enabled and supported
     */
    private String executePushedAuthorization(SsoProvider provider, String parEndpoint,
                                              String redirectUri, String scope, String state) throws Exception {
        String body = "response_type=code"
                + "&client_id=" + urlEncode(provider.getClientId())
                + "&client_secret=" + urlEncode(provider.getClientSecret())
                + "&redirect_uri=" + urlEncode(redirectUri)
                + "&scope=" + urlEncode(scope)
                + "&state=" + urlEncode(state);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(parEndpoint))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 201 && response.statusCode() != 200) {
            throw new IllegalStateException("PAR endpoint returned HTTP " + response.statusCode());
        }

        Map<String, Object> parMap = objectMapper.readValue(response.body(), new TypeReference<>() {});
        return (String) parMap.get("request_uri");
    }

    /**
     * Exchange authorization code at the provider's token_endpoint
     */
    private Map<String, Object> exchangeCodeForTokens(SsoProvider provider, String tokenEndpoint,
                                                      String code, String redirectUri) {
        String body = "grant_type=authorization_code"
                + "&code=" + urlEncode(code)
                + "&redirect_uri=" + urlEncode(redirectUri)
                + "&client_id=" + urlEncode(provider.getClientId())
                + "&client_secret=" + urlEncode(provider.getClientSecret());

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(tokenEndpoint))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("Token exchange failed with HTTP " + response.statusCode() + ": " + response.body());
            }

            return objectMapper.readValue(response.body(), new TypeReference<>() {});
        } catch (Exception e) {
            throw new IllegalStateException("Failed to exchange authorization code: " + e.getMessage(), e);
        }
    }

    /**
     * Load profile claims from the provider's userinfo_endpoint
     */
    private Map<String, Object> fetchUserInfo(String userInfoEndpoint, String accessToken) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(userInfoEndpoint))
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Accept", "application/json")
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                return objectMapper.readValue(response.body(), new TypeReference<>() {});
            }
            log.warn("UserInfo endpoint returned HTTP {}", response.statusCode());
        } catch (Exception e) {
            log.warn("Could not load profile info from userinfo endpoint", e);
        }
        return Collections.emptyMap();
    }

    /**
     * Apply schemeOverride and portOverride to a target URL
     */
    private String applyUrlOverrides(String rawUrl, SsoProvider provider) {
        if (rawUrl == null || rawUrl.isBlank()) return rawUrl;
        if ((provider.getSchemeOverride() == null || provider.getSchemeOverride().isBlank())
                && provider.getPortOverride() == null) {
            return rawUrl;
        }

        try {
            URI uri = URI.create(rawUrl);
            String scheme = (provider.getSchemeOverride() != null && !provider.getSchemeOverride().isBlank())
                    ? provider.getSchemeOverride().trim().replace("://", "")
                    : uri.getScheme();
            int port = (provider.getPortOverride() != null && provider.getPortOverride() > 0)
                    ? provider.getPortOverride()
                    : uri.getPort();

            URI overridden = new URI(
                    scheme,
                    uri.getUserInfo(),
                    uri.getHost(),
                    port,
                    uri.getPath(),
                    uri.getQuery(),
                    uri.getFragment()
            );
            return overridden.toString();
        } catch (Exception e) {
            log.warn("Failed to apply URL overrides to {}", rawUrl, e);
            return rawUrl;
        }
    }

    /**
     * Validate that the issuer name matches the configured OpenID endpoint
     */
    private void validateIssuer(String configuredEndpoint, String actualIssuer) {
        String normalizedConfig = configuredEndpoint.replaceAll("/+$", "")
                .replace("/.well-known/openid-configuration", "");
        String normalizedActual = actualIssuer != null ? actualIssuer.replaceAll("/+$", "") : "";

        if (!normalizedConfig.equalsIgnoreCase(normalizedActual)) {
            throw new IllegalStateException("OpenID issuer mismatch: expected " + normalizedConfig + " but got " + normalizedActual);
        }
    }

    /**
     * Validate that the discovered endpoint shares the same host as the configured OpenID endpoint
     */
    private void validateEndpointHost(String configuredEndpoint, String targetEndpoint) {
        URI configUri = URI.create(configuredEndpoint);
        URI targetUri = URI.create(targetEndpoint);
        if (configUri.getHost() != null && !configUri.getHost().equalsIgnoreCase(targetUri.getHost())) {
            throw new IllegalStateException("OpenID endpoint host mismatch: " + targetUri.getHost());
        }
    }

    /**
     * Extract subject, username, and roles from combined OIDC claims
     */
    private SsoExternalUserInfo extractExternalUserInfo(Map<String, Object> claims, SsoProvider provider) {
        String sub = (String) claims.get("sub");

        // Determine preferred username from standard OIDC claims
        String username = (String) claims.get("preferred_username");
        if (username == null || username.isBlank()) {
            username = (String) claims.get("name");
        }
        if (username == null || username.isBlank()) {
            String email = (String) claims.get("email");
            if (email != null && email.contains("@")) {
                username = email.substring(0, email.indexOf('@'));
            }
        }
        if (username == null || username.isBlank()) {
            username = "user_" + (sub != null ? sub.substring(0, Math.min(8, sub.length())) : "sso");
        }

        List<String> roles = extractRolesFromClaims(claims, provider.getRoleClaim());
        return new SsoExternalUserInfo(sub, username, roles);
    }

    /**
     * Extract role strings from claims using the configured roleClaim path
     * Supports nested paths separated by . and escaped literal dots via \.
     */
    private List<String> extractRolesFromClaims(Map<String, Object> claims, String roleClaimPath) {
        List<String> roles = new ArrayList<>();

        // If a specific roleClaim is configured, resolve its path
        if (roleClaimPath != null && !roleClaimPath.isBlank()) {
            Object resolved = resolveClaimPath(claims, roleClaimPath.trim());
            collectRoleValues(resolved, roles);
            return roles;
        }

        // Default fallback: check top-level 'groups' and 'roles' claims
        for (String defaultKey : List.of("groups", "roles")) {
            collectRoleValues(claims.get(defaultKey), roles);
        }
        return roles;
    }

    /**
     * Traverse nested Map claims using dot-notation while respecting \. for literal dots
     */
    private Object resolveClaimPath(Map<String, Object> claims, String path) {
        // Split on unescaped dots only
        String[] rawSegments = path.split("(?<!\\\\)\\.");
        Object current = claims;

        for (String rawSegment : rawSegments) {
            if (!(current instanceof Map<?, ?> map)) {
                return null;
            }
            // Unescape '\.' to literal '.'
            String key = rawSegment.replace("\\.", ".");
            current = map.get(key);
            if (current == null) {
                return null;
            }
        }
        return current;
    }

    /**
     * Collect strings from a resolved claim value
     */
    private void collectRoleValues(Object rawValue, List<String> target) {
        if (rawValue instanceof Collection<?> col) {
            for (Object item : col) {
                if (item != null) {
                    target.add(item.toString());
                }
            }
        } else if (rawValue instanceof String str && !str.isBlank()) {
            target.add(str);
        }
    }

    /**
     * Helper Method: Enabled provider by id
     * @param providerId: UUID
     * @return SsoProvider
     * @throws IllegalArgumentException unknown or disabled
     */
    private SsoProvider getEnabledProvider(UUID providerId) {
        SsoProvider provider = providerRepository.findById(providerId)
                .orElseThrow(() -> new IllegalArgumentException("SSO Provider not found"));
        if (!provider.isEnabled()) {
            throw new IllegalStateException("SSO Provider is currently disabled");
        }
        return provider;
    }

    /**
     * Helper Method: URL encoded, null as empty
     * @param value: String
     * @return String encoded
     */
    private String urlEncode(String value) {
        return URLEncoder.encode(value != null ? value : "", StandardCharsets.UTF_8);
    }

    /**
     * Helper-Method: Decode and cryptographically verify the ID token using the provider's JWKS endpoint
     */
    private Map<String, Object> verifyAndDecodeJwt(String jwt, Map<String, Object> discovery, SsoProvider provider) {
        try {
            String[] parts = jwt.split("\\.");
            if (parts.length < 2) {
                throw new IllegalArgumentException("Invalid JWT format");
            }

            Map<String, Object> header = objectMapper.readValue(
                    Base64.getUrlDecoder().decode(parts[0]), new TypeReference<>() {});
            Map<String, Object> payload = objectMapper.readValue(
                    Base64.getUrlDecoder().decode(parts[1]), new TypeReference<>() {});

            // Verify token expiration, 'exp'
            Object expObj = payload.get("exp");
            if (expObj instanceof Number expNum) {
                long nowSeconds = System.currentTimeMillis() / 1000;
                if (nowSeconds >= expNum.longValue()) {
                    throw new IllegalStateException("ID token has expired");
                }
            }

            String alg = (String) header.get("alg");
            String kid = (String) header.get("kid");

            // Verify RSA signature if token is signed and jwks_uri is available
            String jwksUri = (String) discovery.get("jwks_uri");
            if (alg != null && !alg.equalsIgnoreCase("none") && jwksUri != null && !jwksUri.isBlank()) {
                if (parts.length < 3) {
                    throw new IllegalStateException("Signed ID token is missing signature part");
                }
                if (!provider.isDoNotValidateEndpoints()) {
                    validateEndpointHost(provider.getOpenIdEndpoint(), jwksUri);
                }
                verifyJwtRsaSignature(parts[0] + "." + parts[1], parts[2], alg, kid, jwksUri);
            }

            return payload;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to verify or decode ID token: " + e.getMessage(), e);
        }
    }

    /**
     * Helper-Method: Fetch the public RSA key from jwks_uri and verify the JWS signature
     */
    @SuppressWarnings("unchecked")
    private void verifyJwtRsaSignature(String signedData, String signatureB64,
                                       String alg, String kid, String jwksUri) throws Exception {
        String javaAlg = switch (alg.toUpperCase(Locale.ROOT)) {
            case "RS256" -> "SHA256withRSA";
            case "RS384" -> "SHA384withRSA";
            case "RS512" -> "SHA512withRSA";
            default -> null;
        };

        if (javaAlg == null) {
            log.debug("Skipping JWS signature check for non-RSA algorithm: {}", alg);
            return;
        }

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(jwksUri))
                .GET()
                .header("Accept", "application/json")
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IllegalStateException("Failed to fetch JWKS from " + jwksUri);
        }

        Map<String, Object> jwks = objectMapper.readValue(response.body(), new TypeReference<>() {});
        List<Map<String, Object>> keys = (List<Map<String, Object>>) jwks.get("keys");
        if (keys == null || keys.isEmpty()) {
            throw new IllegalStateException("No keys found in JWKS document");
        }

        // Match key by 'kid', or take first RSA key if kid is not specified
        Map<String, Object> matchingKey = keys.stream()
                .filter(k -> "RSA".equalsIgnoreCase((String) k.get("kty")))
                .filter(k -> kid == null || kid.equals(k.get("kid")))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No matching RSA key found in JWKS for kid: " + kid));

        BigInteger modulus = new BigInteger(1, Base64.getUrlDecoder().decode((String) matchingKey.get("n")));
        BigInteger exponent = new BigInteger(1, Base64.getUrlDecoder().decode((String) matchingKey.get("e")));

        PublicKey publicKey = KeyFactory.getInstance("RSA")
                .generatePublic(new RSAPublicKeySpec(modulus, exponent));

        Signature sig = Signature.getInstance(javaAlg);
        sig.initVerify(publicKey);
        sig.update(signedData.getBytes(StandardCharsets.US_ASCII));

        byte[] sigBytes = Base64.getUrlDecoder().decode(signatureB64);
        if (!sig.verify(sigBytes)) {
            throw new SecurityException("Invalid ID token signature");
        }
    }
}