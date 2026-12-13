package org.fream.plugin;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Plugin endpoints answer only while their plugin is enabled, else 404 PLUGIN_NOT_AVAILABLE
 * Request belongs to a plugin by its path /api/plugins/<id>/ and by its controller package org.fream.plugins.<id>
 * So endpoints of a rejected plugin outside its path are closed too
 */
@Component
public class PluginEndpointInterceptor implements HandlerInterceptor {

    static final String PREFIX = "/api/plugins/";

    private final PluginRegistryInterface registry;

    public PluginEndpointInterceptor(@Lazy PluginRegistryInterface registry) {
        this.registry = registry;
    }

    /**
     * Refuses requests of plugins that are not running
     * @param request: HttpServletRequest
     * @param response: HttpServletResponse, 404 written on refusal
     * @param handler: Object endpoint
     * @return true if allowed
     */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        Optional<String> byController = pluginOfHandler(handler);
        if (byController.isPresent() && !registry.isEnabled(byController.get())) {
            return refuse(response, byController.get());
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (path.startsWith(PREFIX)) {
            String rest = path.substring(PREFIX.length());
            String id = rest.contains("/") ? rest.substring(0, rest.indexOf('/')) : rest;
            if (!registry.isEnabled(id)) {
                return refuse(response, id);
            }
        }
        return true;
    }

    /**
     * Plugin id of a controller in a plugin package, package segment with '_' as '-'.
     */
    public static Optional<String> pluginOfHandler(Object handler) {
        if (!(handler instanceof HandlerMethod method)) {
            return Optional.empty();
        }
        String name = ClassUtils.getUserClass(method.getBeanType()).getName();
        if (!name.startsWith(PluginChecks.PLUGIN_PACKAGE_ROOT)) {
            return Optional.empty();
        }
        String rest = name.substring(PluginChecks.PLUGIN_PACKAGE_ROOT.length());
        int dot = rest.indexOf('.');
        return Optional.of((dot < 0 ? rest : rest.substring(0, dot)).replace('_', '-'));
    }

    /**
     * Helper Method: Writes 404 PLUGIN_NOT_AVAILABLE
     * @param response: HttpServletResponse
     * @param id: String plugin
     * @return false
     */
    private boolean refuse(HttpServletResponse response, String id) throws java.io.IOException {
        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        String state = registry.find(id).map(info -> info.state().name()).orElse("UNKNOWN");
        // The id is not echoed back, it comes from the request
        response.getWriter().write("{\"error\":\"PLUGIN_NOT_AVAILABLE\",\"state\":\"" + state + "\"}");
        return false;
    }
}
