package org.fream.features.multiplayer;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Entity representing a participant in a virtual network, Lobby
 * Implements VirtualNetworkMember Interface
 */
@Entity
@Table(name = "virtual_network_members", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"networkId", "userId"}),
        @UniqueConstraint(columnNames = {"networkId", "virtualIpAddress"}),
        @UniqueConstraint(columnNames = {"networkId", "virtualMacAddress"})
})
@Getter
@Setter
@NoArgsConstructor
public class VirtualNetworkMemberEntity implements VirtualNetworkMember {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private UUID networkId;

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String virtualIpAddress;

    @Column(nullable = false)
    private String virtualMacAddress;

    @Column(nullable = false, updatable = false)
    private LocalDateTime joinedAt = LocalDateTime.now();
}