package org.fream.plugins.optional_user;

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
public class OptionalUserPlugin implements FreamPlugin {

    /**
     * Descriptor of the test plugin
     * @return PluginDescriptor descriptor
     */
    @Override
    public PluginDescriptor descriptor() {
        return PluginDescriptor.builder("optional-user", "Optional", "1.0.0").requiredApi(">=0.3.0 <0.4.0").requiredBackend(">=0.7.0")
                .dependencies(PluginDependency.optional("not-installed", ""), PluginDependency.optional("demo", "")).build();
    }

    /**
     * Records the start
     */
    @Override
    public void onEnable() {
        org.fream.plugins.PluginCalls.record("optional-user:enable");
    }

    /**
     * Records the stop
     */
    @Override
    public void onDisable() {
        org.fream.plugins.PluginCalls.record("optional-user:disable");
    }
}
