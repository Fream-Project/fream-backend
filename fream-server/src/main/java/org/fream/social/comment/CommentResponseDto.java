package org.fream.social.comment;

import org.fream.social.messaging.MessageInterface;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * DTO for Comment Response
 * @param commentUUID UUID of the Comment
 * @param writerUUID UUID of the User who wrote the Comment
 * @param deleteAble Boolean, if the User who requests is allowed to delete the Comment
 * @param message Message of the Comment
 * @param createdAt Creation Date of the Comment
 * @param mimeType MimeType of the Comment, if it is a Media Comment
 */
public record CommentResponseDto(
        UUID commentUUID,
        UUID writerUUID,
        Boolean deleteAble,
        MessageInterface message,
        LocalDateTime createdAt,
        String mimeType
) {}