package org.fream.features.ytdownloader;

import org.fream.mediamanagement.Media;
import org.fream.mediamanagement.MediaCategory;

/**
 * Downloads YouTube trailers as local media
 */
public interface YouTubeDownloadServiceInterface {

    /**
     * Trailers downloaded automatically during game identification
     * @return true if auto download is enabled
     */
    boolean isAutoDownloadEnabled();

    /**
     * Downloads a YouTube video and saves it as a local media entity
     * @param videoIdOrUrl: String YouTube video ID or full URL
     * @param category: MediaCategory e.g. GAME_TRAILER
     * @return Media of the saved video, null on error
     */
    Media downloadAndSaveYouTubeVideo(String videoIdOrUrl, MediaCategory category);
}