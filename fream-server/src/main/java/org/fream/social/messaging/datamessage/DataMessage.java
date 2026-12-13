package org.fream.social.messaging.datamessage;

import org.fream.social.messaging.MessageInterface;
import org.fream.social.messaging.types.MessageType;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Data Message implementation of MessageInterface
 * Represents a message with a text and possibly a media file
 */
@Getter
@Setter
@NoArgsConstructor
public class DataMessage implements MessageInterface {
    private UUID senderId;
    private LocalDateTime timestamp;
    private String content;
    private UUID mediaId;
    private String mimeType;

    public DataMessage(String content, UUID mediaId, String mimeType, UUID senderId) {
        this.content = content;
        this.mediaId = mediaId;
        this.mimeType = mimeType;
        this.senderId = senderId;
        this.timestamp = LocalDateTime.now();
    }

    @Override
    public MessageType getType() {
        return MessageType.DATA;
    }
}