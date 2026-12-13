package org.fream.user.profilemedia;

import org.fream.mediamanagement.FileUpload;
import org.fream.user.User;

import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Public operations of {@link ProfileMediaService} for controllers, services and plugins
 */
public interface ProfileMediaServiceInterface {

    /**
     * Stored profile medium as the client needs it
     * @param id: String media id
     * @param mimeType: String content type
     */
    record ProfileMedia(String id, String mimeType) {}
    /**
     * Largest profile medium of this user, role limit profile.media_mb
     * @param userId: UUID of the user
     * @return long MB, -1 for no limit
     */
    long maxSizeMb(java.util.UUID userId);

    /**
     * Stores a profile medium in a slot, replaces the old one
     * @param userId: UUID of the user
     * @param slot: ProfileMediaSlot picture, frame or background
     * @param file: FileUpload checked by its content
     * @return ProfileMedia stored
     */
    ProfileMedia upload(UUID userId, ProfileMediaSlot slot, FileUpload file) throws IOException;

    /**
     * Removes the medium of a slot
     * @param userId: UUID of the user
     * @param slot: ProfileMediaSlot to clear
     */
    void remove(UUID userId, ProfileMediaSlot slot);

    /**
     * Medium of a slot
     * @param user: User to read
     * @param slot: ProfileMediaSlot to read
     * @return Optional medium, empty if none
     */
    Optional<ProfileMedia> describe(User user, ProfileMediaSlot slot);

    /**
     * Frame and backgrounds of a user for the client
     * @param user: User to read
     * @return Map slot name to medium
     */
    Map<String, Object> describeDecorations(User user);
}
