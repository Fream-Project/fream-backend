package org.fream.features.savegamesynchro;

import org.fream.features.savegamesynchro.entry.SaveBinding;
import org.fream.features.savegamesynchro.entry.SaveEntryKind;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

/**
 * Upload of a new version of a cloud save archive
 *
 * @param binding: SaveBinding who shares the archive
 * @param owningGameUUID: UUID owning game, GAME, GROUP
 * @param shareKey: String sharing group, GROUP, GLOBAL
 * @param entryName: String name of the save entry
 * @param perDevice: Boolean the archive belongs to the uploading device only
 * @param kind: SaveEntryKind folder or single file
 * @param checksum: String checksum of the content, the client's hash over files, not of the zip
 * @param checksumType: String e.g. "MD5"
 * @param deviceId: String uploading device
 * @param deviceName: String its name, used if the device is not stored yet
 * @param file: MultipartFile zip file
 */
public record CreateSaveGameDto(
        SaveBinding binding,
        UUID owningGameUUID,
        String shareKey,
        String entryName,
        Boolean perDevice,
        SaveEntryKind kind,
        String checksum,
        String checksumType,
        String deviceId,
        String deviceName,
        MultipartFile file
) {
    /**
     * The archive this version belongs to
     */
    public SaveSlot slot() {
        return new SaveSlot(binding, binding == SaveBinding.GLOBAL ? null : owningGameUUID, shareKey, entryName,
                Boolean.TRUE.equals(perDevice) ? deviceId : null);
    }
}
