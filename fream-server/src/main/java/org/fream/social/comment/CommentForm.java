package org.fream.social.comment;

import java.util.UUID;

/**
 * Form for Text Comment
 * @param commentableObjectUUID UUID of the Commentable Object
 * @param commentText Text of the Comment
 */
public record CommentForm(UUID commentableObjectUUID, String commentText) {
}
