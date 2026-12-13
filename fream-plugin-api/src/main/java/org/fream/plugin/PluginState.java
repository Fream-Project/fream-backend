package org.fream.plugin;

/**
 * State of a plugin in the running server
 */
public enum PluginState {
    /**
     * Running
     */
    ENABLED,
    /**
     * Switched off in the plugin menu
     */
    DISABLED,
    /**
     * Switched on, but a plugin it needs is switched off or not running
     */
    WAITING_FOR_DEPENDENCY,
    /**
     * Does not meet its requirements, see the reasons, not usable until fixed
     */
    REJECTED
}
