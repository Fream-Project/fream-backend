package org.fream.social.tracker.device;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository of the known devices
 */
public interface UserDeviceRepository extends JpaRepository<UserDeviceEntity, UUID> {

    /**
     * Device of a user
     * @param userUUID: UUID user
     * @param deviceId: String device
     * @return Optional device
     */
    Optional<UserDeviceEntity> findByUserUUIDAndDeviceId(UUID userUUID, String deviceId);

    /**
     * Devices of a user
     * @param userUUID: UUID user
     * @return List of devices
     */
    List<UserDeviceEntity> findAllByUserUUID(UUID userUUID);
}
