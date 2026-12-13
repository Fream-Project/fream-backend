package org.fream.features.savegamesynchro;

import org.fream.events.CoreEvents;
import org.fream.events.FreamEvents;
import org.fream.mediamanagement.Media;
import org.fream.mediamanagement.MediaCategory;
import org.fream.mediamanagement.MediaServiceInterface;
import org.fream.mediamanagement.MultipartFileUpload;
import org.fream.settings.SettingsServiceInterface;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Versions of the users' cloud save archives
 */
@Service
@Slf4j
public class SaveGameService implements SaveGameServiceInternal {

    private final FreamEvents events;

    private final SaveGameRepository saveGameRepository;
    private final MediaServiceInterface mediaService;
    private final SettingsServiceInterface settingsService;

    private final org.fream.plugin.PermissionCheck permissions;

    public SaveGameService(SaveGameRepository saveGameRepository,
                           MediaServiceInterface mediaService,
                           SettingsServiceInterface settingsService,
                           FreamEvents events,
                           @org.springframework.context.annotation.Lazy org.fream.plugin.PermissionCheck permissions) {
        this.permissions = permissions;
        this.events = events;
        this.saveGameRepository = saveGameRepository;
        this.mediaService = mediaService;
        this.settingsService = settingsService;
    }

    private static final Comparator<SaveGame> NEWEST_FIRST =
            Comparator.comparing(SaveGame::getModifiedOn, Comparator.nullsLast(Comparator.reverseOrder()));

    /**
     * Version by id
     * @param saveGameUUID: UUID of the version
     * @return Optional version
     */
    @Override
    public Optional<SaveGame> findById(UUID saveGameUUID) {
        return saveGameRepository.findById(saveGameUUID).map(e -> e);
    }

    /**
     * All versions of all archives of a user
     * @param userUUID: UUID of the user
     * @return List of versions
     */
    @Override
    public List<SaveGame> findAllOfUser(UUID userUUID) {
        return new ArrayList<>(saveGameRepository.findAllByUserUUID(userUUID));
    }

    /**
     * All versions of one archive
     * @param userUUID: UUID of the user
     * @param slot: SaveSlot of the archive
     * @return List newest first
     */
    @Override
    public List<SaveGame> findSlot(UUID userUUID, SaveSlot slot) {
        List<SaveGame> versions = new ArrayList<>(saveGameRepository.findAllByUserUUIDAndSlotKey(userUUID, slot.key()));
        versions.sort(NEWEST_FIRST);
        return versions;
    }

    /**
     * Stores an uploaded archive as newest version
     * Kind check fails before anything is written and must not mark the caller transaction rollback only, controller answers 409
     * @param userUUID: UUID of the user
     * @param dto: CreateSaveGameDto with slot, kind and file
     * @return SaveGame new version
     * @throws KindMismatchException archive holds the other kind
     */
    @Override
    @Transactional(noRollbackFor = KindMismatchException.class)
    public SaveGame createSaveGame(UUID userUUID, CreateSaveGameDto dto) throws IOException {
        SaveSlot slot = dto.slot();
        List<SaveGame> existing = findSlot(userUUID, slot);
        if (!existing.isEmpty() && existing.getFirst().getKind() != dto.kind()) {
            throw new KindMismatchException("archive " + slot.key() + " holds " + existing.getFirst().getKind()
                    + ", upload is " + dto.kind());
        }

        Media media = mediaService.uploadMedia(MultipartFileUpload.of(dto.file()), MediaCategory.SAVE_GAME, userUUID);

        SaveGameEntity entity = new SaveGameEntity();
        entity.setUserUUID(userUUID);
        entity.setSlot(slot);
        entity.setKind(dto.kind());
        entity.setMediaId(media.getId());
        entity.setModifiedOn(LocalDateTime.now());
        entity.setChecksum(dto.checksum());
        entity.setChecksumType(dto.checksumType());
        entity.setDeviceId(dto.deviceId());
        SaveGameEntity saved = saveGameRepository.save(entity);
        events.publish(new CoreEvents.SaveArchiveCreated(saved.getUserUUID(), saved.getId()));

        cleanupExcessSaveGames(userUUID, slot);
        return saved;
    }

    /**
     * Copy of an older version as newest, every client downloads it on next sync
     * @param version: SaveGame to restore
     * @param deviceId: String device that restores
     * @return SaveGame new copy
     */
    @Override
    @Transactional
    public SaveGame restore(SaveGame version, String deviceId) throws IOException {
        Media media = mediaService.findById(version.getMediaId())
                .orElseThrow(() -> new IllegalArgumentException("Media not found for ID: " + version.getMediaId()));
        Media copy = mediaService.saveFromFile(mediaService.getPhysicalPath(media).toFile(), MediaCategory.SAVE_GAME,
                version.getUserUUID());

        SaveGameEntity entity = new SaveGameEntity();
        entity.setUserUUID(version.getUserUUID());
        entity.setSlot(version.slot());
        entity.setKind(version.getKind());
        entity.setMediaId(copy.getId());
        entity.setModifiedOn(LocalDateTime.now());
        entity.setChecksum(version.getChecksum());
        entity.setChecksumType(version.getChecksumType());
        entity.setDeviceId(deviceId != null && !deviceId.isBlank() ? deviceId.trim() : version.getDeviceId());
        SaveGameEntity saved = saveGameRepository.save(entity);
        events.publish(new CoreEvents.SaveArchiveCreated(saved.getUserUUID(), saved.getId()));

        cleanupExcessSaveGames(version.getUserUUID(), version.slot());
        return saved;
    }

    /**
     * Deletes a version with its file
     * @param saveGame: SaveGame to delete, null ignored
     */
    @Override
    @Transactional
    public void deleteSaveGame(SaveGame saveGame) {
        if (saveGame == null) return;
        if (saveGame.getMediaId() != null) {
            mediaService.deleteMedia(saveGame.getMediaId());
        }
        if (saveGame.getId() != null) {
            saveGameRepository.deleteById(saveGame.getId());
        }
    }

    /**
     * Deletes all versions of an archive
     * @param userUUID: UUID of the user
     * @param slot: SaveSlot of the archive
     * @return int deleted versions
     */
    @Override
    @Transactional
    public int deleteSlot(UUID userUUID, SaveSlot slot) {
        List<SaveGame> versions = findSlot(userUUID, slot);
        versions.forEach(this::deleteSaveGame);
        return versions.size();
    }

    /**
     * Deletes all per device archives of a device
     * @param userUUID: UUID of the user
     * @param deviceId: String device
     * @return int deleted versions
     */
    @Override
    @Transactional
    public int deleteDeviceArchives(UUID userUUID, String deviceId) {
        if (deviceId == null || deviceId.isBlank()) {
            return 0;
        }
        List<SaveGameEntity> versions = saveGameRepository.findAllByUserUUIDAndSlotDeviceId(userUUID, deviceId.trim());
        versions.forEach(this::deleteSaveGame);
        return versions.size();
    }

    /**
     * Removes the oldest versions beyond the role limit, newest always kept
     * @param userUUID: UUID of the user
     * @param slot: SaveSlot of the archive
     */
    @Override
    @Transactional
    public void cleanupExcessSaveGames(UUID userUUID, SaveSlot slot) {
        // Role limit per user, -1 = keep all, at least the newest one is always kept
        long limit = permissions.limit(userUUID, org.fream.permission.CorePermissions.LIMIT_SAVEGAME_HISTORY);
        List<SaveGame> versions = findSlot(userUUID, slot);
        if (limit == org.fream.plugin.LimitDefinition.UNLIMITED) {
            return;
        }
        int maxSaves = (int) Math.max(1, Math.min(limit, Integer.MAX_VALUE));
        if (versions.size() <= maxSaves) {
            return;
        }
        for (int i = maxSaves; i < versions.size(); i++) {
            deleteSaveGame(versions.get(i));
        }
    }

    /**
     * Archive file of a version on disk
     * @param saveGame: SaveGame version
     * @return Path of the zip
     * @throws IllegalArgumentException no media or media gone
     */
    @Override
    public Path getSaveArchivePath(SaveGame saveGame) {
        if (saveGame.getMediaId() == null) {
            throw new IllegalArgumentException("SaveGame has no associated mediaId");
        }
        Media media = mediaService.findById(saveGame.getMediaId())
                .orElseThrow(() -> new IllegalArgumentException("Media not found for ID: " + saveGame.getMediaId()));
        return mediaService.getPhysicalPath(media);
    }
}
