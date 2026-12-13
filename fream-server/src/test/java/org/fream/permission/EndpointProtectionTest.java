package org.fream.permission;

import org.fream.plugin.PermissionDefinition;
import org.fream.plugin.RequiresPermission;
import org.fream.testsupport.WithDefaultUser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Guards against forgetting a check: every endpoint has a right, a login check, or is on the list of public
 * endpoints below, login, registration, SSO, info, plugin files, every right named anywhere exists
 */
@SpringBootTest
@ActiveProfiles("test")
class EndpointProtectionTest {

    /**
     * Reachable without login on purpose
     */
    static final Set<String> PUBLIC = Set.of(
            "AuthController.validFream", "AuthController.usernameExists", "AuthController.register", "AuthController.login",
            "QuickConnectController.start", "QuickConnectController.poll",
            "SsoController.getPublicProviders", "SsoController.streamPublicBanner", "SsoController.getAuthorizationUrl",
            "SsoController.handleCallback", "SsoController.handleClientBrowserCallback", "SsoController.pollClientLogin",
            "InfoController.info", "PluginAssetController.admin", "PluginAssetController.client",
            "SpaErrorController.handleError");

    @Autowired RequestMappingHandlerMapping mapping;
    @Autowired PermissionService permissions;

    /**
     * Every endpoint is protected or known to be public
     */
    @Test
    void everyEndpointIsProtectedOrKnownToBePublic() {
        List<String> unprotected = new ArrayList<>();
        Set<String> seenPublic = new HashSet<>();
        for (HandlerMethod h : mapping.getHandlerMethods().values()) {
            String name = h.getBeanType().getSimpleName() + "." + h.getMethod().getName();
            if (!h.getBeanType().getName().startsWith("org.fream.") || h.getBeanType().getName().startsWith("org.fream.plugins.")) {
                continue;
            }
            boolean protectedByAnnotation =
                    AnnotatedElementUtils.hasAnnotation(h.getMethod(), RequiresPermission.class)
                            || AnnotatedElementUtils.hasAnnotation(h.getBeanType(), RequiresPermission.class)
                            || AnnotatedElementUtils.hasAnnotation(h.getMethod(), PreAuthorize.class)
                            || AnnotatedElementUtils.hasAnnotation(h.getBeanType(), PreAuthorize.class);
            if (PUBLIC.contains(name)) {
                seenPublic.add(name);
                assertFalse(protectedByAnnotation, name + " is listed as public but protected: remove it from the list");
            } else if (!protectedByAnnotation) {
                unprotected.add(name);
            }
        }
        assertTrue(unprotected.isEmpty(), "endpoints without any check: " + new TreeSet<>(unprotected));
        Set<String> stale = new TreeSet<>(PUBLIC);
        stale.removeAll(seenPublic);
        assertTrue(stale.isEmpty(), "the list names endpoints that do not exist: " + stale);
    }

    /**
     * Every right named in an annotation exists
     */
    @Test
    void everyRightNamedInAnAnnotationExists() {
        Set<String> known = new HashSet<>();
        permissions.definitions().forEach(d -> known.add(d.key()));
        for (HandlerMethod h : mapping.getHandlerMethods().values()) {
            for (RequiresPermission r : java.util.stream.Stream.of(
                    AnnotatedElementUtils.findMergedAnnotation(h.getMethod(), RequiresPermission.class),
                    AnnotatedElementUtils.findMergedAnnotation(h.getBeanType(), RequiresPermission.class))
                    .filter(java.util.Objects::nonNull).toList()) {
                for (String key : r.value()) {
                    assertTrue(known.contains(key), h + " needs unknown right " + key);
                }
            }
        }
    }

    /**
     * Core rights are unique and the test user matches the defaults
     */
    @Test
    void coreRightsAreUniqueAndTheTestUserMatchesTheDefaults() {
        Set<String> keys = new HashSet<>();
        for (PermissionDefinition d : CorePermissions.PERMISSIONS) {
            assertTrue(keys.add(d.key()), "twice: " + d.key());
            assertTrue(d.key().matches("[a-z]+(\\.[a-z_]+)+"), d.key());
            assertFalse(d.name().isBlank());
        }
        CorePermissions.LIMITS.forEach(l -> assertTrue(keys.add(l.key()), "limit named like a right: " + l.key()));
        Set<String> defaults = new TreeSet<>();
        CorePermissions.PERMISSIONS.stream().filter(PermissionDefinition::grantedByDefault).forEach(d -> defaults.add(d.key()));
        WithMockUser mock = AnnotatedElementUtils.findMergedAnnotation(WithDefaultUser.class, WithMockUser.class);
        assertEquals(defaults, new TreeSet<>(List.of(mock.authorities())), "WithDefaultUser is out of date");
        assertFalse(defaults.contains(CorePermissions.GAME_DOWNLOAD), "downloads are off by default");
        assertTrue(defaults.stream().noneMatch(k -> k.startsWith("admin.") || k.startsWith("moderation.")));
    }
}
