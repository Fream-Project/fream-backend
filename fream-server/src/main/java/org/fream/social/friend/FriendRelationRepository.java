package org.fream.social.friend;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

/**
 * Repository for the FriendRelationEntity Entities
 */
public interface FriendRelationRepository extends JpaRepository<FriendRelationEntity, UUID> {

    /**
     * All friendships of a user, either side
     */
    @Query("SELECT f FROM FriendRelationEntity f WHERE f.user1UUID = :user OR f.user2UUID = :user")
    List<FriendRelationEntity> findAllWithUser(@Param("user") UUID user);

    /**
     * Friendship between two users, either direction
     * @param a: UUID user
     * @param b: UUID other user
     * @return List of relations
     */
    @Query("SELECT f FROM FriendRelationEntity f WHERE (f.user1UUID = :a AND f.user2UUID = :b) "
            + "OR (f.user1UUID = :b AND f.user2UUID = :a)")
    List<FriendRelationEntity> findBetween(@Param("a") UUID a, @Param("b") UUID b);
}