package org.fream.plugin;

import org.fream.social.messaging.MessagingTrackerInterface;
import org.fream.social.messaging.RawMessage;
import org.fream.social.messaging.RawMessageEntity;
import org.fream.social.messaging.RawMessageServiceInterface;
import org.fream.social.messaging.systemmessage.SystemMessage;
import org.fream.social.messaging.types.SystemMessageType;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Plugin messages as system messages of type plugin.&lt;id&gt;.&lt;type&gt, with a payload, pulled by the clients
 */
@Service
public class PluginMessengerService implements PluginMessenger {

    static final Pattern TYPE = Pattern.compile("[a-z0-9][a-z0-9_-]{0,39}");

    /**
     * Looked up when used: plugin classes may depend on this service while the registry creates them
     */
    private final ObjectProvider<PluginRegistryInterface> registry;
    private final RawMessageServiceInterface rawMessages;
    private final MessagingTrackerInterface tracker;

    public PluginMessengerService(ObjectProvider<PluginRegistryInterface> registry, RawMessageServiceInterface rawMessages,
                                  MessagingTrackerInterface tracker) {
        this.registry = registry;
        this.rawMessages = rawMessages;
        this.tracker = tracker;
    }

    /**
     * Sends a message of a plugin to the clients of a user
     * @param pluginId: String plugin
     * @param userId: UUID user
     * @param type: String message type
     * @param payload: String JSON payload
     */
    @Override
    public void send(String pluginId, UUID userId, String type, String payload) {
        if (userId == null) {
            throw new IllegalArgumentException("Receiver is missing");
        }
        if (type == null || !TYPE.matcher(type).matches()) {
            throw new IllegalArgumentException("Invalid message type: " + type);
        }
        if (payload == null || payload.length() > MAX_PAYLOAD_CHARS) {
            throw new IllegalArgumentException("Payload missing or longer than " + MAX_PAYLOAD_CHARS + " characters");
        }
        if (pluginId == null || !registry.getObject().isEnabled(pluginId)) {
            throw new IllegalStateException("Plugin " + pluginId + " does not run");
        }
        RawMessage message = new RawMessageEntity();
        message.setChatIds(null);
        message.setMessage(new SystemMessage(SystemMessageType.of("plugin." + pluginId + "." + type), null, payload));
        message = rawMessages.save(message);
        tracker.trackMessage(userId, message.getId());
    }
}
