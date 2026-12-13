package org.fream.features.multiplayer.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * @param permissions: List<String> the member's lobby rights, call.voice, call.screenshare, remoteplay.host,
 * remoteplay.join: media runs peer to peer, so the clients enforce them on both sides
 */
public record NetworkMemberDto(
        UUID memberId,
        UUID userId,
        String virtualIpAddress,
        String virtualMacAddress,
        LocalDateTime joinedAt,
        List<String> permissions
) {}
