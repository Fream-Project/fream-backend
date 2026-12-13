package org.fream.features.multiplayer;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Entity representing a virtual Multiplayer Network, Lobby
 * Implements VirtualNetwork Interface
 */
@Entity
@Table(name = "virtual_networks")
@Getter
@Setter
@NoArgsConstructor
public class VirtualNetworkEntity implements VirtualNetwork {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private UUID hostId;

    @Column(nullable = false)
    private String baseIp;

    @Column(nullable = false)
    private String subnetMask;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}