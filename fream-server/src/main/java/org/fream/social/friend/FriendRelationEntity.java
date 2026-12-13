package org.fream.social.friend;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Friend Relation Entity
 * Represents a Friendship between two Users
 */
@Entity
@Table(name = "friend_relation")
@Slf4j
@Getter
public class FriendRelationEntity implements FriendRelation {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Setter
    private UUID user1UUID;

    @Setter
    private UUID user2UUID;

    private LocalDateTime since;

    public FriendRelationEntity() {
        since = LocalDateTime.now();
    }


    /**
     * Other user of the relation
     * @param uuid: UUID one user
     * @return UUID the other user
     */
    public UUID getOtherUUID(UUID uuid) {
        if (user1UUID.equals(uuid)) {
            return user2UUID;
        }
        return user1UUID;
    }
}
