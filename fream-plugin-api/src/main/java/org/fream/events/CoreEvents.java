package org.fream.events;

import org.fream.mediamanagement.MediaCategory;

import java.util.UUID;

/**
 * Events of the core
 */
public final class CoreEvents {

    private CoreEvents() {
    }

    /**
     * User account created by registration, admin, single sign on or first admin
     */
    public record UserCreated(UUID userId) implements FreamEvent {
    }

    /**
     * User account deleted, plugins delete what they keep about the user
     */
    public record UserDeleted(UUID userId) implements FreamEvent {
    }

    /**
     * User came online
     */
    public record UserOnline(UUID userId) implements FreamEvent {
    }

    /**
     * User went offline
     */
    public record UserOffline(UUID userId) implements FreamEvent {
    }

    /**
     * Two users became friends
     */
    public record FriendshipCreated(UUID userId, UUID friendId) implements FreamEvent {
    }

    /**
     * Friendship removed
     */
    public record FriendshipRemoved(UUID userId, UUID friendId) implements FreamEvent {
    }

    /**
     * Game added to a library by scan or admin
     */
    public record GameAdded(UUID gameId) implements FreamEvent {
    }

    /**
     * Existing game saved again
     * Identifiers, executors, metadata, media or tags changed, load the game for its state
     */
    public record GameUpdated(UUID gameId) implements FreamEvent {
    }

    /**
     * Game executor created, changed or deleted
     * Load it for its state, gone means deleted, assigning to a game sends GameUpdated
     */
    public record ExecutorChanged(UUID executorId) implements FreamEvent {
    }

    /**
     * Game removed, plugins delete what they keep about it
     */
    public record GameRemoved(UUID gameId) implements FreamEvent {
    }

    /**
     * Library scan finished
     */
    public record LibraryScanned(UUID libraryId) implements FreamEvent {
    }

    /**
     * User added a game to their library
     */
    public record GameOwned(UUID userId, UUID gameId) implements FreamEvent {
    }

    /**
     * User started a game
     */
    public record GameSessionStarted(UUID userId, UUID gameId) implements FreamEvent {
    }

    /**
     * User ended a game
     * @param minutes: double length of the session
     */
    public record GameSessionEnded(UUID userId, UUID gameId, double minutes) implements FreamEvent {
    }

    /**
     * Media file stored
     * @param ownerId: UUID owner, null for media without owner
     */
    public record MediaStored(UUID mediaId, MediaCategory category, UUID ownerId) implements FreamEvent {
    }

    /**
     * Media file deleted
     */
    public record MediaDeleted(UUID mediaId, MediaCategory category) implements FreamEvent {
    }

    /**
     * New version of a cloud save archive by upload or restore
     */
    public record SaveArchiveCreated(UUID userId, UUID saveGameId) implements FreamEvent {
    }
}
