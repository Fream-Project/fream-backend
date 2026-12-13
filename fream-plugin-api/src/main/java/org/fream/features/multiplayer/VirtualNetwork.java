package org.fream.features.multiplayer;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Interface for virtual Multiplayer Network, the lobby
 */
public interface VirtualNetwork {
    UUID getId();
    String getName();
    UUID getHostId();
    String getBaseIp();
    String getSubnetMask();
    LocalDateTime getCreatedAt();
}