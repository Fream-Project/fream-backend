package org.fream.social.tracker;

import org.fream.events.CoreEvents;
import org.fream.events.FreamEvents;
import org.fream.social.friend.FriendRelation;
import org.fream.social.friend.FriendRelationServiceInterface;
import org.fream.social.messaging.MessagingTrackerInterface;
import org.fream.social.messaging.RawMessage;
import org.fream.social.messaging.RawMessageEntity;
import org.fream.social.messaging.RawMessageServiceInterface;
import org.fream.social.messaging.systemmessage.SystemMessage;
import org.fream.social.messaging.types.SystemMessageType;
import org.fream.user.OwningGame;
import org.fream.user.OwningGameServiceInterface;
import jakarta.transaction.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Service for tracking gaming sessions and sending system messages
 * TODO REWORK! Too Complex!
 */
@Service
public class GamingTracker implements GamingTrackerInterface {

    private final FreamEvents events;

    private static final Logger log = LoggerFactory.getLogger(GamingTracker.class);

    // owningGameId to last ping
    private final Map<UUID, LocalDateTime> gamingUserStorage = new ConcurrentHashMap<>();
    // owningGameId to session start
    private final Map<UUID, LocalDateTime> gamingSessionStorage = new ConcurrentHashMap<>();
    // userId to active owningGameId
    private final Map<UUID, UUID> userActiveGameStorage = new ConcurrentHashMap<>();

    private final MessagingTrackerInterface messagingTracker;
    private final FriendRelationServiceInterface friendRelationService;
    private final RawMessageServiceInterface rawMessageService;
    private final OwningGameServiceInterface owningGameService;

    public GamingTracker(MessagingTrackerInterface messagingTracker,
                         FriendRelationServiceInterface friendRelationService,
                         RawMessageServiceInterface rawMessageService,
                         OwningGameServiceInterface owningGameService,
                         FreamEvents events) {
        this.events = events;
        this.messagingTracker = messagingTracker;
        this.friendRelationService = friendRelationService;
        this.rawMessageService = rawMessageService;
        this.owningGameService = owningGameService;
    }

    /**
     * Set User is Gaming rn its OwningGameId
     * @param owningGameId: UUID of the OwningGame
     */
    @Override
    @Transactional
    public void setGaming(UUID owningGameId) {
        LocalDateTime now = LocalDateTime.now();

        // Check if owningGameId is already in gamingUserStorage
        if (gamingUserStorage.containsKey(owningGameId)) {
            // Game is already gamed, update timestamp
            gamingUserStorage.put(owningGameId, now);
            return;
        }

        // If not, fetch the OwningGame and check if it exists
        Optional<OwningGame> owningGameOpt = owningGameService.findById(owningGameId);
        if (owningGameOpt.isEmpty()) {
            log.warn("OwningGame not found. ID: {}", owningGameId);
            return;
        }

        // Get Owning Game and User UUID
        OwningGame owningGame = owningGameOpt.get();
        UUID userId = owningGame.getUserUUID();

        // Check if User is already gaming
        // TODO: WHAT HAPPENS IF A USER PLAYS MULTIPLE GAMES AT ONCE? SHOULD ALLOWED!
        UUID previousGameId = userActiveGameStorage.get(userId);
        if (previousGameId != null && !previousGameId.equals(owningGameId)) {
            log.info("User (UUID: {}) changed Game. Stop Old Session for OwningGame: {}", userId, previousGameId);
            stopGamingInternal(previousGameId, userId);
        }

        // Create new session
        gamingUserStorage.put(owningGameId, now);
        gamingSessionStorage.put(owningGameId, now);
        userActiveGameStorage.put(userId, owningGameId);

        events.publish(new CoreEvents.GameSessionStarted(userId, owningGame.getGameUUID()));
        // Send System Message to Users Friends that User started gaming
        createGamingStartedSystemMessage(userId);
    }

    /**
     * Set User is not Gaming anymore a specific OwningGameId
     * @param owningGameId: UUID of the OwningGame to stop gaming for
     */
    @Override
    @Transactional
    public void stopGaming(UUID owningGameId) {
        // Get Optional OwningGame
        Optional<OwningGame> owningGameOpt = owningGameService.findById(owningGameId);
        // Users UUID of the Owning Game or null, if not present
        UUID userId = owningGameOpt.map(OwningGame::getUserUUID).orElse(null);
        // Stop Gaming Internal with OwningGameId and UserId
        stopGamingInternal(owningGameId, userId);
    }


    /**
     * Helper-Method: Stop Gaming Interval Internal at Backend
     * @param owningGameId: UUID of the OwningGame
     * @param userId: UUID of the User of the OwningGame
     */
    private void stopGamingInternal(UUID owningGameId, UUID userId) {
        // Get last Timestamp, ping and the start Timestamp of the session
        LocalDateTime lastPing = gamingUserStorage.remove(owningGameId);
        LocalDateTime sessionStart = gamingSessionStorage.remove(owningGameId);

        // If user is present, remove him from the active game list
        if (userId != null) {
            userActiveGameStorage.remove(userId, owningGameId);
        }

        double sessionMinutes = lastPing != null && sessionStart != null
                ? Duration.between(sessionStart, lastPing).getSeconds() / 60.0 : 0;

        // Calculate Playtime and update OwningGame
        if (lastPing != null && sessionStart != null) {
            long secondsPlayed = Duration.between(sessionStart, lastPing).getSeconds();
            double minutesPlayed = secondsPlayed / 60.0;

            // Set Playtime and Last Played Timestamp
            owningGameService.findById(owningGameId).ifPresent(owningGame -> {
                owningGame.setLastPlayed(lastPing);
                double currentPlaytime = owningGame.getPlaytimeMinutes();
                owningGame.setPlaytimeMinutes(currentPlaytime + minutesPlayed);
                owningGameService.save(owningGame);
            });
        }

        // Send System Message to Users Friends that User stopped gaming
        if (userId != null) {
            if (sessionStart != null) {
                UUID gameId = owningGameService.findById(owningGameId).map(OwningGame::getGameUUID).orElse(null);
                events.publish(new CoreEvents.GameSessionEnded(userId, gameId, sessionMinutes));
            }
            createGamingEndedSystemMessage(userId);
        }
    }

    /**
     * Check if a User is currently gaming a specific OwningGame
     * @param owningGameId: UUID of the OwningGame
     * @return true if User is gaming the specified game, false otherwise
     */
    @Override
    public boolean isGaming(UUID owningGameId) {
        return gamingUserStorage.containsKey(owningGameId);
    }


    /**
     * Cleanup Function for gaming tracking: scheduled call every minute
     * Remove expired gaming sessions from storage
     */
    @Scheduled(fixedRate = 60000)
    @Transactional
    public void cleanup() {
        LocalDateTime now = LocalDateTime.now();

        gamingUserStorage.forEach((owningGameId, lastPing) -> {

            // Last playing timestamp is older than 1 minute -> session expired
            // If session expired, stop gaming
            if (lastPing.isBefore(now.minusMinutes(1))) {
                Optional<OwningGame> owningGameOpt = owningGameService.findById(owningGameId);
                UUID userId = owningGameOpt.map(OwningGame::getUserUUID).orElse(null);

                stopGamingInternal(owningGameId, userId);
            }
        });
    }

    /**
     * Helper-Method: Create a System Message for all Friends of a User that the User started gaming
     * @param userId: UUID of the User who started gaming
     */
    private void createGamingStartedSystemMessage(UUID userId) {
        // Create Raw Message Object for Notification
        RawMessage systemMessage = new RawMessageEntity();
        // System Message has no chatID, because it is a notification
        systemMessage.setChatIds(null);
        // Set Message to new System Message, Type GAME_STARTED
        systemMessage.setMessage(new SystemMessage(SystemMessageType.GAME_STARTED, userId));
        // Save Raw Message
        systemMessage = rawMessageService.save(systemMessage);
        // Find all friends of the user, of userId
        List<FriendRelation> friends = friendRelationService.findAllWithUserInRelation(userId);
        // Send Notification Message to all friends of userId
        for (FriendRelation friendRelation : friends) {
            // Get friends UUID
            UUID otherUserId = friendRelation.getOtherUUID(userId);
            // track Message
            messagingTracker.trackMessage(otherUserId, systemMessage.getId());
        }
    }

    /**
     * Helper-Method: Create a System Message for all Friends of a User that the User stopped gaming
     * @param userId: UUID of the User who stopped gaming
     */
    private void createGamingEndedSystemMessage(UUID userId) {
        // Create Raw Message Object for Notification
        RawMessage systemMessage = new RawMessageEntity();
        // System Message has no chatID, because it is a notification
        systemMessage.setChatIds(null);
        // Set Message to new System Message, Type GAME_ENDED
        systemMessage.setMessage(new SystemMessage(SystemMessageType.GAME_ENDED, userId));
        // Save Raw Message
        systemMessage = rawMessageService.save(systemMessage);
        // Find all friends of the user, of userId
        List<FriendRelation> friends = friendRelationService.findAllWithUserInRelation(userId);
        // Send Notification Message to all friends of userId
        for (FriendRelation friendRelation : friends) {
            // Get friends UUID
            UUID otherUserId = friendRelation.getOtherUUID(userId);
            // track Message
            messagingTracker.trackMessage(otherUserId, systemMessage.getId());
        }
    }
}