package org.fream.features.multiplayer;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The lobby subnet changed and every lobby got new member IPs: connected clients must rebuild their virtual LAN
 *
 * @param membersByNetwork: Map<UUID, List<UUID>> members, user ids of each re-addressed lobby
 */
public record LobbySubnetChangedEvent(Map<UUID, List<UUID>> membersByNetwork) {}
