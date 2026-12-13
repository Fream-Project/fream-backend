package org.fream.social.tracker.device;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Public operations of {@link UserDeviceService} for controllers, services and plugins
 */
public interface UserDeviceServiceInterface {

    /**
     * Records that a device of a user is in use, creates it or updates name and last seen
     * Every client window sends heartbeats, so requests of one device arrive at the same moment
     * Without the lock both found no row and inserted it, unique key violation and 500
     * Lock held until the own REQUIRES_NEW transaction committed, so the next caller finds the row
     * @param userId: UUID of the user
     * @param deviceId: String id of the device
     * @param name: String device name of the client, blank keeps the stored one
     * @return Optional stored device, empty for a blank device ID
     */
    Optional<UserDevice> recordSeen(UUID userId, String deviceId, String name);

    /**
     * Devices of a user
     * @param userId: UUID of the user
     * @return List of devices
     */
    List<UserDevice> findAll(UUID userId);

    /**
     * Device of a user
     * @param userId: UUID of the user
     * @param deviceId: String id of the device
     * @return Optional device
     */
    Optional<UserDevice> find(UUID userId, String deviceId);

    /**
     * Name of a device
     * @param userId: UUID of the user
     * @param deviceId: String id of the device
     * @return Optional name
     */
    Optional<String> nameOf(UUID userId, String deviceId);

    /**
     * Deletes a device
     * @param userId: UUID of the user
     * @param deviceId: String id of the device
     * @return true if deleted
     */
    boolean delete(UUID userId, String deviceId);
}
