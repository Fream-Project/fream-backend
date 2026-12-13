package org.fream.plugin;

import java.util.UUID;

/**
 * What a user may do by roles and personal adjustments, for checks in code
 */
public interface PermissionCheck {

    /**
     * User has a right
     * @param userId: UUID of the user
     * @param permission: String key of the right
     * @return true if the user has it, false for unknown users
     */
    boolean has(UUID userId, String permission);

    /**
     * Limit of a user
     * @param userId: UUID of the user
     * @param limit: String key of the limit
     * @return long limit, UNLIMITED for no limit
     */
    long limit(UUID userId, String limit);

    /**
     * User may see the game, library and tags allowed
     * @param userId: UUID of the user
     * @param gameId: UUID of the game
     * @return true if visible
     */
    boolean canSeeGame(UUID userId, UUID gameId);
}
