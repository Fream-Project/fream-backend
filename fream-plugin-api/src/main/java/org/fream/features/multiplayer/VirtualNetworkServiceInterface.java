package org.fream.features.multiplayer;

import java.util.List;
import java.util.UUID;

/**
 * Interface for managing virtual networks
 */
public interface VirtualNetworkServiceInterface {
    /**
     * Creates a lobby with the user as host
     * @param name: String name of the lobby
     * @param hostUserId: UUID of the host
     * @return VirtualNetwork created
     */
    VirtualNetwork createNetwork(String name, UUID hostUserId);
    /**
     * Adds a user to a lobby with own virtual IP and MAC
     * @param networkId: UUID of the lobby
     * @param userId: UUID of the user
     * @return VirtualNetworkMember of the user
     */
    VirtualNetworkMember joinNetwork(UUID networkId, UUID userId);
    /**
     * Removes a user from a lobby
     * @param networkId: UUID of the lobby
     * @param userId: UUID of the user
     */
    void leaveNetwork(UUID networkId, UUID userId);
    /**
     * Members of a lobby
     * @param networkId: UUID of the lobby
     * @return List of members
     */
    List<? extends VirtualNetworkMember> getMembersOfNetwork(UUID networkId);

    /**
     * User is a member of the lobby
     * @param networkId: UUID of the lobby
     * @param userId: UUID of the user
     * @return true if member
     */
    boolean isMember(UUID networkId, UUID userId);
    /**
     * Deletes a lobby with its members
     * @param networkId: UUID of the lobby
     */
    void deleteNetwork(UUID networkId);
    /**
     * Lobbies of a user
     * @param userId: UUID of the user
     * @return List of lobbies the user is in
     */
    List<? extends VirtualNetwork> getNetworksForUser(UUID userId);
}