package org.fream.features.multiplayer;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository interface for managing VirtualNetworkMemberEntity instances
 */
@Repository
public interface VirtualNetworkMemberRepository extends JpaRepository<VirtualNetworkMemberEntity, UUID> {
    /**
     * Members of a lobby
     * @param networkId: UUID lobby
     * @return List of members
     */
    List<VirtualNetworkMemberEntity> findByNetworkId(UUID networkId);
    /**
     * Membership of a user
     * @param networkId: UUID lobby
     * @param userId: UUID user
     * @return Optional member
     */
    Optional<VirtualNetworkMemberEntity> findByNetworkIdAndUserId(UUID networkId, UUID userId);

    /**
     * Memberships of a user
     * @param userId: UUID user
     * @return List of members
     */
    List<VirtualNetworkMemberEntity> findByUserId(UUID userId);

    /**
     * Virtual IP used in the lobby
     * @param networkId: UUID lobby
     * @param virtualIpAddress: String IP
     * @return true if taken
     */
    boolean existsByNetworkIdAndVirtualIpAddress(UUID networkId, String virtualIpAddress);
    /**
     * Virtual MAC used in the lobby
     * @param networkId: UUID lobby
     * @param virtualMacAddress: String MAC
     * @return true if taken
     */
    boolean existsByNetworkIdAndVirtualMacAddress(UUID networkId, String virtualMacAddress);

    /**
     * Removes all members of a lobby
     * @param networkId: UUID lobby
     */
    void deleteByNetworkId(UUID networkId);

    /**
     * Member count per lobby, largest first
     */
    @Query("SELECT COUNT(m) FROM VirtualNetworkMemberEntity m GROUP BY m.networkId ORDER BY COUNT(m) DESC")
    List<Long> countMembersPerNetworkDesc();

    /**
     * Member count of the fullest lobby, 0 without lobbies
     */
    default long countMembersOfLargestNetwork() {
        List<Long> counts = countMembersPerNetworkDesc();
        return counts.isEmpty() ? 0 : counts.getFirst();
    }
}