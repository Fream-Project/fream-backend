package org.fream.plugin;

import java.util.List;

/**
 * Plugin as the server sees it
 * @param descriptor: PluginDescriptor of the plugin
 * @param state: PluginState current state
 * @param problems: List why it is rejected or waiting, empty when enabled
 */
public record PluginInfo(PluginDescriptor descriptor, PluginState state, List<String> problems) {

    /**
     * Copies the problems, null becomes empty
     */
    public PluginInfo {
        problems = problems == null ? List.of() : List.copyOf(problems);
    }

    /**
     * Id of the plugin
     * @return String id from the descriptor
     */
    public String id() {
        return descriptor.id();
    }

    /**
     * Plugin runs
     * @return true if ENABLED
     */
    public boolean enabled() {
        return state == PluginState.ENABLED;
    }
}
