package org.fream.social.messaging;

import org.fream.mediamanagement.MediaServiceInterface;
import org.fream.social.messaging.datamessage.DataMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

/**
 * Service for managing RawMessages
 */
@Service
@Slf4j
public class RawMessageService implements RawMessageServiceInterface {

    private final RawMessageRepository rawMessageRepository;
    private final MediaServiceInterface mediaService;
    private final ChatRepository chatRepository;

    public RawMessageService(RawMessageRepository rawMessageRepository,
                             MediaServiceInterface mediaService,
                             ChatRepository chatRepository) {
        this.rawMessageRepository = rawMessageRepository;
        this.mediaService = mediaService;
        this.chatRepository = chatRepository;
    }

    /**
     * Get all RawMessages
     * @return List of RawMessages
     */
    @Override
    public List<RawMessage> findAll() {
        return List.copyOf(rawMessageRepository.findAll());
    }

    /**
     * Get a RawMessage by its ID
     * @param id UUID of the RawMessage
     * @return Optional of RawMessage
     */
    @Override
    public Optional<RawMessage> findById(UUID id) {
        return rawMessageRepository.findById(id).map(RawMessage.class::cast);
    }

    /**
     * Save a RawMessage
     * @param message RawMessage to save
     * @return Saved RawMessage
     */
    @Override
    public RawMessage save(RawMessage message) {
        RawMessage saved = rawMessageRepository.save(entity(message));
        touchChats(saved);
        return saved;
    }

    /**
     * Moves lastMessageAt of the message's chats forward to the message's time
     */
    private void touchChats(RawMessage message) {
        if (message.getChatIds() == null || message.getChatIds().isEmpty() || message.getMessage() == null) return;
        LocalDateTime at = message.getMessage().getTimestamp();
        if (at == null) return;
        for (ChatEntity chat : chatRepository.findAllById(message.getChatIds())) {
            if (chat.getLastMessageAt() == null || chat.getLastMessageAt().isBefore(at)) {
                chat.setLastMessageAt(at);
                chatRepository.save(chat);
            }
        }
    }

    /**
     * Time of the newest message of chatId, for chats created before lastMessageAt existed
     */
    @Override
    public Optional<LocalDateTime> findLastMessageTime(UUID chatId) {
        return rawMessageRepository.findAllByChatId(chatId).stream()
                .map(RawMessage::getMessage)
                .filter(Objects::nonNull)
                .map(MessageInterface::getTimestamp)
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder());
    }

    /**
     * Delete a RawMessage by its ID
     * @param id UUID of the RawMessage
     */
    @Override
    public void deleteById(UUID id) {
        rawMessageRepository.deleteById(id);
    }

    /**
     * Find all RawMessages by Chat ID
     * @param chatId UUID of the Chat
     * @return List of RawMessages
     */
    @Override
    public List<RawMessage> findAllByChatId(UUID chatId) {
        return List.copyOf(rawMessageRepository.findAllByChatId(chatId));
    }

    /**
     * Find a RawMessage by its Media ID
     * @param mediaId UUID of the Media
     * @return Optional of RawMessage, empty if not found
     */
    @Override
    public Optional<RawMessage> findByMediaId(UUID mediaId) {
        if (mediaId == null) return Optional.empty();
        return rawMessageRepository.findByMediaId(mediaId.toString()).map(RawMessage.class::cast);
    }

    /**
     * Delete a RawMessage and its associated Media entity
     * @param rawMessage RawMessage to delete
     */
    @Override
    @Transactional
    public void deleteWithFile(RawMessage rawMessage) {
        // Only messages of this service: a made-up message must not point the deletion at any media file
        RawMessageEntity entity = entity(rawMessage);
        // Check if DataMessage and has media
        if (entity.getMessage() instanceof DataMessage dataMessage) {
            if (dataMessage.getMediaId() != null) {
                try {
                    mediaService.deleteMedia(dataMessage.getMediaId());
                } catch (Exception e) {
                    log.warn("Failed to delete media entity {} for message {}: {}",
                            dataMessage.getMediaId(), rawMessage.getId(), e.getMessage());
                }
            }
        }

        // Delete RawMessage
        deleteById(entity.getId());
    }

    /**
     * Helper Method: Entity of a message loaded here
     * @param message: RawMessage
     * @return RawMessageEntity
     * @throws IllegalArgumentException not loaded by this service
     */
    private static RawMessageEntity entity(RawMessage message) {
        if (message instanceof RawMessageEntity entity) {
            return entity;
        }
        throw new IllegalArgumentException("Message " + message.getId() + " was not loaded by the RawMessageService");
    }
}
