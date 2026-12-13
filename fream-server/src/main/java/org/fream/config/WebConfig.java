package org.fream.config;

import org.fream.plugin.PluginEndpointInterceptor;
import org.fream.social.tracker.OnlineTrackingInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * MVC config with the request interceptors
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final OnlineTrackingInterceptor onlineTrackingInterceptor;
    private final PluginEndpointInterceptor pluginEndpointInterceptor;
    private final org.fream.permission.PermissionInterceptor permissionInterceptor;

    public WebConfig(OnlineTrackingInterceptor onlineTrackingInterceptor, PluginEndpointInterceptor pluginEndpointInterceptor,
                     org.fream.permission.PermissionInterceptor permissionInterceptor) {
        this.onlineTrackingInterceptor = onlineTrackingInterceptor;
        this.pluginEndpointInterceptor = pluginEndpointInterceptor;
        this.permissionInterceptor = permissionInterceptor;
    }

    /**
     * Online tracking, plugin check, then rights
     * @param registry: InterceptorRegistry of Spring
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(onlineTrackingInterceptor);
        // plugin endpoints only while the plugin runs, checked by path and controller package
        registry.addInterceptor(pluginEndpointInterceptor);
        // rights after the plugin check, a stopped plugin stays 404
        registry.addInterceptor(permissionInterceptor);
    }
}