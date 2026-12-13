package org.fream.social.friend;

import org.fream.events.CoreEvents;
import org.fream.events.FreamEvents;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Service for managing FriendRelation Entities
 */
@Service
@Slf4j
public class FriendRelationService implements FriendRelationServiceInterface {

    private final FreamEvents events;

    private final FriendRelationRepository friendRelationRepository;

    public FriendRelationService(FriendRelationRepository friendRelationRepository,
                                 FreamEvents events) {
        this.events = events;
        this.friendRelationRepository = friendRelationRepository;
    }

    /**
     * Get all FriendRelations where the given user is in the relation
     * @param userUUID UUID of the user
     * @return List of FriendRelations
     */
    @Override
    public List<FriendRelation> findAllWithUserInRelation(UUID userUUID) {
        return List.copyOf(friendRelationRepository.findAllWithUser(userUUID));
    }

    /**
     * Find specific FriendRelation by User1 and User2
     * @param user1UUID 1st User
     * @param user2UUID 2nd User
     * @return Optional FriendRelation
     */
    @Override
    public Optional<FriendRelation> findRelationOfUser1AndUser2(UUID user1UUID, UUID user2UUID) {
        // Commutative
        return friendRelationRepository.findBetween(user1UUID, user2UUID).stream().findFirst().map(FriendRelation.class::cast);
    }

    /**
     * Saves a relation, announces new friendships
     * @param friendRelation: FriendRelation
     */
    @Override
    public void save(FriendRelation friendRelation) {
        FriendRelationEntity entity = entity(friendRelation);
        boolean created = entity.getId() == null;
        friendRelationRepository.save(entity);
        if (created) {
            events.publish(new CoreEvents.FriendshipCreated(entity.getUser1UUID(), entity.getUser2UUID()));
        }
    }

    /**
     * Deletes a relation, announces it
     * @param relation: FriendRelation
     */
    @Override
    public void delete(FriendRelation relation) {
        FriendRelationEntity entity = entity(relation);
        friendRelationRepository.delete(entity);
        events.publish(new CoreEvents.FriendshipRemoved(entity.getUser1UUID(), entity.getUser2UUID()));
    }

    /**
     * Helper Method: Entity of a relation loaded here
     * @param relation: FriendRelation
     * @return FriendRelationEntity
     * @throws IllegalArgumentException not loaded by this service
     */
    private static FriendRelationEntity entity(FriendRelation relation) {
        if (relation instanceof FriendRelationEntity entity) {
            return entity;
        }
        throw new IllegalArgumentException("Friend relation " + relation.getId() + " was not loaded by the FriendRelationService");
    }
}
