package org.fream.plugins.too_new;

import org.fream.plugin.FreamPlugin;
import org.fream.plugin.PluginDescriptor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Test plugin, profile plugin-test only
 */
@Component
@Profile("plugin-test")
public class TooNewPlugin implements FreamPlugin {

    /**
     * Descriptor of the test plugin
     * @return PluginDescriptor descriptor
     */
    @Override
    public PluginDescriptor descriptor() {
        return PluginDescriptor.builder("too-new", "Too new", "1.0.0").requiredApi(">=99.0.0").build();
    }

    /**
     * Records the start
     */
    @Override
    public void onEnable() {
        org.fream.plugins.PluginCalls.record("too-new:enable");
    }

    /**
     * Records the stop
     */
    @Override
    public void onDisable() {
        org.fream.plugins.PluginCalls.record("too-new:disable");
    }
}
