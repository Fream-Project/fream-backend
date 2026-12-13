package org.fream.social.messaging;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Public operations of {@link RawMessageService} for controllers, services and plugins
 */
public interface RawMessageServiceInterface {

    /**
     * Get all RawMessages
     * @return List of RawMessages
     */
    List<RawMessage> findAll();

    /**
     * Get a RawMessage by its ID
     * @param id UUID of the RawMessage
     * @return Optional of RawMessage
     */
    Optional<RawMessage> findById(UUID id);

    /**
     * Save a RawMessage
     * @param message RawMessage to save
     * @return Saved RawMessage
     */
    RawMessage save(RawMessage message);

    /**
     * Time of the newest message of a chat
     * @param chatId: UUID of the chat
     * @return Optional time, empty without messages
     */
    Optional<LocalDateTime> findLastMessageTime(UUID chatId);

    /**
     * Delete a RawMessage by its ID
     * @param id UUID of the RawMessage
     */
    void deleteById(UUID id);

    /**
     * Find all RawMessages by Chat ID
     * @param chatId UUID of the Chat
     * @return List of RawMessages
     */
    List<RawMessage> findAllByChatId(UUID chatId);

    /**
     * Find a RawMessage by its Media ID
     * @param mediaId UUID of the Media
     * @return Optional of RawMessage, empty if not found
     */
    Optional<RawMessage> findByMediaId(UUID mediaId);

    /**
     * Delete a RawMessage and its associated Media entity
     * @param rawMessage RawMessage to delete
     */
    void deleteWithFile(RawMessage rawMessage);
}
