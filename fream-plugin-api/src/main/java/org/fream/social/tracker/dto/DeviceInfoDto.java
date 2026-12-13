package org.fream.social.tracker.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Online device of the current user account
 * @param platform: String operating system of the client
 * @param installedGameIds: List of installed game ids
 * @param runningGameId: String running game, null if none
 * @param activeDownloads: Map game id to download progress
 * @param remotePlayActive: boolean device streams a game
 * @param activeStreamSessionId: String id of the stream session, null if none
 */
public record DeviceInfoDto(
        String deviceId,
        String deviceName,
        String platform,
        int screenWidth,
        int screenHeight,
        List<String> installedGameIds,
        String runningGameId,
        Map<String, Double> activeDownloads,
        boolean remotePlayActive,
        String activeStreamSessionId,
        LocalDateTime lastSeen
) {}