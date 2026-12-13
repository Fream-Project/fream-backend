package org.fream.social.tracker.dto;

/**
 * Command sent from one device of a user to another device of the same user
 * Types DOWNLOAD_GAME, START_REMOTE_PLAY, STOP_REMOTE_PLAY, SAVE_CONFLICT and SAVE_CONFLICT_ANSWER
 * SAVE_CONFLICT goes host to viewer, saves differ locally and in the cloud, payload lists them
 * SAVE_CONFLICT_ANSWER goes viewer to host with the choice per entry in payload
 */
public record RemoteDeviceCommandDto(
        String commandId,
        String sourceDeviceId,
        String targetDeviceId,
        String type,
        String gameId,
        String sessionId,
        Integer clientWidth,
        Integer clientHeight,
        String launchMode,
        Integer bitrateKbps,
        String codec,
        /**
         * Remote Play: max, frame rate chosen by the viewer, 0 = unlimited, the game renders at it
         */
        Integer maxFps,
        /**
         * Command specific data as JSON text, SAVE_CONFLICT, SAVE_CONFLICT_ANSWER
         */
        String payload
) {}