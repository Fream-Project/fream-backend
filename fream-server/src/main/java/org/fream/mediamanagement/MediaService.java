package org.fream.mediamanagement;

import org.fream.events.CoreEvents;
import org.fream.events.FreamEvents;
import org.fream.settings.Setting;
import org.fream.settings.SettingsServiceInterface;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Implementation of the Media Service Interface
 */
@Service
@Slf4j
public class MediaService implements MediaServiceInterface {

    private final FreamEvents events;

    private final MediaRepository mediaRepository;
    private final SettingsServiceInterface settingsService;

    /**
     * Where a new media file goes
     * @param mediaId: UUID of the new media
     * @param storedFilename: String file name on disk
     * @param destinationFile: Path absolute target
     * @param relativePath: String path below the media root
     */
    public record PreparedStorageTarget(
            UUID mediaId,
            String storedFilename,
            Path destinationFile,
            String relativePath
    ) { }

    public MediaService(MediaRepository mediaRepository, SettingsServiceInterface settingsService,
                        FreamEvents events) {
        this.events = events;
        this.mediaRepository = mediaRepository;
        this.settingsService = settingsService;
    }

    /**
     * Helper-Method: Get the root location for media storage at the Server
     * @return Path Object of the root location
     */
    private Path getRootLocation() {
        Optional<Setting> settingOpt = settingsService.findByKey("fream_data_root_path");
        String rootPath = settingOpt.map(Setting::getValue).orElse("/opt/fream/data");

        Path mediaRootPath = Paths.get(rootPath, "media").toAbsolutePath().normalize();

        try {
            Files.createDirectories(mediaRootPath);
        } catch (IOException e) {
            log.error("Could not initialize storage root location: {}", mediaRootPath, e);
        }
        return mediaRootPath;
    }

    /**
     * Media by id
     * @param id: UUID of the media
     * @return Optional media
     */
    @Override
    public Optional<MediaEntity> findById(UUID id) {
        return mediaRepository.findById(id);
    }

    /**
     * Media by ids
     * @param ids: List of ids
     * @return List of media
     */
    @Override
    public List<MediaEntity> findAllByIds(List<UUID> ids) {
        return mediaRepository.findAllById(ids);
    }

    /**
     * Media of a category
     * @param category: MediaCategory
     * @return List of media
     */
    @Override
    public List<MediaEntity> findByCategory(MediaCategory category) {
        return mediaRepository.findByCategory(category);
    }

    /**
     * Absolute file of a media
     * @param media: Media
     * @return Path below the media root
     */
    @Override
    public Path getPhysicalPath(Media media) {
        // Calculate absolute path
        return getRootLocation().resolve(media.getFilePath()).normalize().toAbsolutePath();
    }

    /**
     * Stores an upload without owner
     * @param file: FileUpload
     * @param category: MediaCategory
     * @return MediaEntity stored
     */
    @Override
    @Transactional
    public MediaEntity uploadMedia(FileUpload file, MediaCategory category) throws IOException {
        return uploadMedia(file, category, null);
    }

    /**
     * Stores an upload, announces MediaStored
     * @param file: FileUpload
     * @param category: MediaCategory
     * @param ownerId: UUID owner, null for none
     * @return MediaEntity stored
     */
    @Override
    @Transactional
    public MediaEntity uploadMedia(FileUpload file, MediaCategory category, UUID ownerId) throws IOException {

        // Check if file is empty
        if (file.isEmpty()) {
            throw new IllegalArgumentException("Cannot store empty file.");
        }
        checkPluginLimit(category, file.size());

        // Original Filename, uploads without a name, e.g. from plugins, get a neutral one
        String sentName = file.originalFilename();
        String originalFilename = sentName == null || sentName.isBlank() ? "upload" : StringUtils.cleanPath(sentName);
        // Prepare Storage
        PreparedStorageTarget target = prepareStorageTarget(originalFilename, category);

        // Copy file to target location
        try (InputStream inputStream = file.openStream()) {
            Files.copy(inputStream, target.destinationFile(), StandardCopyOption.REPLACE_EXISTING);
        }

        // Determine Media Type
        MediaType mediaType = determineMediaType(file.contentType());

        // Create Media Entity Object
        MediaEntity mediaEntity = new MediaEntity(
                originalFilename,
                target.storedFilename(),
                file.contentType(),
                file.size(),
                mediaType,
                category,
                target.relativePath(),
                ownerId
        );
        // Set ID to the generated UUID of the storage-target
        mediaEntity.setId(target.mediaId());

        // Return saved Media Entity
        MediaEntity saved = mediaRepository.save(mediaEntity);
        events.publish(new CoreEvents.MediaStored(saved.getId(), saved.getCategory(), saved.getOwnerId()));
        return saved;
    }

    /**
     * Downloads a URL without owner
     * @param fileUrl: String http or https URL
     * @param category: MediaCategory
     * @return MediaEntity stored
     */
    @Override
    @Transactional
    public MediaEntity downloadAndSaveFromUrl(String fileUrl, MediaCategory category) throws IOException {
        return downloadAndSaveFromUrl(fileUrl, category, null);
    }

    /**
     * Downloads a URL into the media storage
     * @param fileUrl: String http or https URL
     * @param category: MediaCategory
     * @param ownerId: UUID owner, null for none
     * @return MediaEntity stored
     */
    @Override
    @Transactional
    public MediaEntity downloadAndSaveFromUrl(String fileUrl, MediaCategory category, UUID ownerId) throws IOException {
        // Check if URL is present and valid
        if (!StringUtils.hasText(fileUrl)) {
            throw new IllegalArgumentException("URL must not be empty.");
        }

        // Create URL Object
        URI uri = URI.create(fileUrl);
        URL url = uri.toURL();

        // Create HttpURLConnection Object and set properties
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(15000);
        connection.setRequestProperty("User-Agent", "Mozilla/5.0");

        // Check if the response code is in the 200 range
        int responseCode = connection.getResponseCode();
        if (responseCode < 200 || responseCode >= 300) {
            throw new IOException("Failed to download file from URL. HTTP response code: " + responseCode);
        }

        // Get Content Type
        String contentType = connection.getContentType();

        String path = uri.getPath();
        String originalFilename = (path != null && path.contains("/"))
                ? path.substring(path.lastIndexOf('/') + 1)
                : "downloaded_file";

        // If String isn't valid, use default filename
        if (!StringUtils.hasText(originalFilename)) {
            originalFilename = "downloaded_file";
        }

        // Clean Filename and prepare Storage
        originalFilename = StringUtils.cleanPath(originalFilename);
        PreparedStorageTarget target = prepareStorageTarget(originalFilename, category);

        // Stream File from Connection and save to target location
        try (InputStream inputStream = connection.getInputStream()) {
            Files.copy(inputStream, target.destinationFile(), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            connection.disconnect();
        }

        // Determine Size and Media Type
        long sizeBytes = Files.size(target.destinationFile());
        try {
            checkPluginLimit(category, sizeBytes);
        } catch (IllegalArgumentException e) {
            Files.deleteIfExists(target.destinationFile());
            throw e;
        }
        MediaType mediaType = determineMediaType(contentType);

        // Create Media Entity Object
        MediaEntity mediaEntity = new MediaEntity(
                originalFilename,
                target.storedFilename(),
                contentType,
                sizeBytes,
                mediaType,
                category,
                target.relativePath(),
                ownerId
        );
        // Set ID to the generated UUID of the storage-target
        mediaEntity.setId(target.mediaId());

        // Return saved Media Entity
        MediaEntity saved = mediaRepository.save(mediaEntity);
        events.publish(new CoreEvents.MediaStored(saved.getId(), saved.getCategory(), saved.getOwnerId()));
        return saved;
    }

    /**
     * Copies a local file without owner
     * @param file: File to copy
     * @param category: MediaCategory
     * @return MediaEntity stored
     */
    @Override
    @Transactional
    public MediaEntity saveFromFile(File file, MediaCategory category) throws IOException {
        return saveFromFile(file, category, null);
    }

    /**
     * Copies a local file into the media storage
     * @param file: File to copy
     * @param category: MediaCategory
     * @param ownerId: UUID owner, null for none
     * @return MediaEntity stored
     */
    @Override
    @Transactional
    public MediaEntity saveFromFile(File file, MediaCategory category, UUID ownerId) throws IOException {
        // Check if file is null, non-existent or empty
        if (file == null || !file.exists() || file.length() == 0) {
            throw new IllegalArgumentException("Cannot store null, non-existent or empty file.");
        }
        checkPluginLimit(category, file.length());

        // Clean Filename and prepare Storage
        String originalFilename = StringUtils.cleanPath(file.getName());
        PreparedStorageTarget target = prepareStorageTarget(originalFilename, category);

        // Copy file to target location
        Files.copy(file.toPath(), target.destinationFile(), StandardCopyOption.REPLACE_EXISTING);

        // Determine Media Type
        String contentType = Files.probeContentType(file.toPath());
        if (!StringUtils.hasText(contentType)) {
            contentType = (category == MediaCategory.GAME_TRAILER) ? "video/mp4" : "image/jpeg";
        }

        // Determine Size and Media Type
        long sizeBytes = Files.size(target.destinationFile());
        MediaType mediaType = determineMediaType(contentType);

        // Create Media Entity Object
        MediaEntity mediaEntity = new MediaEntity(
                originalFilename,
                target.storedFilename(),
                contentType,
                sizeBytes,
                mediaType,
                category,
                target.relativePath(),
                ownerId
        );
        // Set ID to the generated UUID of the storage-target
        mediaEntity.setId(target.mediaId());

        // Return saved Media Entity
        MediaEntity saved = mediaRepository.save(mediaEntity);
        events.publish(new CoreEvents.MediaStored(saved.getId(), saved.getCategory(), saved.getOwnerId()));
        return saved;
    }

    /**
     * Deletes a media with its file, announces MediaDeleted
     * @param mediaId: UUID of the media
     */
    @Override
    @Transactional
    public void deleteMedia(UUID mediaId) {
        // get Media object
        Optional<MediaEntity> mediaOpt = mediaRepository.findById(mediaId);
        if (mediaOpt.isPresent()) {
            // media found
            MediaEntity media = mediaOpt.get();
            Path fileOnDisk = getPhysicalPath(media);

            try {
                // Delete physical file from disk
                Files.deleteIfExists(fileOnDisk);
            } catch (IOException e) {
                log.warn("Could not delete physical file from disk: {}", fileOnDisk, e);
            }

            // Delete media object from database
            mediaRepository.delete(media);
            events.publish(new CoreEvents.MediaDeleted(media.getId(), media.getCategory()));
        }
    }

    /**
     * Helper-Method: Prepare Storage Target for Media
     * @param originalFilename Original Filename of the Media
     * @param category Category of the Media
     * @return Prepared Storage Target
     * @throws IOException if something went wrong
     */
    /**
     * Setting: the largest medium a plugin may store, MB, plugins cannot go above it, the admin can raise it
     */
    public static final String PLUGIN_MEDIA_MAX_MB = "plugin_media_max_mb";

    /**
     * Media of plugin categories must stay within the admin's limit
     */
    private void checkPluginLimit(MediaCategory category, long sizeBytes) {
        if (category == null) {
            throw new IllegalArgumentException("Media category is missing");
        }
        if (category.pluginId().isEmpty()) {
            return;
        }
        long maxMb = Math.max(0, settingsService.getIntSetting(PLUGIN_MEDIA_MAX_MB, 50));
        if (sizeBytes > maxMb * 1024 * 1024) {
            throw new IllegalArgumentException("Plugin media larger than " + maxMb + " MB (setting " + PLUGIN_MEDIA_MAX_MB + ")");
        }
    }

    /**
     * Helper Method: New id, safe file name and folder of a media
     * @param originalFilename: String name as sent
     * @param category: MediaCategory
     * @return PreparedStorageTarget
     * @throws IOException folder not creatable
     */
    private PreparedStorageTarget prepareStorageTarget(String originalFilename, MediaCategory category) throws IOException {

        // Path Traversal Check
        if (originalFilename.contains("..")) {
            throw new SecurityException("Path traversal attack detected in filename: " + originalFilename);
        }

        // extension only from the own file name and only letters and digits, a.b/c must not put a folder into the path
        String baseName = originalFilename.substring(Math.max(originalFilename.lastIndexOf('/'), originalFilename.lastIndexOf('\\')) + 1);
        String extension = "";
        int extIndex = baseName.lastIndexOf('.');
        if (extIndex > 0 && baseName.substring(extIndex + 1).matches("[A-Za-z0-9]{1,16}")) {
            extension = baseName.substring(extIndex).toLowerCase(java.util.Locale.ROOT);
        }

        // Generate Unique Filename
        UUID mediaId = UUID.randomUUID();
        String storedFilename = mediaId + extension;

        // category storage path
        Path categoryPath = getRootLocation().resolve(category.name().toLowerCase());
        Files.createDirectories(categoryPath);

        // absolute Path to the File
        Path destinationFile = categoryPath.resolve(storedFilename).normalize().toAbsolutePath();
        if (!destinationFile.startsWith(categoryPath.normalize().toAbsolutePath())) {
            throw new SecurityException("Stored file would leave the media folder: " + storedFilename);
        }
        // relative Path of the File in relation to the root path
        String relativePath = category.name().toLowerCase() + "/" + storedFilename;

        return new PreparedStorageTarget(mediaId, storedFilename, destinationFile, relativePath);
    }

    /**
     * Media type of a content type
     * @param contentType: String content type
     * @return MediaType, BINARY when unknown
     */
    @Override
    public MediaType determineMediaType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return MediaType.BINARY;
        }

        String lowerType = contentType.toLowerCase();

        // Search type
        if (lowerType.startsWith("image/")) {
            return MediaType.IMAGE;
        } else if (lowerType.startsWith("video/")) {
            return MediaType.VIDEO;
        } else if (lowerType.startsWith("audio/")) {
            return MediaType.AUDIO;
        } else if (lowerType.startsWith("text/") || lowerType.contains("json") || lowerType.contains("xml")) {
            return MediaType.TEXT;
        } else if (lowerType.contains("octet-stream") || lowerType.contains("zip") || lowerType.contains("tar")) {
            return MediaType.BINARY;
        }

        return MediaType.OTHER;
    }
}