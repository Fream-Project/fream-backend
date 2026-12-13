package org.fream.features.savegamesynchro;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.features.savegamesynchro.entry.SaveBinding;
import org.fream.features.savegamesynchro.entry.SaveEntryKind;
import org.fream.social.tracker.device.UserDevice;
import org.fream.social.tracker.device.UserDeviceServiceInterface;
import org.fream.user.OwningGame;
import org.fream.user.OwningGameServiceInterface;
import org.fream.user.UserServiceInterface;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Cloud save archives of the authenticated user, an archive is identified by its {@link SaveSlot}, every upload is
 * a new version of it
 */
@RestController
@RequestMapping("/api/user")
@Slf4j
public class SaveGameController {

    private final org.fream.permission.PermissionService permissions;

    private final SaveGameServiceInternal saveGameService;
    private final OwningGameServiceInterface owningGameService;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final UserServiceInterface userService;
    private final UserDeviceServiceInterface userDeviceService;

    public SaveGameController(SaveGameServiceInternal saveGameService,
                              OwningGameServiceInterface owningGameService,
                              JwtAuthenticationFilter jwtAuthenticationFilter,
                              UserServiceInterface userService,
                              UserDeviceServiceInterface userDeviceService,
            org.fream.permission.PermissionService permissions) {
        this.permissions = permissions;
        this.saveGameService = saveGameService;
        this.owningGameService = owningGameService;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.userService = userService;
        this.userDeviceService = userDeviceService;
    }

    /**
     * One version of an archive
     *
     * @param slotDeviceId: String device of a per-device archive, null otherwise
     * @param deviceId: String device the version was uploaded from
     * @param deviceName: String its stored name, null if the device was removed
     */
    public record SaveGameResponse(UUID saveGameUUID, SaveBinding binding, UUID owningGameUUID, String shareKey,
                                   String entryName, String slotDeviceId, SaveEntryKind kind, LocalDateTime modified,
                                   String checksum, String checksumType, String deviceId, String deviceName) {}

    /**
     * Identifies an archive, body of slot operations
     */
    public record SlotForm(SaveBinding binding, UUID owningGameUUID, String shareKey, String entryName,
                           String deviceId) {
        /**
         * Form as slot
         * @return SaveSlot of the fields
         */
        SaveSlot slot() {
            return new SaveSlot(binding, owningGameUUID, shareKey, entryName, deviceId);
        }
    }

    /**
     * All versions of the user's archives, with owningGameUUID: those of that game, GAME, GROUP and all
     * GLOBAL ones, a game uses GLOBAL archives too, versions of games the user no longer owns are deleted
     */
    @GetMapping("/save-games")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.SAVEGAME_SYNC)
    public ResponseEntity<?> listSaveGames(HttpServletRequest request,
                                           @RequestParam(required = false) UUID owningGameUUID) {
        UUID userUUID = jwtAuthenticationFilter.getCurrentUserUUID(request);
        if (owningGameUUID != null && !ownsGame(userUUID, owningGameUUID)) {
            return ResponseEntity.status(404).body("Owning game not found");
        }
        Map<UUID, Boolean> owned = new HashMap<>();
        Map<String, String> deviceNames = deviceNames(userUUID);
        List<SaveGameResponse> response = new ArrayList<>();
        for (SaveGame version : saveGameService.findAllOfUser(userUUID)) {
            if (version.getBinding() != SaveBinding.GLOBAL) {
                boolean stillOwned = owned.computeIfAbsent(version.getOwningGameUUID(), id -> ownsGame(userUUID, id));
                if (!stillOwned) {
                    saveGameService.deleteSaveGame(version);
                    continue;
                }
                if (owningGameUUID != null && !owningGameUUID.equals(version.getOwningGameUUID())) {
                    continue;
                }
            }
            response.add(toResponse(version, deviceNames));
        }
        response.sort((a, b) -> b.modified().compareTo(a.modified()));
        return ResponseEntity.ok(response);
    }

    /**
     * Download of one version, zip
     */
    @GetMapping("/save-game/{id}")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.SAVEGAME_SYNC)
    public ResponseEntity<?> getSaveGame(HttpServletRequest request, @PathVariable UUID id) {
        UUID userUUID = jwtAuthenticationFilter.getCurrentUserUUID(request);
        Optional<SaveGame> version = ownVersion(userUUID, id);
        if (version.isEmpty()) {
            return ResponseEntity.status(404).body("Save game not found");
        }
        Path archive;
        try {
            archive = saveGameService.getSaveArchivePath(version.get());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(404).body("Save game archive not found");
        }
        if (!Files.isRegularFile(archive)) {
            return ResponseEntity.status(404).body("Save game archive not found");
        }
        Resource resource = new FileSystemResource(archive);
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"savegame_" + id + ".zip\"");
        return ResponseEntity.ok()
                .headers(headers)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(resource);
    }

    /**
     * Upload of a new version, returns the version
     */
    @PostMapping("/save-game/create")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.SAVEGAME_SYNC)
    public ResponseEntity<?> createSaveGame(HttpServletRequest request,
                                            @ModelAttribute CreateSaveGameDto createDto) throws IOException {
        UUID userUUID = jwtAuthenticationFilter.getCurrentUserUUID(request);
        if (createDto.file() == null || createDto.file().isEmpty()) {
            return ResponseEntity.badRequest().body("File missing");
        }
        if (createDto.kind() == null) {
            return ResponseEntity.badRequest().body("Kind missing");
        }
        if (createDto.deviceId() == null || createDto.deviceId().isBlank()) {
            return ResponseEntity.badRequest().body("Device missing");
        }
        SaveSlot slot = createDto.slot();
        String problem = slot.problem();
        if (problem != null) {
            return ResponseEntity.badRequest().body("Invalid archive: " + problem);
        }
        if (slot.owningGameUUID() != null && !ownsGame(userUUID, slot.owningGameUUID())) {
            return ResponseEntity.status(404).body("Owning game not found");
        }
        // The client's name for itself, same as in its heartbeat, an upload can come before the first heartbeat
        userDeviceService.recordSeen(userUUID, createDto.deviceId(), createDto.deviceName());
        try {
            SaveGame saved = saveGameService.createSaveGame(userUUID, createDto);
            return ResponseEntity.ok(toResponse(saved, deviceNames(userUUID)));
        } catch (SaveGameServiceInterface.KindMismatchException e) {
            return ResponseEntity.status(409).body(Map.of("error", "KIND_MISMATCH", "message", e.getMessage()));
        }
    }

    /**
     * Makes a version the newest one again, see {@link SaveGameServiceInterface#restore}.
     */
    @PostMapping("/save-game/{id}/restore")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.SAVEGAME_SYNC)
    public ResponseEntity<?> restoreSaveGame(HttpServletRequest request, @PathVariable UUID id,
                                             @RequestParam(required = false) String deviceId) throws IOException {
        UUID userUUID = jwtAuthenticationFilter.getCurrentUserUUID(request);
        Optional<SaveGame> version = ownVersion(userUUID, id);
        if (version.isEmpty()) {
            return ResponseEntity.status(404).body("Save game not found");
        }
        SaveGame restored = saveGameService.restore(version.get(), deviceId);
        return ResponseEntity.ok(toResponse(restored, deviceNames(userUUID)));
    }

    /**
     * Deletes one version, own ones, admins any
     */
    @PostMapping("/save-game/delete")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.SAVEGAME_SYNC)
    public ResponseEntity<?> deleteSaveGame(HttpServletRequest request, @RequestParam UUID saveGameUUID) {
        UUID userUUID = jwtAuthenticationFilter.getCurrentUserUUID(request);
        Optional<SaveGame> version = saveGameService.findById(saveGameUUID);
        if (version.isEmpty()) {
            return ResponseEntity.status(404).body("Save game not found");
        }
        boolean admin = org.fream.permission.CurrentUser.isAdmin();
        if (!version.get().getUserUUID().equals(userUUID) && !admin) {
            return ResponseEntity.status(403).body("You are not allowed to delete this save game");
        }
        saveGameService.deleteSaveGame(version.get());
        return ResponseEntity.ok().body("SaveGame deleted!");
    }

    /**
     * Deletes all versions of one of the user's archives, e.g. an entry no longer used
     */
    @PostMapping("/save-games/delete-slot")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.SAVEGAME_SYNC)
    public ResponseEntity<?> deleteSlot(HttpServletRequest request, @RequestBody SlotForm form) {
        UUID userUUID = jwtAuthenticationFilter.getCurrentUserUUID(request);
        SaveSlot slot = form.slot();
        String problem = slot.problem();
        if (problem != null) {
            return ResponseEntity.badRequest().body("Invalid archive: " + problem);
        }
        int deleted = saveGameService.deleteSlot(userUUID, slot);
        return ResponseEntity.ok(Map.of("deleted", deleted));
    }

    /**
     * Helper Method: Version of the user only
     * @param userUUID: UUID of the user
     * @param id: UUID of the version
     * @return Optional version, empty for versions of others
     */
    private Optional<SaveGame> ownVersion(UUID userUUID, UUID id) {
        return saveGameService.findById(id).filter(v -> v.getUserUUID().equals(userUUID));
    }

    /**
     * Helper Method: Owning game belongs to the user
     * @param userUUID: UUID of the user
     * @param owningGameUUID: UUID of the owning game
     * @return true if it is the user's
     */
    private boolean ownsGame(UUID userUUID, UUID owningGameUUID) {
        if (owningGameUUID == null) {
            return false;
        }
        Optional<OwningGame> owningGame = owningGameService.findById(owningGameUUID);
        return owningGame.isPresent() && owningGame.get().getUserUUID().equals(userUUID);
    }

    /**
     * Helper Method: Stored device names of a user
     * @param userUUID: UUID of the user
     * @return Map device id to name
     */
    private Map<String, String> deviceNames(UUID userUUID) {
        Map<String, String> names = new HashMap<>();
        for (UserDevice device : userDeviceService.findAll(userUUID)) {
            names.put(device.getDeviceId(), device.getName());
        }
        return names;
    }

    /**
     * Helper Method: Version as response with device name
     * @param version: SaveGame version
     * @param deviceNames: Map device id to name
     * @return SaveGameResponse
     */
    private static SaveGameResponse toResponse(SaveGame version, Map<String, String> deviceNames) {
        return new SaveGameResponse(
                version.getId(),
                version.getBinding(),
                version.getOwningGameUUID(),
                version.getShareKey(),
                version.getEntryName(),
                version.getSlotDeviceId(),
                version.getKind(),
                version.getModifiedOn(),
                version.getChecksum(),
                version.getChecksumType(),
                version.getDeviceId(),
                version.getDeviceId() != null ? deviceNames.get(version.getDeviceId()) : null
        );
    }
}
