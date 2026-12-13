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
import org.fream.social.tracker.dto.DeviceHeartbeatForm;
import org.fream.social.tracker.dto.DeviceInfoDto;
import org.fream.social.tracker.dto.RemoteDeviceCommandDto;
import org.fream.user.UserServiceInterface;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Service for tracking online users, multi-device states, and sending system messages
 */
@Service
public class OnlineTracker implements OnlineTrackerInternal {

    private final FreamEvents events;

    private final Map<UUID, LocalDateTime> onlineUserStorage;
    private final Map<UUID, Map<String, DeviceInfoDto>> userDevicesStorage;
    private final Map<String, Queue<RemoteDeviceCommandDto>> deviceCommandQueues;

    private final MessagingTrackerInterface messagingTracker;
    private final FriendRelationServiceInterface friendRelationService;
    private final RawMessageServiceInterface rawMessageService;
    private final UserServiceInterface userService;

    public OnlineTracker(MessagingTrackerInterface messagingTracker,
                         FriendRelationServiceInterface friendRelationService,
                         RawMessageServiceInterface rawMessageService,
                         UserServiceInterface userService,
                         FreamEvents events) {
        this.events = events;
        this.onlineUserStorage = new ConcurrentHashMap<>();
        this.userDevicesStorage = new ConcurrentHashMap<>();
        this.deviceCommandQueues = new ConcurrentHashMap<>();
        this.messagingTracker = messagingTracker;
        this.friendRelationService = friendRelationService;
        this.rawMessageService = rawMessageService;
        this.userService = userService;
    }

    /**
     * Cleanup function for online tracking: scheduled call every minute
     * Checks if user online state or device state has expired
     */
    @Scheduled(fixedRate = 60000)
    private void cleanup() {
        LocalDateTime now = LocalDateTime.now();

        // Remove stale devices, no heartbeat for more than 20 seconds
        cleanupStaleDevices(now);

        onlineUserStorage.entrySet().removeIf(entry -> {
            LocalDateTime lastOnline = entry.getValue();
            if (lastOnline.isBefore(now.minusMinutes(1))) {
                userService.findById(entry.getKey()).ifPresent(user -> {
                    user.setLastOnline(lastOnline);
                    userService.save(user);
                    createIsOfflineSystemMessage(entry.getKey());
                });
                userDevicesStorage.remove(entry.getKey());
                return true;
            }
            return false;
        });
    }

    /**
     * Removes individual devices that have not sent a heartbeat within the last 20 seconds
     */
    private void cleanupStaleDevices(LocalDateTime now) {
        LocalDateTime deviceCutoff = now.minusSeconds(20);
        userDevicesStorage.forEach((userId, devicesMap) -> {
            devicesMap.entrySet().removeIf(devEntry -> {
                boolean expired = devEntry.getValue().lastSeen().isBefore(deviceCutoff);
                if (expired) {
                    deviceCommandQueues.remove(commandQueueKey(userId, devEntry.getKey()));
                }
                return expired;
            });
        });
    }

    /**
     * Set User online state
     * @param userId: UUID of the User to set online
     */
    @Override
    public void setOnline(UUID userId) {
        if (userId == null) return;

        if (onlineUserStorage.containsKey(userId)) {
            onlineUserStorage.replace(userId, LocalDateTime.now());
        } else {
            onlineUserStorage.put(userId, LocalDateTime.now());
            createIsOnlineSystemMessage(userId);
        }

        cleanup();
    }

    /**
     * Touch a device timestamp when HTTP requests with X-Fream-Device-Id arrive
     */
    @Override
    public void touchDevice(UUID userId, String deviceId, String deviceName) {
        if (userId == null || deviceId == null || deviceId.isBlank()) return;
        setOnline(userId);

        Map<String, DeviceInfoDto> devices = userDevicesStorage.computeIfAbsent(userId, k -> new ConcurrentHashMap<>());
        devices.compute(deviceId.trim(), (id, existing) -> {
            if (existing != null) {
                return new DeviceInfoDto(
                        existing.deviceId(),
                        (deviceName != null && !deviceName.isBlank()) ? deviceName.trim() : existing.deviceName(),
                        existing.platform(),
                        existing.screenWidth(),
                        existing.screenHeight(),
                        existing.installedGameIds(),
                        existing.runningGameId(),
                        existing.activeDownloads(),
                        existing.remotePlayActive(),
                        existing.activeStreamSessionId(),
                        LocalDateTime.now()
                );
            }
            return new DeviceInfoDto(
                    id,
                    (deviceName != null && !deviceName.isBlank()) ? deviceName.trim() : "Fream PC",
                    "linux",
                    1280,
                    720,
                    List.of(),
                    null,
                    Map.of(),
                    false,
                    null,
                    LocalDateTime.now()
            );
        });
    }

    /**
     * Update full device state, installed games, running game, downloads, screen resolution
     * and return all online devices of the same user
     */
    @Override
    public List<DeviceInfoDto> updateDeviceHeartbeat(UUID userId, DeviceHeartbeatForm form) {
        if (userId == null || form == null || form.deviceId() == null || form.deviceId().isBlank()) {
            return List.of();
        }
        setOnline(userId);

        String cleanDeviceId = form.deviceId().trim();
        String cleanName = (form.deviceName() != null && !form.deviceName().isBlank())
                ? form.deviceName().trim()
                : "Fream Device";
        String cleanPlatform = (form.platform() != null && !form.platform().isBlank())
                ? form.platform().trim()
                : "linux";

        DeviceInfoDto updated = new DeviceInfoDto(
                cleanDeviceId,
                cleanName,
                cleanPlatform,
                form.screenWidth() > 0 ? form.screenWidth() : 1280,
                form.screenHeight() > 0 ? form.screenHeight() : 720,
                form.installedGameIds() != null ? List.copyOf(form.installedGameIds()) : List.of(),
                (form.runningGameId() != null && !form.runningGameId().isBlank()) ? form.runningGameId().trim() : null,
                form.activeDownloads() != null ? Map.copyOf(form.activeDownloads()) : Map.of(),
                form.remotePlayActive(),
                form.activeStreamSessionId(),
                LocalDateTime.now()
        );

        Map<String, DeviceInfoDto> devices = userDevicesStorage.computeIfAbsent(userId, k -> new ConcurrentHashMap<>());
        devices.put(cleanDeviceId, updated);

        cleanupStaleDevices(LocalDateTime.now());
        return new ArrayList<>(devices.values());
    }

    /**
     * Get all currently online devices for a user account
     */
    @Override
    public List<DeviceInfoDto> getOnlineDevices(UUID userId) {
        if (userId == null) return List.of();
        cleanupStaleDevices(LocalDateTime.now());
        Map<String, DeviceInfoDto> devices = userDevicesStorage.get(userId);
        if (devices == null) return List.of();
        return new ArrayList<>(devices.values());
    }

    /**
     * Enqueue a remote command for a specific target device of the same user account
     */
    @Override
    public void enqueueDeviceCommand(UUID userId, RemoteDeviceCommandDto command) {
        if (userId == null || command == null || command.targetDeviceId() == null) return;
        String key = commandQueueKey(userId, command.targetDeviceId().trim());
        Queue<RemoteDeviceCommandDto> queue = deviceCommandQueues.computeIfAbsent(key, k -> new ConcurrentLinkedQueue<>());
        // Cap queue size to prevent memory leaks
        while (queue.size() >= 32) {
            queue.poll();
        }
        queue.add(command);
    }

    /**
     * Drain all pending remote commands for a specific device
     */
    @Override
    public List<RemoteDeviceCommandDto> drainDeviceCommands(UUID userId, String deviceId) {
        if (userId == null || deviceId == null || deviceId.isBlank()) return List.of();
        String key = commandQueueKey(userId, deviceId.trim());
        Queue<RemoteDeviceCommandDto> queue = deviceCommandQueues.get(key);
        if (queue == null || queue.isEmpty()) return List.of();

        List<RemoteDeviceCommandDto> drained = new ArrayList<>();
        RemoteDeviceCommandDto cmd;
        while ((cmd = queue.poll()) != null) {
            drained.add(cmd);
        }
        return drained;
    }

    /**
     * Helper Method: Key of the command queue of a device
     * @param userId: UUID user
     * @param deviceId: String device
     * @return String key
     */
    private String commandQueueKey(UUID userId, String deviceId) {
        return userId.toString() + "::" + deviceId;
    }

    /**
     * Check if User is online
     * @param userId: UUID of the User to check online state
     * @return true if User is online, false otherwise
     */
    @Override
    public boolean isOnline(UUID userId) {
        cleanup();
        return onlineUserStorage.containsKey(userId);
    }

    /**
     * Helper-Method: Create System Message for going online and send it to all friends of the user
     * @param userId: UUID of the User who is going online
     */
    private void createIsOnlineSystemMessage(UUID userId) {
        events.publish(new CoreEvents.UserOnline(userId));
        RawMessage systemMessage = new RawMessageEntity();
        systemMessage.setChatIds(null);
        systemMessage.setMessage(new SystemMessage(SystemMessageType.ONLINE, userId));
        systemMessage = rawMessageService.save(systemMessage);
        List<FriendRelation> friends = friendRelationService.findAllWithUserInRelation(userId);
        for (FriendRelation friendRelation : friends) {
            UUID otherUserId = friendRelation.getOtherUUID(userId);
            messagingTracker.trackMessage(otherUserId, systemMessage.getId());
        }
    }

    /**
     * Helper-Method: Create System Message for going offline and send it to all friends of the user
     * @param userId: UUID of the User who is going offline
     */
    private void createIsOfflineSystemMessage(UUID userId) {
        events.publish(new CoreEvents.UserOffline(userId));
        RawMessage systemMessage = new RawMessageEntity();
        systemMessage.setChatIds(null);
        systemMessage.setMessage(new SystemMessage(SystemMessageType.OFFLINE, userId));
        systemMessage = rawMessageService.save(systemMessage);
        List<FriendRelation> friends = friendRelationService.findAllWithUserInRelation(userId);
        for (FriendRelation friendRelation : friends) {
            UUID otherUserId = friendRelation.getOtherUUID(userId);
            messagingTracker.trackMessage(otherUserId, systemMessage.getId());
        }
    }
}