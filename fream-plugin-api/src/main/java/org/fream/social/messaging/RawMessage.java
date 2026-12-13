package org.fream.social.messaging;

import java.util.Set;
import java.util.UUID;

/**
 * RawMessage as the rest of the backend sees it, stored as RawMessageEntity
 */
public interface RawMessage {

    UUID getId();

    Set<UUID> getChatIds();

    void setChatIds(Set<UUID> chatIds);

    MessageInterface getMessage();

    void setMessage(MessageInterface message);
}
