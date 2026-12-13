package org.fream.social.messaging.systemmessage;

import org.fream.social.messaging.MessageInterface;
import org.fream.social.messaging.types.MessageType;
import org.fream.social.messaging.types.SystemMessageType;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * System Message implementation of MessageInterface
 * Represents system messages for notification handling
 */
@Getter
@Setter
@NoArgsConstructor
public class SystemMessage implements MessageInterface {
    private SystemMessageType systemMessageType;
    private UUID senderId;
    private LocalDateTime timestamp;
    /**
     * Content of a plugin message, plugin.&lt;id&gt;.&lt;type&gt;, null for core messages
     */
    private String payload;


    @Override
    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    @Override
    public UUID getSenderId() {
        return senderId;
    }

    @Override
    public MessageType getType() {
        return MessageType.SYSTEM;
    }

    public SystemMessage(SystemMessageType systemMessageType, UUID senderId) {
        this.systemMessageType = systemMessageType;
        this.senderId = senderId;
        this.timestamp = LocalDateTime.now();
    }

    public SystemMessage(SystemMessageType systemMessageType, UUID senderId, String payload) {
        this(systemMessageType, senderId);
        this.payload = payload;
    }
}
