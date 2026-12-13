package org.fream.features.multiplayer.dto;

import java.util.List;

/**
 * Network settings clients need for P2P: the lobby subnet, never a P2P candidate, it is the virtual LAN itself
 * subnets whose addresses must not be used as P2P candidates and the STUN servers, host:port to discover
 * the public address with
 */
public record MultiplayerConfigDto(
        String lobbySubnet,
        List<String> p2pIgnoredSubnets,
        List<String> stunServers
) {}
