package org.fream.social.comment;

import org.fream.social.messaging.MessageInterface;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Comment as the rest of the backend sees it, stored as CommentEntity
 */
public interface Comment {

    UUID getId();

    void setId(UUID id);

    UUID getWritersUUID();

    void setWritersUUID(UUID writersUUID);

    String getCommentedType();

    void setCommentedType(String commentedType);

    UUID getCommentedObjectUUID();

    void setCommentedObjectUUID(UUID commentedObjectUUID);

    MessageInterface getMessage();

    void setMessage(MessageInterface message);

    LocalDateTime getCreatedAt();

    void setCreatedAt(LocalDateTime createdAt);
}
