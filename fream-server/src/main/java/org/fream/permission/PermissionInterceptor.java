package org.fream.permission;

import org.fream.plugin.PluginEndpointInterceptor;
import org.fream.plugin.PluginRegistry;
import org.fream.plugin.RequiresPermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

/**
 * Checks {@link RequiresPermission} on endpoints, method and class and plugin.<id>.use on every endpoint of a
 * plugin, answers 401 without login and 403 with the missing right
 */
@Component
public class PermissionInterceptor implements HandlerInterceptor {

    private final PermissionService permissions;

    public PermissionInterceptor(@Lazy PermissionService permissions) {
        this.permissions = permissions;
    }

    /**
     * Rights the handler needs, empty: none
     */
    public static Set<String> required(Object handler) {
        Set<String> required = new LinkedHashSet<>();
        if (!(handler instanceof HandlerMethod method)) {
            return required;
        }
        RequiresPermission onClass = AnnotatedElementUtils.findMergedAnnotation(method.getBeanType(), RequiresPermission.class);
        RequiresPermission onMethod = AnnotatedElementUtils.findMergedAnnotation(method.getMethod(), RequiresPermission.class);
        if (onClass != null) required.addAll(Set.of(onClass.value()));
        if (onMethod != null) required.addAll(Set.of(onMethod.value()));
        Optional<String> plugin = PluginEndpointInterceptor.pluginOfHandler(handler);
        plugin.ifPresent(id -> required.add(PluginRegistry.usePermission(id)));
        return required;
    }

    /**
     * Checks the rights of RequiresPermission and plugin.<id>.use before the endpoint
     * @param request: HttpServletRequest
     * @param response: HttpServletResponse, 401 or 403 written on failure
     * @param handler: Object endpoint
     * @return true if allowed
     */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        Set<String> required = required(handler);
        if (required.isEmpty()) {
            return true;
        }
        // The authentication filter put the user's effective rights into the security context, admin: "ADMIN".
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return write(request, response, HttpServletResponse.SC_UNAUTHORIZED, "NOT_LOGGED_IN", "Login required", null);
        }
        Set<String> granted = new java.util.HashSet<>();
        authentication.getAuthorities().forEach(a -> granted.add(a.getAuthority()));
        if (granted.contains("ADMIN")) {
            return true;
        }
        for (String key : required) {
            if (!granted.contains(key)) {
                String name = permissions.definition(key).map(d -> d.name()).orElse(key);
                return write(request, response, HttpServletResponse.SC_FORBIDDEN, "PERMISSION_DENIED",
                        "You are missing the permission: " + name, key);
            }
        }
        return true;
    }

    /**
     * Same shape as the other API errors: status, error, message, path, + permission
     */
    static boolean write(HttpServletRequest request, HttpServletResponse response, int status, String code,
                         String message, String permission) throws java.io.IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        tools.jackson.databind.node.ObjectNode body = new tools.jackson.databind.ObjectMapper().createObjectNode();
        body.put("status", status);
        body.put("error", code);
        body.put("message", message);
        body.put("path", request.getRequestURI());
        if (permission != null) body.put("permission", permission);
        response.getWriter().write(body.toString());
        return false;
    }
}
