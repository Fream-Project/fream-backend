package org.fream.features.multiplayer.dto;

import java.util.List;
import java.util.UUID;

/**
 * Body of lobby creation
 * @param name: String name of the lobby
 * @param invitedUserIds: List of users to invite
 */
public record CreateNetworkForm(String name, List<UUID> invitedUserIds) {}