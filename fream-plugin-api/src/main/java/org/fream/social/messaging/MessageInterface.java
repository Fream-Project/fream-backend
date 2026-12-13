package org.fream.social.messaging;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import org.fream.social.messaging.types.MessageType;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Interface for all Message Types
 */
@JsonTypeInfo(
        use = JsonTypeInfo.Id.CLASS,
        include = JsonTypeInfo.As.PROPERTY,
        property = "@class"
)
public interface MessageInterface {
    /**
     * Get UUID of the sender of the message
     * @return UUID of the sender
     */
    UUID getSenderId();

    /**
     * Get the timestamp of the message
     * @return LocalDateTime of the message
     */
    LocalDateTime getTimestamp();

    /**
     * Get the type of the message
     * @return {@link MessageType} of the message
     */
    @JsonIgnore
    MessageType getType();
}