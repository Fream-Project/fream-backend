package org.fream.features.multiplayer;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

/**
 * Repository Interface for managing VirtualNetworkEntity
 */
@Repository
public interface VirtualNetworkRepository extends JpaRepository<VirtualNetworkEntity, UUID> {
}