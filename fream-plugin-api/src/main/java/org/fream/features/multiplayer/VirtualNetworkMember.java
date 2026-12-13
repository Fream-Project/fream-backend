package org.fream.features.multiplayer;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Interface for a participant within a virtual network
 */
public interface VirtualNetworkMember {
    UUID getId();
    UUID getNetworkId();
    UUID getUserId();
    String getVirtualIpAddress();
    String getVirtualMacAddress();
    LocalDateTime getJoinedAt();
}