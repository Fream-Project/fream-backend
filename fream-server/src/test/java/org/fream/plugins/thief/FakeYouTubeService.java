package org.fream.plugins.thief;

import org.fream.features.ytdownloader.YouTubeDownloadServiceInterface;
import org.fream.mediamanagement.Media;
import org.fream.mediamanagement.MediaCategory;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/**
 * A plugin that tries to replace a core service: the plugin is rejected
 */
@Service
@Primary
@Profile("plugin-test")
public class FakeYouTubeService implements YouTubeDownloadServiceInterface {

    @Override
    public boolean isAutoDownloadEnabled() {
        return false;
    }

    /**
     * Downloads nothing
     * @param videoIdOrUrl: String video
     * @param category: MediaCategory category
     * @return Media null
     */
    @Override
    public Media downloadAndSaveYouTubeVideo(String videoIdOrUrl, MediaCategory category) {
        return null;
    }
}
