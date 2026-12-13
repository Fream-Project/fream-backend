package org.fream.user;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.UUID;

/**
 * Interface for User entity
 */
public interface User {
    /**
     * Get UUID of User
     * @return UUID of User
     */
    UUID getId();

    /**
     * Get username of User
     * @return username of User
     */
    String getUsername();

    /**
     * Set username of User
     * @param username New username of User
     */
    void setUsername(String username);

    /**
     * Get description of User
     * @return description of User
     */
    String getDescription();

    /**
     * Set description of User
     * @param description New description of User
     */
    void setDescription(String description);

    /**
     * Get encrypted password of User
     * @return encrypted password of User
     */
    String getEncPassword();

    /**
     * Set encrypted password of User
     * @param encPassword New encrypted password of User
     */
    void setEncPassword(String encPassword);

    /**
     * Created by an SSO login, logs in only through its SSO provider, never with a password
     */
    boolean isSsoAccount();

    /**
     * Get incoming friend requests of User
     * @return Set of UUIDs of Users who sent friend requests
     */
    Set<UUID> getIncomingFriendRequest();

    /**
     * Get outgoing friend requests of User
     * @return Set of UUIDs of Users to whom friend requests were sent
     */
    Set<UUID> getOutgoingFriendRequest();

    /**
     * Get last online timestamp of User
     * @return LocalDateTime last online timestamp of User
     */
    LocalDateTime getLastOnline();

    /**
     * Set last online timestamp of User
     * @param lastOnline: LocalDateTime new last online timestamp
     */
    void setLastOnline(LocalDateTime lastOnline);

    /**
     * Get profile picture ID of User
     * @return UUID of the Media entity representing the profile picture of User
     */
    String getProfilePictureId();

    /**
     * Set profile picture ID of User
     * @param profilePictureId New UUID of the Media entity representing the profile picture of User
     */
    void setProfilePictureId(String profilePictureId);

    /**
     * Media id of the frame around the profile picture, null if none
     */
    String getProfileFrameId();

    void setProfileFrameId(String profileFrameId);

    /**
     * Media id of the profile page background, null if none
     */
    String getProfileBackgroundId();

    void setProfileBackgroundId(String profileBackgroundId);

    /**
     * Media id of the hover user card background, null if none
     */
    String getCardBackgroundId();

    void setCardBackgroundId(String cardBackgroundId);
}
