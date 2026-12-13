package org.fream.social.messaging;

import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Service for managing Chat Entities
 */
@Service
public class ChatService implements ChatServiceInterface {

    private final ChatRepository chatRepository;
    private final RawMessageServiceInterface rawMessageService;

    public ChatService(ChatRepository chatRepository, RawMessageServiceInterface rawMessageService) {
        this.chatRepository = chatRepository;
        this.rawMessageService = rawMessageService;
    }

    /**
     * Get all Chats
     * @return List of Chats
     */
    @Override
    public List<Chat> findAll() {
        return List.copyOf(chatRepository.findAll());
    }

    /**
     * Get a Chat by its ID
     * @param id: UUID of the Chat
     * @return Optional of Chat, empty if not found
     */
    @Override
    public Optional<Chat> findById(UUID id) {
        return chatRepository.findById(id).map(Chat.class::cast);
    }

    /**
     * Get all Chats where a user is a member
     * @param chatterId: UUID UUID of the user
     * @return List of Chats
     */
    @Override
    public List<Chat> findByChatterId(UUID chatterId) {
        return chatRepository.findAll().stream()
                .filter(chat -> chat.getChattersIds().contains(chatterId))
                .map(Chat.class::cast)
                .toList();
    }

    /**
     * Chats of a user, newest message first, chats without messages last, fills lastMessageAt of chats
     * that predate the field once from their messages
     */
    @Override
    public List<Chat> findByChatterIdNewestFirst(UUID chatterId) {
        List<Chat> chats = new ArrayList<>(findByChatterId(chatterId));
        for (Chat chat : chats) {
            if (chat.getLastMessageAt() == null) {
                rawMessageService.findLastMessageTime(chat.getId()).ifPresent(at -> {
                    chat.setLastMessageAt(at);
                    chatRepository.save(entity(chat));
                });
            }
        }
        chats.sort(Comparator.comparing(Chat::getLastMessageAt, Comparator.nullsLast(Comparator.reverseOrder())));
        return chats;
    }

    /**
     * Check if a user is in a chat
     * @param chatId: UUID UUID of the chat
     * @param userId: UUID UUID of the user
     * @return Boolean indicating if the user is in the chat
     */
    @Override
    public boolean isUserInChat(UUID chatId, UUID userId) {
        Optional<ChatEntity> chatOptional = chatRepository.findById(chatId);
        if (chatOptional.isPresent()) {
            ChatEntity chat = chatOptional.get();
            return chat.getChattersIds().contains(userId);
        }
        return false;
    }

    /**
     * Get all UserIds of a Chat
     * @param chatId: UUID UUID of the Chat
     * @return Set of UserIds
     */
    @Override
    public Set<UUID> findChatterIdsByChatId(UUID chatId) {
        // Find Chat
        Optional<ChatEntity> chatOptional = chatRepository.findById(chatId);
        if (chatOptional.isPresent()) {
            ChatEntity chat = chatOptional.get();
            // Return all Chatters
            return chat.getChattersIds();
        }
        return Set.of();
    }

    /**
     * Check if a chat with the given chatterIds already exists, if not create a new one
     * @param chatterIds: Set<UUID> Set of UserIds
     * @return UUID of the created or existing Chat
     */
    @Override
    public UUID getOrCreateChat(Set<UUID> chatterIds) {
        for (ChatEntity chat : chatRepository.findAll()) {
            // Check if the chattersIds of the existing chat match the provided chatterIds
            if (chat.getChattersIds().equals(chatterIds)) {
                return chat.getId();
            }
        }

        // no one exists -> Create new chat
        ChatEntity newChat = new ChatEntity();
        newChat.setChattersIds(chatterIds);
        return chatRepository.save(newChat).getId();
    }

    /**
     * Leave a Chat
     * @param chatId: UUID UUID of the Chat
     * @param userId: UUID UUID of the User
     */
    @Override
    public void leaveChat(UUID chatId, UUID userId) {
        // Find Chat
        Optional<ChatEntity> chatOptional = chatRepository.findById(chatId);
        if (chatOptional.isPresent()) {
            ChatEntity chat = chatOptional.get();
            // remove user from chat
            chat.getChattersIds().remove(userId);
            // Check if enough users are left in the chat
            if (chat.getChattersIds().size() < 2) {
                // Delete Chat if only one user is left
                deleteChat(chat);
            } else {
                // Save changes
                chatRepository.save(chat);
            }
        }
    }

    /**
     * Helper-Method: Delete a Chat and all associated messages
     * @param chat: ChatEntity Chat Entity to delete
     */
    private void deleteChat(ChatEntity chat) {
        // Find all messages associated with this chat and delete them and their attachments
        List<RawMessage> messages = rawMessageService.findAllByChatId(chat.getId());
        messages.forEach(rawMessageService::deleteWithFile);
        chatRepository.delete(chat);
    }

    /**
     * Helper Method: Entity of a chat loaded here
     * @param chat: Chat
     * @return ChatEntity
     * @throws IllegalArgumentException not loaded by this service
     */
    private static ChatEntity entity(Chat chat) {
        if (chat instanceof ChatEntity entity) {
            return entity;
        }
        throw new IllegalArgumentException("Chat " + chat.getId() + " was not loaded by the ChatService");
    }
}
