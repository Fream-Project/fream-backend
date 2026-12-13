package org.fream.plugin;

import java.util.Map;

/**
 * Sends a PluginEvent to every listener, other plugins and the core
 * Core sets the sending plugin from the calling code, a plugin can only send in its own name
 * Delivered like core events, after commit on a background thread
 */
public interface PluginEvents {

    /**
     * Maximal length of a type
     */
    int MAX_TYPE = 64;
    /**
     * Maximal size of the data counted as JSON text
     */
    int MAX_DATA_CHARS = 16_384;

    /**
     * Sends an event
     * @param type: String a-z, 0-9, dot, underscore and minus, starting with letter or digit, at most MAX_TYPE characters
     * @param data: Map text, numbers, booleans, null, lists and maps with text keys, copied, null for empty
     * @throws IllegalArgumentException invalid type or data, data too large
     * @throws IllegalStateException not called from the code of a plugin
     */
    void publish(String type, Map<String, ?> data);
}
