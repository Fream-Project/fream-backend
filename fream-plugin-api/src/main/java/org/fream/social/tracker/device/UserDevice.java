package org.fream.social.tracker.device;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * UserDevice as the rest of the backend sees it, stored as UserDeviceEntity
 */
public interface UserDevice {

    UUID getId();

    void setId(UUID id);

    UUID getUserUUID();

    void setUserUUID(UUID userUUID);

    String getDeviceId();

    void setDeviceId(String deviceId);

    String getName();

    void setName(String name);

    LocalDateTime getFirstSeen();

    void setFirstSeen(LocalDateTime firstSeen);

    LocalDateTime getLastSeen();

    void setLastSeen(LocalDateTime lastSeen);
}
