package org.fream.features.multiplayer.dto;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Lobby as the client sees it
 */
public record NetworkDto(
        UUID id,
        String name,
        UUID hostId,
        String baseIp,
        String subnetMask,
        LocalDateTime createdAt
) {}