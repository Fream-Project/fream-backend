package org.fream.social.comment;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/**
 * Repository for the CommentEntity Entities
 */
public interface CommentRepository extends JpaRepository<CommentEntity, UUID> {

    /**
     * Comments on a kind of object
     * @param commentedType: String type
     * @return List of comments
     */
    List<CommentEntity> findAllByCommentedType(String commentedType);

    /**
     * Comments on an object
     * @param commentedObjectUUID: UUID object
     * @return List of comments
     */
    List<CommentEntity> findAllByCommentedObjectUUID(UUID commentedObjectUUID);

    /**
     * Comments of a writer
     * @param writersUUID: UUID user
     * @return List of comments
     */
    List<CommentEntity> findAllByWritersUUID(UUID writersUUID);

    /**
     * Number of comments of a writer
     * @param writersUUID: UUID user
     * @return long count
     */
    long countByWritersUUID(UUID writersUUID);
}