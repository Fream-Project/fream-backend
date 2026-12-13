package org.fream.social.friend;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * FriendRelation as the rest of the backend sees it, stored as FriendRelationEntity
 */
public interface FriendRelation {

    UUID getId();

    UUID getUser1UUID();

    void setUser1UUID(UUID user1UUID);

    UUID getUser2UUID();

    void setUser2UUID(UUID user2UUID);

    LocalDateTime getSince();

    /**
     * Other user of the relation
     * @param uuid: UUID of one user
     * @return UUID of the other one
     */
    UUID getOtherUUID(UUID uuid);
}
