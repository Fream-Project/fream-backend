package org.fream.features.multiplayer;

import java.util.Set;
import java.util.UUID;

/**
 * The member list of a lobby changed, join, invite, leave, lobby deleted, affectedUserIds holds the
 * members before and after the change, so removed members learn about it too
 */
public record LobbyMembersChangedEvent(UUID networkId, Set<UUID> affectedUserIds) {}
