package org.fream.social.messaging;

import org.fream.social.messaging.types.MessageType;
import jakarta.transaction.Transactional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Messaging Tracker for Notification System
 */
@Service
@Slf4j
public class MessagingTracker implements MessagingTrackerInterface {
    private final RawMessageServiceInterface rawMessageService;
    // user id to message ids
    private final Map<UUID, Set<UUID>> chatStorage;
    private final ChatServiceInterface chatService;

    public MessagingTracker(RawMessageServiceInterface rawMessageService, ChatServiceInterface chatService) {
        this.rawMessageService = rawMessageService;
        this.chatStorage = new ConcurrentHashMap<>();
        this.chatService = chatService;
    }

    /**
     * Cleanup old Messages from Storage
     * called every minute
     */
    @Scheduled(fixedRate = 60000)
    @Transactional
    public void cleanup() {
        // Get actual time
        LocalDateTime now = LocalDateTime.now();

        // For every user in the storage
        chatStorage.forEach((_, messageIds) -> {
            AtomicBoolean delete = new AtomicBoolean(false);
            // check all messages for deletion
            // delete if notification is older than 1 minute or chat doesn't exist anymore
            messageIds.removeIf(messageId -> {
                Optional<RawMessage> rawMessageOpt = rawMessageService.findById(messageId);
                if (rawMessageOpt.isEmpty()) {
                    log.warn("Tracked Message for cleanup not found: {}", messageId);
                    delete.set(true);
                } else {
                    RawMessage rawMessage = rawMessageOpt.get();

                    // Chats of Message dont exist
                    boolean chatDontExist = rawMessage.getChatIds().stream()
                            .noneMatch(chatId -> chatService.findById(chatId).isPresent());
                    // Message is older than 1 minute
                    boolean isToOld = rawMessage.getMessage().getTimestamp().isBefore(now.minusMinutes(1));
                    // Message is a System Message
                    boolean isSystemMessage = rawMessage.getMessage().getType() == MessageType.SYSTEM;

                    // Delete Message if chat doesn't exist anymore, isnt a System Message and is older than 1 minute
                    // Or if its a System Message and is older than 1 minute
                    delete.set((chatDontExist && isToOld && !isSystemMessage) || (isSystemMessage && isToOld));

                    // Delete Message from DB if it's present, juts a Notification System Message and to old
                    if (delete.get()) {
                        rawMessageService.deleteWithFile(rawMessage);
                    }
                }

                return delete.get();
            });
        });
    }

    /**
     * Track a Message for a User
     * @param receiverId UUID of the receiving User
     * @param messageId UUID of the Message
     */
    @Override
    public void trackMessage(UUID receiverId, UUID messageId) {
        Optional<RawMessage> rawMessage = rawMessageService.findById(messageId);
        if (rawMessage.isPresent()) {
            chatStorage.computeIfAbsent(receiverId, _ -> ConcurrentHashMap.newKeySet()).add(messageId);
        } else {
            log.warn("Message for tracking not found: {}. Not tracked.", messageId);
        }
    }

    /**
     * Pull all Messages for a User
     * @param meId UUID of the User
     * @return Set of Message UUIDs
     */
    @Override
    public Set<UUID> pullMessages(UUID meId) {
        Set<UUID> messages = chatStorage.remove(meId);

        if (messages == null || messages.isEmpty()) {
            return Collections.emptySet();
        }

        return messages;
    }
}