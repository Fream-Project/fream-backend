package org.fream.features.ytdownloader;

import org.fream.mediamanagement.Media;
import org.fream.mediamanagement.MediaCategory;
import org.fream.mediamanagement.MediaServiceInterface;
import org.fream.settings.Setting;
import org.fream.settings.SettingCategory;
import org.fream.settings.SettingDefinition;
import org.fream.settings.SettingsServiceInterface;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * YouTube DLTP Service for downloading Trailers/Videos directly from YouTube
 * Implementation of the YouTubeDownloadServiceInterface
 */
@Service
@Slf4j
public class YouTubeDownloadService implements YouTubeDownloadServiceInterface {

    private final MediaServiceInterface mediaService;
    private final SettingsServiceInterface settingsService;

    public YouTubeDownloadService(MediaServiceInterface mediaService, SettingsServiceInterface settingsService) {
        this.mediaService = mediaService;
        this.settingsService = settingsService;
    }

    /**
     * Registers the yt-dlp and ffmpeg settings on start
     */
    @PostConstruct
    public void initSettings() {
        // Setting for the Path of yt-dlp
        settingsService.registerDefaultSetting(new SettingDefinition("yt-dlp Executable Path", "yt_dlp_path", SettingCategory.API, "yt-dlp"));
        // Setting for ffmpeg Path
        settingsService.registerDefaultSetting(new SettingDefinition("FFmpeg Executable Path", "ffmpeg_path", SettingCategory.API, "/usr/bin/ffmpeg"));
        // Setting for targeted Download Resolution
        settingsService.registerDefaultSetting(new SettingDefinition("YouTube Download Resolution", "yt_dlp_resolution", SettingCategory.API, "1080p"));
        // Setting if Trailers should be autodownloaded
        settingsService.registerDefaultSetting(new SettingDefinition("Auto Download YouTube Trailers on Identify", "yt_dlp_auto_download", SettingCategory.API, "false"));
    }

    @Override
    public boolean isAutoDownloadEnabled() {
        return settingsService.findByKey("yt_dlp_auto_download")
                .map(s -> Boolean.parseBoolean(s.getValue()))
                .orElse(false);
    }

    /**
     * Downloads a YouTube video with yt-dlp and stores it as media
     * @param videoIdOrUrl: String video id or URL
     * @param category: MediaCategory e.g. GAME_TRAILER
     * @return Media stored, null on error
     */
    @Override
    public Media downloadAndSaveYouTubeVideo(String videoIdOrUrl, MediaCategory category) {
        // Check if URL is present and valid
        if (videoIdOrUrl == null || videoIdOrUrl.isBlank()) {
            log.warn("[YouTubeDownloadService] Empty YouTube identifier provided.");
            return null;
        }

        // URL or just ID?
        String youtubeUrl = (videoIdOrUrl.startsWith("http://") || videoIdOrUrl.startsWith("https://"))
                ? videoIdOrUrl
                : "https://www.youtube.com/watch?v=" + videoIdOrUrl;

        // get yt-dlp path from settings
        String ytDlpPath = settingsService.findByKey("yt_dlp_path")
                .map(Setting::getValue)
                .orElse("yt-dlp");

        // get ffmpeg path from settings
        String ffmpegPath = settingsService.findByKey("ffmpeg_path")
                .map(Setting::getValue)
                .orElse("/usr/bin/ffmpeg");

        // get targeted resolution from settings
        String resRaw = settingsService.findByKey("yt_dlp_resolution")
                .map(Setting::getValue)
                .orElse("1080p");

        // shrink resolution just to numbers
        String maxHeight = resRaw.replaceAll("[^0-9]", "");
        if (maxHeight.isBlank()) {
            maxHeight = "1080";
        }

        log.info("[YouTubeDownloadService] Starting YouTube download for URL: '{}' (Max Resolution: {}p, ExecPath: '{}', FFmpegPath: '{}')",
                youtubeUrl, maxHeight, ytDlpPath, ffmpegPath);

        Path tempFile = null;
        try {
            // Temp file for downloading
            tempFile = Files.createTempFile("yt_trailer_", ".mp4");
            Path targetPath = tempFile.toAbsolutePath();

            // If Temp File already exists, maybe failed download and delete it
            Files.deleteIfExists(tempFile);

            // Build command
            String formatSpec = String.format("bv*[height<=%s]+ba/b[height<=%s]", maxHeight, maxHeight);

            List<String> command = new ArrayList<>();
            command.add(ytDlpPath);
            command.add("-f");
            command.add(formatSpec);
            command.add("--merge-output-format");
            command.add("mp4");
            command.add("--force-overwrites");
            command.add("--no-playlist");

            // Prevent network-level 403 blocks and clear cached tokens
            command.add("--force-ipv4");
            command.add("--no-cache-dir");

            // ffmpeg executable path
            command.add("--ffmpeg-location");
            command.add(ffmpegPath);

            // Tell yt-dlp to use Node.js -> solve YouTube JS decipher challenges
            command.add("--js-runtimes");
            command.add("node");

            // use embedded player clients and force missing_pot formats
            command.add("--extractor-args");
            command.add("youtube:player_client=tv_embedded,web_embedded,mweb;formats=missing_pot");

            command.add("-o");
            command.add(targetPath.toString());
            command.add(youtubeUrl);

            // create process and execute download command
            ProcessBuilder processBuilder = new ProcessBuilder(command);
            processBuilder.redirectErrorStream(true);

            Map<String, String> env = processBuilder.environment();
            String currentPath = env.getOrDefault("PATH", "");
            env.put("PATH", "/usr/local/bin:/usr/bin:/bin:" + currentPath);

            Process process = processBuilder.start();

            StringBuilder outputLog = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    outputLog.append(line).append("\n");
                }
            }

            int exitCode = process.waitFor();

            log.info("[YouTubeDownloadService] yt-dlp execution output:\n{}", outputLog);

            // Download successful?
            if (exitCode != 0) {
                log.error("[YouTubeDownloadService] yt-dlp execution failed with exit code {}.", exitCode);
                Files.deleteIfExists(targetPath);
                return null;
            }

            // Download File exists?
            File downloadedFile = targetPath.toFile();
            if (!downloadedFile.exists() || downloadedFile.length() == 0) {
                log.error("[YouTubeDownloadService] Downloaded video file does not exist or is empty.");
                Files.deleteIfExists(targetPath);
                return null;
            }

            log.info("[YouTubeDownloadService] YouTube download finished successfully ({} MB). Saving to MediaService...",
                    downloadedFile.length() / (1024 * 1024));

            // Save File to MediaService from tmp file
            Media media = mediaService.saveFromFile(downloadedFile, category);

            // Delete tmp file
            Files.deleteIfExists(targetPath);
            // Return created Media
            return media;

        } catch (Exception e) {
            log.error("[YouTubeDownloadService] Failed to download YouTube video for URL '{}': {}", youtubeUrl, e.getMessage(), e);
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (Exception ignored) {}
            }
            return null;
        }
    }
}