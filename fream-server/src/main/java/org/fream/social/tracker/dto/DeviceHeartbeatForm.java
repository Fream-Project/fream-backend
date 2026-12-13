package org.fream.social.tracker.dto;

import java.util.List;
import java.util.Map;

/**
 * Request body sent periodically by each logged-in Fream device
 */
public record DeviceHeartbeatForm(
        String deviceId,
        String deviceName,
        String platform,
        int screenWidth,
        int screenHeight,
        List<String> installedGameIds,
        String runningGameId,
        Map<String, Double> activeDownloads,
        boolean remotePlayActive,
        String activeStreamSessionId
) {}