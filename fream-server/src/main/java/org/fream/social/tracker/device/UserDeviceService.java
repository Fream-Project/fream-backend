package org.fream.social.tracker.device;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stored devices of the users, see {@link UserDeviceEntity}.
 */
@Service
public class UserDeviceService implements UserDeviceServiceInterface {

    /**
     * "Last seen" is written at most this often, heartbeats come every few seconds
     */
    static final Duration LAST_SEEN_RESOLUTION = Duration.ofMinutes(5);
    /**
     * Name of a device that was never named by its client
     */
    public static final String UNNAMED = "Fream Device";

    private final UserDeviceRepository repository;
    private final TransactionTemplate transaction;

    public UserDeviceService(UserDeviceRepository repository, PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.transaction = new TransactionTemplate(transactionManager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * One lock per user + device: see {@link #recordSeen}.
     */
    private final Map<String, Object> locks = new ConcurrentHashMap<>();

    /**
     * Records that deviceId of userId is in use: creates it, or updates its name / last seen
     * <p>
     * Every window of a client sends heartbeats, so several requests of one device arrive at the same moment
     * Without the lock both found no row and both inserted it, unique key violation, 500. The lock is held until
     * the own transaction, REQUIRES_NEW, also when called from an upload has committed, so the next caller finds
     * the row
     *
     * @param name: String the client's device name, blank = keep the stored one
     * @return the stored device, or empty for a blank device ID
     */
    @Override
    public Optional<UserDevice> recordSeen(UUID userId, String deviceId, String name) {
        if (userId == null || deviceId == null || deviceId.isBlank()) {
            return Optional.empty();
        }
        String cleanId = deviceId.trim();
        Object lock = locks.computeIfAbsent(userId + "::" + cleanId, key -> new Object());
        synchronized (lock) {
            return Optional.of(transaction.execute(status -> upsert(userId, cleanId, name)));
        }
    }

    /**
     * Helper Method: Creates or updates the device row, last seen now
     * @param userId: UUID user
     * @param cleanId: String trimmed device id
     * @param name: String device name, blank keeps the old one
     * @return UserDeviceEntity saved
     */
    private UserDeviceEntity upsert(UUID userId, String cleanId, String name) {
        String cleanName = name == null || name.isBlank() ? null : name.trim();
        // The database keeps microseconds: the same value in memory and stored
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
        UserDeviceEntity device = repository.findByUserUUIDAndDeviceId(userId, cleanId).orElse(null);
        if (device == null) {
            device = new UserDeviceEntity();
            device.setUserUUID(userId);
            device.setDeviceId(cleanId);
            device.setName(cleanName != null ? cleanName : UNNAMED);
            device.setFirstSeen(now);
            device.setLastSeen(now);
            return repository.save(device);
        }
        boolean renamed = cleanName != null && !cleanName.equals(device.getName());
        boolean stale = device.getLastSeen() == null || device.getLastSeen().isBefore(now.minus(LAST_SEEN_RESOLUTION));
        if (renamed || stale) {
            if (renamed) {
                device.setName(cleanName);
            }
            device.setLastSeen(now);
            device = repository.save(device);
        }
        return device;
    }

    /**
     * All stored devices of a user, most recently seen first
     */
    @Override
    public List<UserDevice> findAll(UUID userId) {
        return repository.findAllByUserUUID(userId).stream()
                .sorted(Comparator.comparing(UserDeviceEntity::getLastSeen,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .map(UserDevice.class::cast)
                .toList();
    }

    /**
     * Device of a user
     * @param userId: UUID user
     * @param deviceId: String device
     * @return Optional device, empty for null input
     */
    @Override
    public Optional<UserDevice> find(UUID userId, String deviceId) {
        if (userId == null || deviceId == null) {
            return Optional.empty();
        }
        return repository.findByUserUUIDAndDeviceId(userId, deviceId.trim()).map(UserDevice.class::cast);
    }

    /**
     * Name of a device for display, empty if it is not, any longer stored
     */
    @Override
    public Optional<String> nameOf(UUID userId, String deviceId) {
        return find(userId, deviceId).map(UserDevice::getName);
    }

    /**
     * Removes a stored device. @return false if it did not exist
     */
    @Override
    @Transactional
    public boolean delete(UUID userId, String deviceId) {
        if (userId == null || deviceId == null) {
            return false;
        }
        Optional<UserDeviceEntity> device = repository.findByUserUUIDAndDeviceId(userId, deviceId.trim());
        device.ifPresent(repository::delete);
        return device.isPresent();
    }
}
