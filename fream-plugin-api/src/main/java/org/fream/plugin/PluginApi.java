package org.fream.plugin;

/**
 * Version of the plugin API module, plugins name the versions they work with in their descriptor
 */
public final class PluginApi {

    /**
     * Minor only adds, major changed or removed something plugins use
     * While 0.x a minor step can still break plugins
     */
    public static final String VERSION = "0.3.1";

    private PluginApi() {
    }
}
