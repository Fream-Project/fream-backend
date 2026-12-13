package org.fream.plugins.demo;

import org.fream.plugin.FreamPlugin;
import org.fream.plugin.PermissionDefinition;
import org.fream.plugin.PluginDescriptor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Test plugin, profile plugin-test only
 */
@Component
@Profile("plugin-test")
public class DemoPlugin implements FreamPlugin {

    /**
     * Descriptor of the test plugin
     * @return PluginDescriptor descriptor
     */
    @Override
    public PluginDescriptor descriptor() {
        return PluginDescriptor.builder("demo", "Demo", "1.2.0").requiredApi(">=0.3.0 <0.4.0").requiredBackend(">=0.7.0").author("Fream").description("Test")
                .permissions(new PermissionDefinition("plugin.demo.edit", "Edit", "Edit demo things", false))
                .limits(new org.fream.plugin.LimitDefinition("plugin.demo.max_notes", "Notes", "Notes per user", 3, ""))
                .clientBundle("plugin.json", false).configPage("admin/config.html").build();
    }

    /**
     * Records the start
     */
    @Override
    public void onEnable() {
        org.fream.plugins.PluginCalls.record("demo:enable");
    }

    /**
     * Records the stop
     */
    @Override
    public void onDisable() {
        org.fream.plugins.PluginCalls.record("demo:disable");
    }
}
