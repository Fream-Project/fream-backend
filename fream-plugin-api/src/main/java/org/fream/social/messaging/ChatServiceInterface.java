package org.fream.social.messaging;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Public operations of {@link ChatService} for controllers, services and plugins
 */
public interface ChatServiceInterface {

    /**
     * Get all Chats
     * @return List of Chats
     */
    List<Chat> findAll();

    /**
     * Get a Chat by its ID
     * @param id: UUID of the Chat
     * @return Optional of Chat, empty if not found
     */
    Optional<Chat> findById(UUID id);

    /**
     * Get all Chats where a user is a member
     * @param chatterId: UUID UUID of the user
     * @return List of Chats
     */
    List<Chat> findByChatterId(UUID chatterId);

    /**
     * Chats of a user, newest message first, chats without messages last
     * Fills lastMessageAt of old chats once from their messages
     * @param chatterId: UUID of the user
     * @return List of chats
     */
    List<Chat> findByChatterIdNewestFirst(UUID chatterId);

    /**
     * Check if a user is in a chat
     * @param chatId: UUID UUID of the chat
     * @param userId: UUID UUID of the user
     * @return Boolean indicating if the user is in the chat
     */
    boolean isUserInChat(UUID chatId, UUID userId);

    /**
     * Get all UserIds of a Chat
     * @param chatId: UUID UUID of the Chat
     * @return Set of UserIds
     */
    Set<UUID> findChatterIdsByChatId(UUID chatId);

    /**
     * Check if a chat with the given chatterIds already exists, if not create a new one
     * @param chatterIds: Set<UUID> Set of UserIds
     * @return UUID of the created or existing Chat
     */
    UUID getOrCreateChat(Set<UUID> chatterIds);

    /**
     * Leave a Chat
     * @param chatId: UUID UUID of the Chat
     * @param userId: UUID UUID of the User
     */
    void leaveChat(UUID chatId, UUID userId);
}
