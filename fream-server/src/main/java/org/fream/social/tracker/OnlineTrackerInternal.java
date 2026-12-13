package org.fream.social.tracker;

import org.fream.social.tracker.dto.DeviceHeartbeatForm;
import org.fream.social.tracker.dto.DeviceInfoDto;
import org.fream.social.tracker.dto.RemoteDeviceCommandDto;

import java.util.List;
import java.util.UUID;

/**
 * The clients' device protocol, heartbeat, remote commands
 * Server-internal part of {@link OnlineTrackerInterface}, not in the plugin API
 */
public interface OnlineTrackerInternal extends OnlineTrackerInterface {

    /**
     * Update full device state, installed games, running game, downloads, screen resolution
     * and return all online devices of the same user
     */
    List<DeviceInfoDto> updateDeviceHeartbeat(UUID userId, DeviceHeartbeatForm form);

    /**
     * Enqueue a remote command for a specific target device of the same user account
     */
    void enqueueDeviceCommand(UUID userId, RemoteDeviceCommandDto command);

    /**
     * Drain all pending remote commands for a specific device
     */
    List<RemoteDeviceCommandDto> drainDeviceCommands(UUID userId, String deviceId);
}
