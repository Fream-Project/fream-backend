package org.fream.social.comment;

import org.fream.gamemanagement.database.game.GameRepository;
import org.fream.mediamanagement.FileUpload;
import org.fream.mediamanagement.Media;
import org.fream.mediamanagement.MediaCategory;
import org.fream.mediamanagement.MediaServiceInterface;
import org.fream.social.messaging.MessageInterface;
import org.fream.social.messaging.datamessage.DataMessage;
import org.fream.user.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Implementation of the Comment Service Interface
 * Service for managing Comment Entities
 */
@Service
@Slf4j
public class CommentService implements CommentServiceInterface {

    private final CommentRepository commentRepository;
    private final GameRepository gameRepository;
    private final UserRepository userRepository;
    private final MediaServiceInterface mediaService;

    public CommentService(CommentRepository commentRepository,
                          GameRepository gameRepository,
                          UserRepository userRepository,
                          MediaServiceInterface mediaService) {
        this.commentRepository = commentRepository;
        this.gameRepository = gameRepository;
        this.userRepository = userRepository;
        this.mediaService = mediaService;
    }

    /**
     * All comments
     * @return List of comments
     */
    @Override
    public List<Comment> findAll() {
        return List.copyOf(commentRepository.findAll());
    }

    /**
     * Comments on an object
     * @param uuid: UUID object
     * @return List of comments
     */
    @Override
    public List<Comment> findAllByCommentedObjectUUID(UUID uuid) {
        return List.copyOf(commentRepository.findAllByCommentedObjectUUID(uuid));
    }

    /**
     * Comments on a kind of object
     * @param commentedType: String type
     * @return List of comments
     */
    @Override
    public List<Comment> findAllByCommentedType(String commentedType) {
        return List.copyOf(commentRepository.findAllByCommentedType(commentedType));
    }

    /**
     * Commentable object by id, games for now
     * @param uuid: UUID object
     * @return Optional object
     */
    @Override
    public Optional<CommentableObject> findCommentableObjectById(UUID uuid) {
        return gameRepository.findById(uuid)
                .map(CommentableObject.class::cast)
                .or(() -> userRepository.findById(uuid).map(CommentableObject.class::cast));
    }

    /**
     * Creates a text comment
     * @param writerUuid: UUID writer
     * @param commentedType: String type of the target
     * @param targetObjectUuid: UUID target
     * @param text: String text
     * @return Comment created
     */
    @Override
    @Transactional
    public Comment createTextComment(UUID writerUuid, String commentedType, UUID targetObjectUuid, String text) {
        MessageInterface message = new DataMessage(text, null, null, writerUuid);
        return commentRepository.save(new CommentEntity(writerUuid, commentedType, targetObjectUuid, message));
    }

    /**
     * Creates a comment with uploaded media
     * @param writerUuid: UUID writer
     * @param commentedType: String type of the target
     * @param targetObjectUuid: UUID target
     * @param text: String text
     * @param file: FileUpload media
     * @return Comment created
     */
    @Override
    @Transactional
    public Comment createMediaComment(UUID writerUuid, String commentedType, UUID targetObjectUuid, String text, FileUpload file) {
        try {
            // Upload media
            Media media = mediaService.uploadMedia(file, MediaCategory.COMMENT_ATTACHMENT, writerUuid);
            String mimeType = file.contentType() != null ? file.contentType() : "application/octet-stream";

            // Setup Text
            String cleanText = (text != null && !text.trim().isEmpty()) ? text.trim() : null;
            // Create Data Message Object for Comment
            MessageInterface message = new DataMessage(cleanText, media.getId(), mimeType, writerUuid);
            // Create Comment Object
            // Save Comment and return
            return commentRepository.save(new CommentEntity(writerUuid, commentedType, targetObjectUuid, message));
        } catch (Exception e) {
            log.error("Failed to create media comment for object {}", targetObjectUuid, e);
            throw new RuntimeException("Could not save comment attachment", e);
        }
    }

    /**
     * Saves a comment
     * @param comment: Comment
     * @return Comment saved
     */
    @Override
    public Comment save(Comment comment) {
        return commentRepository.save(entity(comment));
    }

    /**
     * Comment by id
     * @param id: UUID
     * @return Optional comment
     */
    @Override
    public Optional<Comment> findById(UUID id) {
        return commentRepository.findById(id).map(Comment.class::cast);
    }

    /**
     * Deletes a comment and its media
     * @param comment: Comment
     */
    @Override
    @Transactional
    public void delete(Comment comment) {
        CommentEntity entity = entity(comment);
        if (entity.getMessage() instanceof DataMessage dataMessage) {
            // Data Message -> Delete Attachment
            if (dataMessage.getMediaId() != null) {
                try {
                    mediaService.deleteMedia(dataMessage.getMediaId());
                } catch (Exception e) {
                    log.warn("Failed to delete attachment media {} for comment {}: {}",
                            dataMessage.getMediaId(), comment.getId(), e.getMessage());
                }
            }
        }
        // Delete Comment Database Entry
        commentRepository.delete(entity);
    }

    /**
     * Comments of a writer
     * @param writersUUID: UUID user
     * @return List of comments
     */
    @Override
    public List<Comment> findAllByWritersUUID(UUID writersUUID) {
        return List.copyOf(commentRepository.findAllByWritersUUID(writersUUID));
    }

    /**
     * Number of comments of a writer
     * @param writersUUID: UUID user
     * @return long count
     */
    @Override
    public long countByWritersUUID(UUID writersUUID) {
        return commentRepository.countByWritersUUID(writersUUID);
    }

    /**
     * Helper Method: Entity of a comment loaded here
     * @param comment: Comment
     * @return CommentEntity
     * @throws IllegalArgumentException not loaded by this service
     */
    private static CommentEntity entity(Comment comment) {
        if (comment instanceof CommentEntity entity) {
            return entity;
        }
        throw new IllegalArgumentException("Comment " + comment.getId() + " was not loaded by the CommentService");
    }
}
