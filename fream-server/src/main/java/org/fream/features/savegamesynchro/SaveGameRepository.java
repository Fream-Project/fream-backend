package org.fream.features.savegamesynchro;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/**
 * Repository for the versions of the cloud save archives
 */
public interface SaveGameRepository extends JpaRepository<SaveGameEntity, UUID> {

    /**
     * All versions of a user
     * @param userUUID: UUID of the user
     * @return List of versions
     */
    List<SaveGameEntity> findAllByUserUUID(UUID userUUID);

    /**
     * All versions of one archive
     * @param userUUID: UUID of the user
     * @param slotKey: String SaveSlot key
     * @return List of versions
     */
    List<SaveGameEntity> findAllByUserUUIDAndSlotKey(UUID userUUID, String slotKey);

    /**
     * All per device versions of a device
     * @param userUUID: UUID of the user
     * @param slotDeviceId: String device
     * @return List of versions
     */
    List<SaveGameEntity> findAllByUserUUIDAndSlotDeviceId(UUID userUUID, String slotDeviceId);
}
