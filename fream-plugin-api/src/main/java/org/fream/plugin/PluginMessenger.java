package org.fream.plugin;

import java.util.UUID;

/**
 * Messages of a plugin to the clients of a user, only while the plugin runs
 * Delivered like system messages, the client hands them to the plugin client part
 */
public interface PluginMessenger {

    /**
     * Maximal payload length
     */
    int MAX_PAYLOAD_CHARS = 64 * 1024;

    /**
     * Sends a message
     * @param pluginId: String sending plugin
     * @param userId: UUID receiver
     * @param type: String [a-z0-9][a-z0-9_-]{0,39}, client sees plugin.<id>.<type>
     * @param payload: String content for the client part, usually JSON, up to MAX_PAYLOAD_CHARS
     * @throws IllegalArgumentException invalid type or payload
     * @throws IllegalStateException plugin does not run
     */
    void send(String pluginId, UUID userId, String type, String payload);
}
