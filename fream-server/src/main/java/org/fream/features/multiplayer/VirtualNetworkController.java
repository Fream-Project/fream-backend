package org.fream.features.multiplayer;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.features.multiplayer.dto.CreateNetworkForm;
import org.fream.features.multiplayer.dto.MultiplayerConfigDto;
import org.fream.features.multiplayer.dto.NetworkDto;
import org.fream.features.multiplayer.dto.NetworkMemberDto;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * REST endpoints of the multiplayer lobbies
 */
@RestController
@Slf4j
@RequestMapping("/api/multiplayer")
public class VirtualNetworkController {

    private final org.fream.permission.PermissionService permissions;

    private final VirtualNetworkServiceInterface virtualNetworkService;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final MultiplayerSettings multiplayerSettings;

    public VirtualNetworkController(VirtualNetworkServiceInterface virtualNetworkService,
                                    JwtAuthenticationFilter jwtAuthenticationFilter,
                                    MultiplayerSettings multiplayerSettings,
            org.fream.permission.PermissionService permissions) {
        this.permissions = permissions;
        this.virtualNetworkService = virtualNetworkService;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.multiplayerSettings = multiplayerSettings;
    }

    /**
     * Network settings the client needs for P2P, lobby subnet, subnets never used as P2P candidates
     */
    @GetMapping("/config")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<MultiplayerConfigDto> getConfig() {
        return ResponseEntity.ok(new MultiplayerConfigDto(
                multiplayerSettings.lobbySubnet().toString(),
                multiplayerSettings.p2pIgnoredSubnets().stream().map(Ipv4Subnet::toString).toList(),
                multiplayerSettings.stunServers()
        ));
    }

    /**
     * Creates a lobby with the user as host and invites users
     * @param request: HttpServletRequest of the user
     * @param form: CreateNetworkForm name and invited users
     * @return ResponseEntity NetworkDto, 400 without name
     */
    @PostMapping("/network/create")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.MULTIPLAYER_CREATE)
    public ResponseEntity<?> createNetwork(HttpServletRequest request, @RequestBody CreateNetworkForm form) {
        UUID currentUserUUID = jwtAuthenticationFilter.getCurrentUserUUID(request);

        if (form.name() == null || form.name().isBlank()) {
            return ResponseEntity.badRequest().body("Network name cannot be empty");
        }

        try {
            VirtualNetwork network = virtualNetworkService.createNetwork(form.name(), currentUserUUID);

            NetworkDto dto = new NetworkDto(
                    network.getId(),
                    network.getName(),
                    network.getHostId(),
                    network.getBaseIp(),
                    network.getSubnetMask(),
                    network.getCreatedAt()
            );
            return ResponseEntity.ok(dto);
        } catch (Exception e) {
            log.error("Failed to create network", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Failed to create network: " + e.getMessage());
        }
    }

    /**
     * Joins a lobby
     * @param request: HttpServletRequest of the user
     * @param networkId: UUID lobby
     * @return ResponseEntity member with virtual IP and MAC
     */
    @PostMapping("/network/join")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.MULTIPLAYER_JOIN)
    public ResponseEntity<?> joinNetwork(HttpServletRequest request, @RequestParam UUID networkId) {
        UUID currentUserUUID = jwtAuthenticationFilter.getCurrentUserUUID(request);

        try {
            VirtualNetworkMember member = virtualNetworkService.joinNetwork(networkId, currentUserUUID);

            NetworkMemberDto dto = new NetworkMemberDto(member.getId(),
                    member.getUserId(),
                    member.getVirtualIpAddress(),
                    member.getVirtualMacAddress(),
                    member.getJoinedAt(),
                            lobbyPermissions(member.getUserId()));
            return ResponseEntity.ok(dto);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(e.getMessage());
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(e.getMessage());
        } catch (Exception e) {
            log.error("Failed to join network", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Error joining network");
        }
    }

    /**
     * Leaves a lobby
     * @param request: HttpServletRequest of the user
     * @param networkId: UUID lobby
     * @return ResponseEntity ok
     */
    @PostMapping("/network/leave")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> leaveNetwork(HttpServletRequest request, @RequestParam UUID networkId) {
        UUID currentUserUUID = jwtAuthenticationFilter.getCurrentUserUUID(request);

        try {
            virtualNetworkService.leaveNetwork(networkId, currentUserUUID);
            return ResponseEntity.ok("Successfully left the network");
        } catch (Exception e) {
            log.error("Failed to leave network", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Error leaving network");
        }
    }

    /**
     * Members of a lobby, only for members and moderators
     * @param networkId: UUID lobby
     * @param request: HttpServletRequest of the user
     * @return ResponseEntity list of NetworkMemberDto, 404 for others
     */
    @GetMapping("/network/members")
    @PreAuthorize("isAuthenticated()")
    @Transactional(readOnly = true)
    public ResponseEntity<?> getNetworkMembers(@RequestParam UUID networkId, HttpServletRequest request) {
        // Addresses of the members only for members, moderators too, others are told nothing, not even that it exists
        if (!virtualNetworkService.isMember(networkId, jwtAuthenticationFilter.getCurrentUserUUID(request))
                && !org.fream.permission.CurrentUser.has(org.fream.permission.CorePermissions.MODERATION_LOBBIES_DELETE)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Network not found");
        }
        try {
            List<? extends VirtualNetworkMember> members = virtualNetworkService.getMembersOfNetwork(networkId);

            List<NetworkMemberDto> memberDtos = members.stream()
                    .map(m -> new NetworkMemberDto(m.getId(),
                            m.getUserId(),
                            m.getVirtualIpAddress(),
                            m.getVirtualMacAddress(),
                            m.getJoinedAt(),
                            lobbyPermissions(m.getUserId())))
                    .toList();

            return ResponseEntity.ok(memberDtos);
        } catch (Exception e) {
            log.error("Failed to fetch network members", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Error fetching members");
        }
    }

    /**
     * Deletes a lobby
     * @param networkId: UUID lobby
     * @return ResponseEntity ok
     */
    @DeleteMapping("/network/delete")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.MODERATION_LOBBIES_DELETE)
    public ResponseEntity<?> deleteNetwork(@RequestParam UUID networkId) {
        try {
            virtualNetworkService.deleteNetwork(networkId);
            return ResponseEntity.ok("Network deleted successfully");
        } catch (Exception e) {
            log.error("Failed to delete network", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Error deleting network");
        }
    }

    /**
     * Lobbies of the user
     * @param request: HttpServletRequest of the user
     * @return ResponseEntity list of NetworkDto
     */
    @GetMapping("/networks")
    @PreAuthorize("isAuthenticated()")
    @Transactional(readOnly = true)
    public ResponseEntity<?> getMyNetworks(HttpServletRequest request) {
        UUID currentUserUUID = jwtAuthenticationFilter.getCurrentUserUUID(request);
        List<? extends VirtualNetwork> networks = virtualNetworkService.getNetworksForUser(currentUserUUID);

        List<NetworkDto> dtos = networks.stream()
                .map(n -> new NetworkDto(
                        n.getId(),
                        n.getName(),
                        n.getHostId(),
                        n.getBaseIp(),
                        n.getSubnetMask(),
                        n.getCreatedAt()
                ))
                .toList();
        return ResponseEntity.ok(dtos);
    }

    /**
     * Invites a user into the lobby, only members can
     * @param networkId: UUID lobby
     * @param targetUserId: UUID invited user
     * @param request: HttpServletRequest of the inviting member
     * @return ResponseEntity ok, 404 for non members
     */
    @PostMapping("/network/invite")
    @PreAuthorize("isAuthenticated()")
    @org.fream.plugin.RequiresPermission(org.fream.permission.CorePermissions.MULTIPLAYER_INVITE)
    public ResponseEntity<?> inviteUserToNetwork(@RequestParam UUID networkId, @RequestParam UUID targetUserId,
                                                 HttpServletRequest request) {
        // Only members bring others into their lobby
        if (!virtualNetworkService.isMember(networkId, jwtAuthenticationFilter.getCurrentUserUUID(request))) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("Network not found");
        }
        try {
            VirtualNetworkMember member = virtualNetworkService.joinNetwork(networkId, targetUserId);
            NetworkMemberDto dto = new NetworkMemberDto(member.getId(),
                    member.getUserId(),
                    member.getVirtualIpAddress(),
                    member.getVirtualMacAddress(),
                    member.getJoinedAt(),
                            lobbyPermissions(member.getUserId()));
            return ResponseEntity.ok(dto);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(e.getMessage());
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(e.getMessage());
        } catch (Exception e) {
            log.error("Failed to invite user to network", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Error inviting user");
        }
    }

    private static final List<String> LOBBY_PERMISSIONS = List.of(
            org.fream.permission.CorePermissions.CALL_VOICE,
            org.fream.permission.CorePermissions.CALL_SCREENSHARE,
            org.fream.permission.CorePermissions.REMOTEPLAY_HOST,
            org.fream.permission.CorePermissions.REMOTEPLAY_JOIN);

    /**
     * Helper Method: Lobby rights of a user
     * @param userId: UUID of the user
     * @return List of rights the user has
     */
    private List<String> lobbyPermissions(UUID userId) {
        return LOBBY_PERMISSIONS.stream().filter(p -> permissions.has(userId, p)).toList();
    }
}
