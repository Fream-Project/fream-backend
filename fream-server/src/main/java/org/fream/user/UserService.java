package org.fream.user;

import org.fream.events.CoreEvents;
import org.fream.events.FreamEvents;
import org.fream.mediamanagement.FileUpload;
import org.fream.mediamanagement.Media;
import org.fream.mediamanagement.MediaCategory;
import org.fream.mediamanagement.MediaServiceInterface;
import org.fream.user.dto.UserAdminForm;
import org.fream.user.dto.UserForm;
import org.fream.user.sso.SsoAccountLinkRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Service class for managing User entities
 * Implements UserServiceInterface
 */
@Slf4j
@Service
public class UserService implements UserServiceInternal {

    private final FreamEvents events;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final MediaServiceInterface mediaService;
    private final SsoAccountLinkRepository ssoAccountLinkRepository;

    private final org.fream.permission.RoleService roleService;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder, MediaServiceInterface mediaService, SsoAccountLinkRepository ssoAccountLinkRepository,
                       FreamEvents events, @org.springframework.context.annotation.Lazy org.fream.permission.RoleService roleService) {
        this.roleService = roleService;
        this.events = events;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.mediaService = mediaService;
        this.ssoAccountLinkRepository = ssoAccountLinkRepository;
    }

    /**
     * Registers a user with a hashed password
     * @param form: UserForm
     */
    @Override
    @Transactional
    public void registerUser(UserForm form) {
        UserEntity user = new UserEntity();
        // Set Username
        user.setUsername(form.username());
        // Encode and Set Password
        user.setEncPassword(passwordEncoder.encode(form.password()));
        roleService.assignDefaultRoles(user);
        // Save User to backend
        userRepository.save(user);
        events.publish(new CoreEvents.UserCreated(user.getId()));
    }

    /**
     * Deletes a user with SSO links, announces UserDeleted
     * @param user: User
     */
    @Override
    @Transactional
    public void deleteUser(User user) {
        UserEntity entity = entity(user);
        // Delete Links to SSO Providers
        ssoAccountLinkRepository.deleteByInternalUserId(entity.getId());
        // Delete User from backend
        userRepository.delete(entity);
        events.publish(new CoreEvents.UserDeleted(entity.getId()));
    }

    /**
     * Saves a user, announces new users
     * @param user: User
     */
    @Override
    @Transactional
    public void save(User user) {
        UserEntity entity = entity(user);
        boolean created = entity.getId() == null;
        // Save User to backend
        userRepository.save(entity);
        if (created) {
            events.publish(new CoreEvents.UserCreated(entity.getId()));
        }
    }

    /**
     * The users of this service are its entities, from findById etc., anything else is a programming error
     */
    private static UserEntity entity(User user) {
        if (user instanceof UserEntity entity) {
            return entity;
        }
        throw new IllegalArgumentException("User " + user.getId() + " was not loaded by the UserService");
    }

    /**
     * Users whose name contains a term
     * @param term: String, wildcards escaped
     * @return List of ids
     */
    @Override
    public List<UUID> searchIdsByUsername(String term) {
        String escaped = term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return userRepository.searchIdsByUsername(escaped);
    }

    /**
     * Creates a user as admin
     * @param form: UserAdminForm
     */
    @Override
    @Transactional
    public void createUser(UserAdminForm form) {
        // Create new UserEntity
        UserEntity user = new UserEntity();

        // Set Username and Password, encoded
        user.setUsername(form.username());
        user.setEncPassword(passwordEncoder.encode(form.password()));
        roleService.assignDefaultRoles(user);

        // Save User
        userRepository.save(user);
        events.publish(new CoreEvents.UserCreated(user.getId()));
    }

    /**
     * Applies admin changes to a user
     * @param user: User
     * @param form: UserAdminForm, empty fields unchanged
     */
    @Override
    @Transactional
    public void editUser(User user, UserAdminForm form) {
        boolean changed = false;
        if (form.username() != null && !form.username().isEmpty() && !form.username().equals(user.getUsername())) {
            // Set new username if it is different from the current one and present in the form
            user.setUsername(form.username());
            changed = true;
        }

        if (form.password() != null && !form.password().isEmpty() &&
                !passwordEncoder.matches(form.password(), user.getEncPassword())) {
            // Set new password if it is different from the current one and present in the form
            user.setEncPassword(passwordEncoder.encode(form.password()));
            changed = true;
        }

        // Save changes if any
        if (changed) {
            userRepository.save(entity(user));
        }
    }

    /**
     * Sets the profile picture by media id
     * @param userId: UUID user
     * @param profilePictureId: String media id
     */
    @Override
    @Transactional
    public void updateProfilePicture(UUID userId, String profilePictureId) {
        // Update the profile picture ID of the user with the given userId
        userRepository.findById(userId).ifPresent(user -> {
            user.setProfilePictureId(profilePictureId);
            userRepository.save(user);
        });
    }

    /**
     * Stores an upload as profile picture, old one deleted
     * @param userUUID: UUID user
     * @param file: FileUpload
     * @return String media id
     * @throws IOException storing failed
     */
    @Transactional
    public String updateProfilePictureFile(UUID userUUID, FileUpload file) throws IOException {
        // Get valid User or throw exception if not found
        UserEntity user = userRepository.findById(userUUID)
                .orElseThrow(() -> new RuntimeException("User not found"));

        // Delete old profile picture media if it exists
        if (user.getProfilePictureId() != null && !user.getProfilePictureId().isBlank()) {
            deleteOldProfilePictureMedia(user.getProfilePictureId());
        }

        // Upload new profile picture
        Media savedMedia = mediaService.uploadMedia(file, MediaCategory.PROFILE_PICTURE, userUUID);

        // Update profile picture ID
        user.setProfilePictureId(savedMedia.getId().toString());
        userRepository.save(user);

        // Return created Media ID
        return savedMedia.getId().toString();
    }

    /**
     * Removes and deletes the profile picture
     * @param userUUID: UUID user
     */
    @Transactional
    public void removeProfilePicture(UUID userUUID) {
        // Get valid User or throw exception if not found
        UserEntity user = userRepository.findById(userUUID)
                .orElseThrow(() -> new RuntimeException("User not found"));

        // Delete old profile picture media if it exists and update UserEntity
        if (user.getProfilePictureId() != null && !user.getProfilePictureId().isBlank()) {
            deleteOldProfilePictureMedia(user.getProfilePictureId());
            user.setProfilePictureId(null);
            userRepository.save(user);
        }
    }

    /**
     * Helper-Method to delete old profile picture media by its ID
     * @param mediaIdStr: String representation of the media ID to delete
     */
    private void deleteOldProfilePictureMedia(String mediaIdStr) {
        try {
            UUID mediaId = UUID.fromString(mediaIdStr);
            mediaService.deleteMedia(mediaId);
        } catch (IllegalArgumentException e) {
            log.warn("Invalid UUID format for media ID: {}", mediaIdStr);
        }
    }

    /**
     * User by name
     * @param username: String
     * @return Optional user
     */
    @Override
    public Optional<UserEntity> findByUsername(String username) {
        return userRepository.findByUsername(username);
    }

    /**
     * All users
     * @return List of users
     */
    @Override
    public List<UserEntity> findAll() {
        return userRepository.findAll();
    }

    /**
     * User by id
     * @param id: UUID
     * @return Optional user
     */
    @Override
    public Optional<UserEntity> findById(UUID id) {
        return userRepository.findById(id);
    }

    /**
     * Name taken
     * @param username: String
     * @return true if taken
     */
    @Override
    public boolean existsByUsername(String username) {
        return userRepository.existsByUsername(username);
    }

    /**
     * User exists
     * @param id: UUID
     * @return true if present
     */
    @Override
    public boolean existsById(UUID id) {
        return userRepository.existsById(id);
    }

    /**
     * Helper-Method for User Creation
     * Generates a Secure Random Password
     * @return Password String
     */
    public static String generateRandomPassword(int size) {
        // All Chars for random Password
        String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789!/%$&().";

        // Create secure random String from chars above
        SecureRandom random = new SecureRandom();
        return random.ints(size, 0, chars.length())
                .mapToObj(i -> String.valueOf(chars.charAt(i)))
                .collect(Collectors.joining());
    }
}