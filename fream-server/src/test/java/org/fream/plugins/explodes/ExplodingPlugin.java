package org.fream.plugins.explodes;

import org.fream.plugin.FreamPlugin;
import org.fream.plugin.PluginDescriptor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Test plugin, profile plugin-test only
 */
@Component
@Profile("plugin-test")
public class ExplodingPlugin implements FreamPlugin {

    /**
     * Descriptor of the test plugin
     * @return PluginDescriptor descriptor
     */
    @Override
    public PluginDescriptor descriptor() {
        return PluginDescriptor.builder("explodes", "Explodes", "1.0.0").requiredApi(">=0.3.0 <0.4.0").requiredBackend(">=0.7.0").build();
    }

    /**
     * Throws on start
     */
    @Override
    public void onEnable() {
        throw new IllegalStateException("boom");
    }
}
