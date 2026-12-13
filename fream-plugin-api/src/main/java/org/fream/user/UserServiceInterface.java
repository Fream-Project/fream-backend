package org.fream.user;

import org.fream.mediamanagement.FileUpload;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Interface for UserService
 * Defines methods for managing User entities
 */
public interface UserServiceInterface {

    /**
     * Find all users in the system
     * @return List of all users
     */
    List<? extends User> findAll();

    /**
     * Find a user by their username
     * @param username: Username of the user to find
     * @return Optional containing the user if found, empty -> if not found
     */
    Optional<? extends User> findByUsername(String username);

    /**
     * Find a user by their UUID
     * @param id: UUID of the user to find
     * @return Optional containing the user if found, empty -> if not found
     */
    Optional<? extends User> findById(UUID id);

    /**
     * Users whose name contains the term, case ignored
     * @param term: String part of the name
     * @return List of user ids
     */
    List<UUID> searchIdsByUsername(String term);

    /**
     * Check if a user exists by their username
     * @param username: Username of the user to check
     * @return true if the user exists, false otherwise
     */
    boolean existsByUsername(String username);

    /**
     * Check if a user exists by their UUID
     * @param id: UUID of the user to check
     * @return true if the user exists, false otherwise
     */
    boolean existsById(UUID id);

    /**
     * Update the profile picture of a user
     * @param userId: UUID of the user whose profile picture is to be updated
     * @param profilePictureId: UUID of the new profile picture to set for the user
     */
    void updateProfilePicture(UUID userId, String profilePictureId);

    /**
     * Save a user entity to the database
     * @param user User to be saved
     */
    void save(User user);

    /**
     * Delete a user from the system
     * @param user User to be deleted
     */
    void deleteUser(User user);

    /**
     * Update the profile picture file of a user
     * @param currentUserUUID: UUID of the current user whose profile picture is to be updated
     * @param file: FileUpload with the new profile picture to upload
     * @return String representing the ID of the uploaded profile picture at the media backend
     * @throws IOException if an error occurs during file upload
     */
    String updateProfilePictureFile(UUID currentUserUUID, FileUpload file) throws IOException;

    /**
     * Remove the profile picture of a user
     * @param currentUserUUID: UUID of the current user whose profile picture is to be removed
     */
    void removeProfilePicture(UUID currentUserUUID);
}