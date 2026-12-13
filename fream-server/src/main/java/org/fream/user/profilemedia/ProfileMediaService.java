package org.fream.user.profilemedia;

import org.fream.mediamanagement.FileUpload;
import org.fream.mediamanagement.Media;
import org.fream.mediamanagement.MediaServiceInterface;
import org.fream.user.UserEntity;
import org.fream.user.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Upload / removal of a user's profile media, picture, frame, profile background, card background
 * Files are checked against the admin's attachment size limit and recognised by their content
 */
@Slf4j
@Service
public class ProfileMediaService implements ProfileMediaServiceInterface {

    private final UserRepository userRepository;
    private final MediaServiceInterface mediaService;
    private final org.fream.plugin.PermissionCheck permissions;

    public ProfileMediaService(UserRepository userRepository, MediaServiceInterface mediaService,
                               @org.springframework.context.annotation.Lazy org.fream.plugin.PermissionCheck permissions) {
        this.userRepository = userRepository;
        this.mediaService = mediaService;
        this.permissions = permissions;
    }

    /**
     * Upload limit of a user
     * @param userId: UUID user
     * @return long MB
     */
    @Override
    public long maxSizeMb(UUID userId) {
        return permissions.limit(userId, org.fream.permission.CorePermissions.LIMIT_PROFILE_MEDIA_MB);
    }

    /**
     * Stores file in slot, replacing, and deleting the previous medium
     */
    @Transactional
    @Override
    public ProfileMedia upload(UUID userId, ProfileMediaSlot slot, FileUpload file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new ProfileMediaException("EMPTY_FILE", "The file is empty.");
        }
        long maxMb = maxSizeMb(userId);
        if (maxMb != org.fream.plugin.LimitDefinition.UNLIMITED && file.size() > maxMb * 1024 * 1024) {
            throw new ProfileMediaException("FILE_TOO_LARGE", "The file exceeds the maximum size of " + maxMb + " MB.");
        }
        ProfileMediaFormat format = detect(file)
                .filter(slot.formats()::contains)
                .orElseThrow(() -> new ProfileMediaException("UNSUPPORTED_FORMAT",
                        "Unsupported format for " + slot.pathName() + ". Allowed: " + slot.formats()));

        UserEntity user = userRepository.findById(userId).orElseThrow(() -> new IllegalArgumentException("User not found"));
        Media saved = mediaService.uploadMedia(new DetectedFileUpload(file, format), slot.category(), userId);

        String previous = slot.currentId(user);
        slot.assign(user, saved.getId().toString());
        userRepository.save(user);
        deleteQuietly(previous);

        log.info("User {} uploaded {} ({}, {} bytes)", userId, slot.pathName(), format, file.size());
        return new ProfileMedia(saved.getId().toString(), format.mimeType());
    }

    /**
     * Clears slot and deletes its medium
     */
    @Override
    @Transactional
    public void remove(UUID userId, ProfileMediaSlot slot) {
        UserEntity user = userRepository.findById(userId).orElseThrow(() -> new IllegalArgumentException("User not found"));
        String previous = slot.currentId(user);
        if (previous == null || previous.isBlank()) return;
        slot.assign(user, null);
        userRepository.save(user);
        deleteQuietly(previous);
    }

    /**
     * The medium in slot of a user, if set and still stored
     */
    @Override
    public Optional<ProfileMedia> describe(org.fream.user.User user, ProfileMediaSlot slot) {
        String id = slot.currentId(user);
        if (id == null || id.isBlank()) return Optional.empty();
        try {
            return mediaService.findById(UUID.fromString(id))
                    .map(m -> new ProfileMedia(id, mimeOf(m)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /**
     * Frame / backgrounds of a user for API responses, {id, mimeType} or null per slot
     */
    @Override
    public Map<String, Object> describeDecorations(org.fream.user.User user) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("profileFrame", describe(user, ProfileMediaSlot.FRAME).orElse(null));
        out.put("profileBackground", describe(user, ProfileMediaSlot.BACKGROUND).orElse(null));
        out.put("cardBackground", describe(user, ProfileMediaSlot.CARD_BACKGROUND).orElse(null));
        return out;
    }

    /**
     * Helper Method: Mime type, octet stream if unknown
     * @param media: Media
     * @return String mime type
     */
    private static String mimeOf(Media media) {
        return media.getMimeType() != null ? media.getMimeType() : "application/octet-stream";
    }

    /**
     * Helper Method: Format from the first bytes
     * @param file: FileUpload
     * @return Optional format
     */
    private static Optional<ProfileMediaFormat> detect(FileUpload file) throws IOException {
        try (InputStream in = file.openStream()) {
            return ProfileMediaFormat.detect(in.readNBytes(ProfileMediaFormat.SIGNATURE_BYTES));
        }
    }

    /**
     * Helper Method: Deletes a media, errors logged
     * @param mediaId: String id, blank ignored
     */
    private void deleteQuietly(String mediaId) {
        if (mediaId == null || mediaId.isBlank()) return;
        try {
            mediaService.deleteMedia(UUID.fromString(mediaId));
        } catch (Exception e) {
            log.warn("Could not delete old profile medium {}: {}", mediaId, e.getMessage());
        }
    }
}
