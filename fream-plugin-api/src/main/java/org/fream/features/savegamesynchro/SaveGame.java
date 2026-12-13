package org.fream.features.savegamesynchro;

import org.fream.features.savegamesynchro.entry.SaveBinding;
import org.fream.features.savegamesynchro.entry.SaveEntryKind;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * One version of a cloud save archive, see SaveSlot
 */
public interface SaveGame {

    UUID getId();

    /**
     * User the archive belongs to
     */
    UUID getUserUUID();

    SaveBinding getBinding();

    /**
     * Owning game for GAME and GROUP, null for GLOBAL
     */
    UUID getOwningGameUUID();

    /**
     * Sharing group for GROUP and GLOBAL, null for GAME
     */
    String getShareKey();

    String getEntryName();

    /**
     * Device of a per device archive, else null
     */
    String getSlotDeviceId();

    /**
     * SaveSlot key of the archive
     */
    String getSlotKey();

    /**
     * Folder or single file, download into the other kind is refused
     */
    SaveEntryKind getKind();

    /**
     * Media entity holding the zip file
     */
    UUID getMediaId();

    LocalDateTime getModifiedOn();

    String getChecksum();

    /**
     * Checksum type, e.g. MD5
     */
    String getChecksumType();

    /**
     * Device the version was uploaded from
     */
    String getDeviceId();

    /**
     * Slot of the archive
     * @return SaveSlot built from the fields
     */
    default SaveSlot slot() {
        return new SaveSlot(getBinding(), getOwningGameUUID(), getShareKey(), getEntryName(), getSlotDeviceId());
    }
}
