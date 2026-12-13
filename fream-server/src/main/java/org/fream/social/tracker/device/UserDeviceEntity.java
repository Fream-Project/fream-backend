package org.fream.social.tracker.device;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Device a user has used Fream on, kept after it goes offline, the OnlineTracker presence is not
 * Save archives refer to it, also weeks later
 * Same machine under two Fream users is two rows with the same device ID
 */
@Entity
@Table(name = "user_device", uniqueConstraints = @UniqueConstraint(columnNames = {"user_uuid", "device_id"}))
@Getter
@Setter
@NoArgsConstructor
public class UserDeviceEntity implements UserDevice {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_uuid", nullable = false)
    private UUID userUUID;

    /**
     * ID the client generated once for this machine
     */
    @Column(name = "device_id", nullable = false)
    private String deviceId;

    /**
     * Display name, the client's device name, e.g. the host name
     */
    private String name;

    private LocalDateTime firstSeen;

    private LocalDateTime lastSeen;
}
