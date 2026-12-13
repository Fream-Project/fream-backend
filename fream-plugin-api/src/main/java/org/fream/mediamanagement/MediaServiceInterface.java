package org.fream.mediamanagement;


import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Interface for Media Service
 */
public interface MediaServiceInterface {

    /**
     * Find Media by ID
     * @param id UUID of the Media
     * @return Optional Media Object, empty -> no Media found
     */
    Optional<? extends Media> findById(UUID id);

    /**
     * Find Media Objects by List of UUIDs
     * @param ids List of UUIDs
     * @return List of Media Objects
     */
    List<? extends Media> findAllByIds(List<UUID> ids);

    /**
     * Find Media Objects by Category
     * @param category MediaCategory
     * @return List of Media Objects
     */
    List<? extends Media> findByCategory(MediaCategory category);

    /**
     * Upload Media to the server without an owner
     * @param file FileUpload Object containing the file
     * @param category Category of the Media
     * @return Created Media Object
     * @throws IOException if something went wrong
     */
    Media uploadMedia(FileUpload file, MediaCategory category) throws IOException;

    /**
     * Upload Media to the server with an owner
     * @param file FileUpload Object containing the file
     * @param category Category of the Media
     * @param ownerId UUID of the owner
     * @return Created Media Object
     * @throws IOException if something went wrong
     */
    Media uploadMedia(FileUpload file, MediaCategory category, UUID ownerId) throws IOException;

    /**
     * Download a file from a URL and save it to the server without an owner
     * @param fileUrl URL of the file to be downloaded
     * @param category Category of the Media
     * @return Created Media Object
     * @throws IOException if something went wrong
     */
    Media downloadAndSaveFromUrl(String fileUrl, MediaCategory category) throws IOException;

    /**
     * Download a file from a URL and save it to the server with an owner
     * @param fileUrl URL of the file to be downloaded
     * @param category Category of the Media
     * @param ownerId UUID of the owner
     * @return Created Media Object
     * @throws IOException if something went wrong
     */
    Media downloadAndSaveFromUrl(String fileUrl, MediaCategory category, UUID ownerId) throws IOException;

    /**
     * Create a Media Object from a File Object without an owner
     * @param file File Object
     * @param category Category of the Media
     * @return Created Media Object
     * @throws IOException if something went wrong
     */
    Media saveFromFile(File file, MediaCategory category) throws IOException;

    /**
     * Create a Media Object from a File Object with an owner
     * @param file File Object
     * @param category Category of the Media
     * @param ownerId UUID of the owner
     * @return Created Media Object
     * @throws IOException if something went wrong
     */
    Media saveFromFile(File file, MediaCategory category, UUID ownerId) throws IOException;

    /**
     * Delete a Media Object
     * @param mediaId UUID of the Media
     */
    void deleteMedia(UUID mediaId);

    /**
     * Get the physical path of a Media Object
     * @param media Media Object
     * @return Path to the file
     */
    Path getPhysicalPath(Media media);

    /**
     * Determine the MediaType Object based on its Content-Type
     * @param contentType Content-Type of the File
     * @return MediaType of the File
     */
    MediaType determineMediaType(String contentType);
}