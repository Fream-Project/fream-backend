package org.fream.social.friend;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Public operations of {@link FriendRelationService} for controllers, services and plugins
 */
public interface FriendRelationServiceInterface {

    /**
     * Get all FriendRelations where the given user is in the relation
     * @param userUUID UUID of the user
     * @return List of FriendRelations
     */
    List<FriendRelation> findAllWithUserInRelation(UUID userUUID);

    /**
     * Find specific FriendRelation by User1 and User2
     * @param user1UUID 1st User
     * @param user2UUID 2nd User
     * @return Optional FriendRelation
     */
    Optional<FriendRelation> findRelationOfUser1AndUser2(UUID user1UUID, UUID user2UUID);

    /**
     * Saves a relation
     * @param friendRelation: FriendRelation to save
     */
    void save(FriendRelation friendRelation);

    /**
     * Deletes a relation
     * @param relation: FriendRelation to delete
     */
    void delete(FriendRelation relation);
}
