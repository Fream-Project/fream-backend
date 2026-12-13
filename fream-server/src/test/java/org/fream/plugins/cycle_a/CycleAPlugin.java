package org.fream.plugins.cycle_a;

import org.fream.plugin.FreamPlugin;
import org.fream.plugin.PluginDependency;
import org.fream.plugin.PluginDescriptor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Test plugin, profile plugin-test only
 */
@Component
@Profile("plugin-test")
public class CycleAPlugin implements FreamPlugin {

    /**
     * Descriptor of the test plugin
     * @return PluginDescriptor descriptor
     */
    @Override
    public PluginDescriptor descriptor() {
        return PluginDescriptor.builder("cycle-a", "A", "1.0.0").requiredApi(">=0.3.0 <0.4.0").requiredBackend(">=0.7.0").dependencies(PluginDependency.required("cycle-b", "")).build();
    }
}
