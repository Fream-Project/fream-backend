package org.fream.user.profilemedia;

import org.fream.mediamanagement.MediaCategory;
import org.fream.user.User;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Customisable media of a profile, where it is stored on the user, its category and accepted formats
 */
public enum ProfileMediaSlot {
    PICTURE("picture", MediaCategory.PROFILE_PICTURE, Formats.IMAGES,
            User::getProfilePictureId, User::setProfilePictureId),
    FRAME("frame", MediaCategory.PROFILE_FRAME, Formats.IMAGES,
            User::getProfileFrameId, User::setProfileFrameId),
    BACKGROUND("background", MediaCategory.PROFILE_BACKGROUND, Formats.BACKGROUNDS,
            User::getProfileBackgroundId, User::setProfileBackgroundId),
    CARD_BACKGROUND("card-background", MediaCategory.PROFILE_CARD_BACKGROUND, Formats.BACKGROUNDS,
            User::getCardBackgroundId, User::setCardBackgroundId);

    /**
     * Accepted formats per slot kind
     */
    private static final class Formats {
        /**
         * Profile picture and frame, PNG also animated, GIF, JPG
         */
        static final Set<ProfileMediaFormat> IMAGES =
                EnumSet.of(ProfileMediaFormat.PNG, ProfileMediaFormat.GIF, ProfileMediaFormat.JPEG);
        /**
         * Backgrounds, PNG also animated, JPG, WEBM, MP4
         */
        static final Set<ProfileMediaFormat> BACKGROUNDS =
                EnumSet.of(ProfileMediaFormat.PNG, ProfileMediaFormat.JPEG, ProfileMediaFormat.WEBM, ProfileMediaFormat.MP4);
    }

    private final String pathName;
    private final MediaCategory category;
    private final Set<ProfileMediaFormat> formats;
    private final Function<User, String> getter;
    private final BiConsumer<User, String> setter;

    ProfileMediaSlot(String pathName, MediaCategory category, Set<ProfileMediaFormat> formats,
                     Function<User, String> getter, BiConsumer<User, String> setter) {
        this.pathName = pathName;
        this.category = category;
        this.formats = formats;
        this.getter = getter;
        this.setter = setter;
    }

    /**
     * Name in the URL /api/user/profile-media/{slot}
     * @return String path name
     */
    public String pathName() {
        return pathName;
    }

    /**
     * Media category of the slot
     * @return MediaCategory
     */
    public MediaCategory category() {
        return category;
    }

    /**
     * Accepted formats
     * @return Set of formats
     */
    public Set<ProfileMediaFormat> formats() {
        return formats;
    }

    /**
     * Current media id of the slot
     * @param user: User to read
     * @return String media id, null if none
     */
    public String currentId(User user) {
        return getter.apply(user);
    }

    /**
     * Sets the media id of the slot
     * @param user: User to change
     * @param mediaId: String media id, null to clear
     */
    public void assign(User user, String mediaId) {
        setter.accept(user, mediaId);
    }

    /**
     * Slot by URL name, case ignored
     * @param name: String path name
     * @return Optional slot
     */
    public static Optional<ProfileMediaSlot> fromPathName(String name) {
        return Arrays.stream(values()).filter(s -> s.pathName.equalsIgnoreCase(name)).findFirst();
    }
}
