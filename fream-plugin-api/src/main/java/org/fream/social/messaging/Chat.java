package org.fream.social.messaging;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.UUID;

/**
 * Chat as the rest of the backend sees it, stored as ChatEntity
 */
public interface Chat {

    UUID getId();

    Set<UUID> getChattersIds();

    void setChattersIds(Set<UUID> chattersIds);

    LocalDateTime getLastMessageAt();

    void setLastMessageAt(LocalDateTime lastMessageAt);
}
