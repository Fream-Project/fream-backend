package org.fream.social.comment;

import java.util.UUID;

/**
 * Abstract class for Commentable Objects like Users or Games
 */
public abstract class CommentableObject {

    public abstract UUID getId();

    /**
     * Type of the object
     * @return String unique identifier, e.g. GAME or USER
     */
    public abstract String getCommentableType();
}