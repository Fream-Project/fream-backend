package org.fream.social.tracker;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.features.savegamesynchro.SaveGameServiceInterface;
import org.fream.social.tracker.device.UserDeviceServiceInterface;
import org.fream.social.tracker.dto.DeviceHeartbeatForm;
import org.fream.social.tracker.dto.DeviceInfoDto;
import org.fream.social.tracker.dto.RemoteDeviceCommandDto;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;

/**
 * REST Controller for multi-device presence, remote library state sync, and remote play commands
 */
@RestController
@RequestMapping("/api/devices")
public class DevicePresenceController {

    private final org.fream.permission.PermissionService permissions;

    private final OnlineTrackerInternal onlineTracker;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final UserDeviceServiceInterface userDeviceService;
    private final SaveGameServiceInterface saveGameService;

    public DevicePresenceController(OnlineTrackerInternal onlineTracker, JwtAuthenticationFilter jwtAuthenticationFilter,
                                    UserDeviceServiceInterface userDeviceService, SaveGameServiceInterface saveGameService,
            org.fream.permission.PermissionService permissions) {
        this.permissions = permissions;
        this.onlineTracker = onlineTracker;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.userDeviceService = userDeviceService;
        this.saveGameService = saveGameService;
    }

    /**
     * A stored device of the user
     *
     * @param online: boolean currently sending heartbeats
     */
    public record KnownDeviceResponse(String deviceId, String name, LocalDateTime firstSeen, LocalDateTime lastSeen,
                                      boolean online) {}

    /**
     * Periodic heartbeat from a client device reporting its installed games, running game,
     * active downloads, and screen resolution, returns all online devices of the user and pending commands
     */
    @PostMapping("/heartbeat")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> heartbeat(@RequestBody DeviceHeartbeatForm form, HttpServletRequest request) {
        UUID currentUserId = jwtAuthenticationFilter.getCurrentUserUUID(request);
        if (currentUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("User not authenticated");
        }

        List<DeviceInfoDto> devices = onlineTracker.updateDeviceHeartbeat(currentUserId, form);
        userDeviceService.recordSeen(currentUserId, form.deviceId(), form.deviceName());
        List<RemoteDeviceCommandDto> commands = onlineTracker.drainDeviceCommands(currentUserId, form.deviceId());

        return ResponseEntity.ok(Map.of(
                "devices", devices,
                "commands", commands
        ));
    }

    /**
     * Get all currently online devices for the authenticated user account
     */
    @GetMapping("/list")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> listOnlineDevices(HttpServletRequest request) {
        UUID currentUserId = jwtAuthenticationFilter.getCurrentUserUUID(request);
        if (currentUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("User not authenticated");
        }
        return ResponseEntity.ok(onlineTracker.getOnlineDevices(currentUserId));
    }

    /**
     * All devices the user has used Fream on, also offline ones, most recently seen first
     */
    @GetMapping("/known")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> listKnownDevices(HttpServletRequest request) {
        UUID currentUserId = jwtAuthenticationFilter.getCurrentUserUUID(request);
        if (currentUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("User not authenticated");
        }
        Set<String> online = new HashSet<>();
        onlineTracker.getOnlineDevices(currentUserId).forEach(d -> online.add(d.deviceId()));
        List<KnownDeviceResponse> devices = userDeviceService.findAll(currentUserId).stream()
                .map(d -> new KnownDeviceResponse(d.getDeviceId(), d.getName(), d.getFirstSeen(), d.getLastSeen(),
                        online.contains(d.getDeviceId())))
                .toList();
        return ResponseEntity.ok(devices);
    }

    /**
     * Removes a stored device, deleteSaves also deletes its per device save archives, e.g. emulator settings
     * Its versions of shared archives stay, shown without device name
     * A device still in use is stored again with its next heartbeat
     */
    @DeleteMapping("/known/{deviceId}")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.DEVICES_MANAGE)
    public ResponseEntity<?> deleteKnownDevice(@PathVariable String deviceId,
                                               @RequestParam(defaultValue = "false") boolean deleteSaves,
                                               HttpServletRequest request) {
        UUID currentUserId = jwtAuthenticationFilter.getCurrentUserUUID(request);
        if (currentUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("User not authenticated");
        }
        if (!userDeviceService.delete(currentUserId, deviceId)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Device not found");
        }
        int deletedSaves = deleteSaves ? saveGameService.deleteDeviceArchives(currentUserId, deviceId) : 0;
        return ResponseEntity.ok(Map.of("deletedSaves", deletedSaves));
    }

    /**
     * Send a command, e.g. DOWNLOAD_GAME, START_REMOTE_PLAY, STOP_REMOTE_PLAY to another device of the same user
     */
    @PostMapping("/command")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> sendDeviceCommand(@RequestBody RemoteDeviceCommandDto command, HttpServletRequest request) {
        UUID currentUserId = jwtAuthenticationFilter.getCurrentUserUUID(request);
        if (currentUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("User not authenticated");
        }
        if (command.targetDeviceId() == null || command.targetDeviceId().isBlank()) {
            return ResponseEntity.badRequest().body("Missing targetDeviceId");
        }
        for (String needed : requiredFor(command.type())) {
            if (!org.fream.permission.CurrentUser.has(needed)) {
                String name = permissions.definition(needed).map(d -> d.name()).orElse(needed);
                throw new org.fream.permission.PermissionException("PERMISSION_DENIED",
                        "You are missing the permission: " + name, needed);
            }
        }

        RemoteDeviceCommandDto enriched = new RemoteDeviceCommandDto(
                command.commandId() != null ? command.commandId() : UUID.randomUUID().toString(),
                command.sourceDeviceId(),
                command.targetDeviceId(),
                command.type(),
                command.gameId(),
                command.sessionId(),
                command.clientWidth(),
                command.clientHeight(),
                command.launchMode(),
                command.bitrateKbps(),
                command.codec(),
                command.maxFps(),
                command.payload()
        );

        onlineTracker.enqueueDeviceCommand(currentUserId, enriched);
        return ResponseEntity.ok(Map.of("status", "queued", "commandId", enriched.commandId()));
    }

    /**
     * Rights a command to an own device needs, by type
     */
    static java.util.List<String> requiredFor(String type) {
        String t = type == null ? "" : type;
        return switch (t) {
            case "START_REMOTE_PLAY", "STOP_REMOTE_PLAY" -> java.util.List.of(org.fream.permission.CorePermissions.REMOTEPLAY_OWN);
            case "DOWNLOAD_GAME" -> java.util.List.of(org.fream.permission.CorePermissions.DEVICES_MANAGE,
                    org.fream.permission.CorePermissions.GAME_DOWNLOAD);
            case "SAVE_CONFLICT", "SAVE_CONFLICT_ANSWER" -> java.util.List.of(org.fream.permission.CorePermissions.SAVEGAME_SYNC);
            default -> java.util.List.of(org.fream.permission.CorePermissions.DEVICES_MANAGE);
        };
    }
}
