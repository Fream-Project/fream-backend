package org.fream.social.tracker;

import org.fream.social.tracker.dto.DeviceInfoDto;

import java.util.List;
import java.util.UUID;

/**
 * Public operations of {@link OnlineTracker} for controllers, services and plugins
 */
public interface OnlineTrackerInterface {

    /**
     * Set User online state
     * @param userId: UUID of the User to set online
     */
    void setOnline(UUID userId);

    /**
     * Touches a device timestamp when requests with X-Fream-Device-Id arrive
     * @param userId: UUID of the user
     * @param deviceId: String id of the device
     * @param deviceName: String name of the device
     */
    void touchDevice(UUID userId, String deviceId, String deviceName);

    /**
     * Online devices of a user account
     * @param userId: UUID of the user
     * @return List of devices
     */
    List<DeviceInfoDto> getOnlineDevices(UUID userId);

    /**
     * Check if User is online
     * @param userId: UUID of the User to check online state
     * @return true if User is online, false otherwise
     */
    boolean isOnline(UUID userId);
}
