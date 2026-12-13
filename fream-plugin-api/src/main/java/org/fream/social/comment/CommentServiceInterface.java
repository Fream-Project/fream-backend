package org.fream.social.comment;

import org.fream.mediamanagement.FileUpload;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Interface for Comment Service
 */
public interface CommentServiceInterface {

    /**
     * Find all Comments
     * @return List of Comments
     */
    List<Comment> findAll();

    /**
     * Find all Comments for a specific Commented Object
     * @param uuid: UUID of the Commented Object
     * @return List of Comments
     */
    List<Comment> findAllByCommentedObjectUUID(UUID uuid);

    /**
     * Find all Comments for a specific Commented Object
     * @param commentedType: String of the Commented Object
     * @return List of Comments
     */
    List<Comment> findAllByCommentedType(String commentedType);

    /**
     * Find Commented Object by UUID
     * @param uuid: UUID of the Commented Object
     * @return Optional Commented Object
     */
    Optional<CommentableObject> findCommentableObjectById(UUID uuid);

    /**
     * Create a Text Comment
     * @param writerUuid: UUID UUID of the Commenter
     * @param commentedType: String Type of the Commented Object like USER or GAME
     * @param targetObjectUuid: UUID UUID of the Commented Object
     * @param text: String Text of the Comment
     * @return Created Comment
     */
    Comment createTextComment(UUID writerUuid, String commentedType, UUID targetObjectUuid, String text);

    /**
     * Create a Media Comment
     * @param writerUuid: UUID UUID of the Commenter
     * @param commentedType: String Type of the Commented Object like USER or GAME
     * @param targetObjectUuid: UUID UUID of the Commented Object
     * @param text: String Text of the Comment
     * @param file: FileUpload File to be uploaded
     * @return Created Comment
     */
    Comment createMediaComment(UUID writerUuid, String commentedType, UUID targetObjectUuid, String text, FileUpload file);

    /**
     * Save Comment
     * @param comment: Comment Comment to be saved
     * @return Saved Comment
     */
    Comment save(Comment comment);

    /**
     * Find Comment by ID
     * @param id: UUID UUID of the Comment
     * @return Optional Comment
     */
    Optional<Comment> findById(UUID id);

    /**
     * Deletes comment and cleans up attached media files
     * @param comment: Comment to delete
     */
    void delete(Comment comment);

    /**
     * Find all Comments by Writer UUID
     * @param writersUUID: UUID UUID of the Writer
     * @return List of Comments
     */
    List<Comment> findAllByWritersUUID(UUID writersUUID);

    /**
     * Number of comments a user wrote, without loading them
     * @param writersUUID: UUID of the writer
     * @return long count
     */
    long countByWritersUUID(UUID writersUUID);
}