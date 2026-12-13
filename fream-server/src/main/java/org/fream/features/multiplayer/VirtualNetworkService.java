package org.fream.features.multiplayer;

import org.fream.settings.SettingUpdatedEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;

/**
 * Service class for managing Virtual Networks and their members
 * Implements VirtualNetworkServiceInterface
 */
@Slf4j
@Service
public class VirtualNetworkService implements VirtualNetworkServiceInterface {

    private final VirtualNetworkRepository networkRepository;
    private final VirtualNetworkMemberRepository memberRepository;
    private final MultiplayerSettings multiplayerSettings;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionTemplate transactionTemplate;
    private final Random random = new Random();

    public VirtualNetworkService(VirtualNetworkRepository networkRepository, VirtualNetworkMemberRepository memberRepository,
                                 MultiplayerSettings multiplayerSettings, ApplicationEventPublisher eventPublisher,
                                 PlatformTransactionManager transactionManager) {
        this.networkRepository = networkRepository;
        this.memberRepository = memberRepository;
        this.multiplayerSettings = multiplayerSettings;
        this.eventPublisher = eventPublisher;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * Creates a lobby in the lobby subnet with the user as host
     * @param name: String name of the lobby
     * @param hostUserId: UUID of the host
     * @return VirtualNetwork created
     */
    @Override
    @Transactional
    public VirtualNetwork createNetwork(String name, UUID hostUserId) {
        VirtualNetworkEntity network = new VirtualNetworkEntity();
        network.setName(name);
        network.setHostId(hostUserId);
        Ipv4Subnet subnet = multiplayerSettings.lobbySubnet();
        network.setBaseIp(subnet.networkAddress());
        network.setSubnetMask(subnet.netmask());

        VirtualNetworkEntity savedNetwork = networkRepository.save(network);
        log.info("Created new Virtual Network '{}' ({}) by Host {}", name, savedNetwork.getId(), hostUserId);

        joinNetwork(savedNetwork.getId(), hostUserId);

        return savedNetwork;
    }

    /**
     * Joins of one lobby one after another, free address + save + commit, else two get the same address
     */
    private final Object[] joinLocks = new Object[64];
    {
        for (int i = 0; i < joinLocks.length; i++) joinLocks[i] = new Object();
    }

    /**
     * Joins of the same lobby run one after another up to their commit, a unique conflict that still happens,
     * e.g. another server instance is retried with a fresh address
     */
    @Override
    public VirtualNetworkMember joinNetwork(UUID networkId, UUID userId) {
        Object lock = joinLocks[Math.floorMod(networkId.hashCode(), joinLocks.length)];
        for (int attempt = 1; ; attempt++) {
            try {
                synchronized (lock) {
                    return transactionTemplate.execute(_ -> joinInTransaction(networkId, userId));
                }
            } catch (org.springframework.dao.DataIntegrityViolationException e) {
                if (attempt >= 5) throw new IllegalStateException("Could not join the lobby, please try again", e);
                log.debug("Join of {} to {} collided, retrying ({})", userId, networkId, attempt);
            }
        }
    }

    /**
     * Helper Method: Adds the user with a free IP and MAC
     * @param networkId: UUID lobby
     * @param userId: UUID user
     * @return VirtualNetworkMember, existing one if already member
     */
    private VirtualNetworkMember joinInTransaction(UUID networkId, UUID userId) {
        networkRepository.findById(networkId)
                .orElseThrow(() -> new IllegalArgumentException("Network not found: " + networkId));

        if (memberRepository.findByNetworkIdAndUserId(networkId, userId).isPresent()) {
            throw new IllegalStateException("User is already a member of this network");
        }

        VirtualNetworkMemberEntity member = new VirtualNetworkMemberEntity();
        member.setNetworkId(networkId);
        member.setUserId(userId);

        member.setVirtualIpAddress(findAvailableIp(networkId));
        member.setVirtualMacAddress(generateUniqueMac(networkId));

        VirtualNetworkMemberEntity savedMember = memberRepository.saveAndFlush(member);
        log.info("User {} joined Network {}. Assigned IP: {}, MAC: {}",
                userId, networkId, savedMember.getVirtualIpAddress(), savedMember.getVirtualMacAddress());

        publishMembersChanged(networkId, Set.of(userId));
        return savedMember;
    }

    /**
     * Removes the user, announces the change
     * @param networkId: UUID lobby
     * @param userId: UUID user
     */
    @Override
    @Transactional
    public void leaveNetwork(UUID networkId, UUID userId) {
        memberRepository.findByNetworkIdAndUserId(networkId, userId)
                .ifPresent(member -> {
                    memberRepository.delete(member);
                    memberRepository.flush();
                    log.info("User {} left Network {}", userId, networkId);
                    publishMembersChanged(networkId, Set.of(userId));
                    // Nobody left: the lobby goes, nobody could see or reach it any more
                    if (memberRepository.findByNetworkId(networkId).isEmpty()) {
                        networkRepository.deleteById(networkId);
                        log.info("Network {} deleted: its last member left", networkId);
                    }
                });
    }

    /**
     * User is member of the lobby
     * @param networkId: UUID lobby
     * @param userId: UUID user
     * @return true if member
     */
    @Override
    public boolean isMember(UUID networkId, UUID userId) {
        return networkId != null && userId != null && memberRepository.findByNetworkIdAndUserId(networkId, userId).isPresent();
    }

    /**
     * Members of a lobby
     * @param networkId: UUID lobby
     * @return List of members
     */
    @Override
    public List<? extends VirtualNetworkMember> getMembersOfNetwork(UUID networkId) {
        return memberRepository.findByNetworkId(networkId);
    }

    /**
     * Deletes a lobby with its members, announces it
     * @param networkId: UUID lobby
     */
    @Override
    @Transactional
    public void deleteNetwork(UUID networkId) {
        publishMembersChanged(networkId, Set.of());
        memberRepository.deleteByNetworkId(networkId);
        networkRepository.deleteById(networkId);
        log.info("Deleted Network {}", networkId);
    }

    /**
     * Lobbies the user is member of
     * @param userId: UUID user
     * @return List of lobbies
     */
    @Override
    @Transactional(readOnly = true)
    public List<? extends VirtualNetwork> getNetworksForUser(UUID userId) {
        // Find all memberships of user and load corresponding networks
        List<UUID> networkIds = memberRepository.findByUserId(userId).stream()
                .map(VirtualNetworkMemberEntity::getNetworkId)
                .toList();
        return networkRepository.findAllById(networkIds);
    }

    /**
     * Announces a member list change to everyone who was or is a member, signaling handler delivers it after commit
     * extraUserIds are users not or no longer in the list
     */
    private void publishMembersChanged(UUID networkId, Set<UUID> extraUserIds) {
        Set<UUID> affected = new HashSet<>(extraUserIds);
        memberRepository.findByNetworkId(networkId).forEach(m -> affected.add(m.getUserId()));
        eventPublisher.publishEvent(new LobbyMembersChangedEvent(networkId, affected));
    }

    /**
     * First free member address of the lobby subnet, each address at most once per lobby
     */
    private String findAvailableIp(UUID networkId) {
        Ipv4Subnet subnet = multiplayerSettings.lobbySubnet();
        for (long address = subnet.firstMemberAddress(); address <= subnet.lastMemberAddress(); address++) {
            String ipToTest = Ipv4Subnet.format(address);
            if (!memberRepository.existsByNetworkIdAndVirtualIpAddress(networkId, ipToTest)) {
                return ipToTest;
            }
        }
        throw new IllegalStateException("Network is full! No IPs available in " + subnet);
    }

    /**
     * Readdresses all lobbies when the lobby subnet changed
     * @param event: SettingUpdatedEvent of any setting
     */
    @EventListener
    public void onSettingUpdated(SettingUpdatedEvent event) {
        if (MultiplayerSettings.LOBBY_SUBNET.equals(event.key())) {
            readdressAllNetworks();
        }
    }

    /**
     * At startup: lobbies created under another subnet, e.g. before the setting existed are moved into it
     */
    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        readdressAllNetworks();
    }

    /**
     * Moves every lobby that is not in the configured subnet into it and gives all its members new, unique
     * addresses, in join order, connected clients are told to reconnect, {@link LobbySubnetChangedEvent}.
     */
    public void readdressAllNetworks() {
        Map<UUID, List<UUID>> changed = transactionTemplate.execute(_ -> readdressAllNetworksInTransaction());
        // Only after the commit: clients that reconnect right away must already see the new addresses
        if (changed != null && !changed.isEmpty()) {
            eventPublisher.publishEvent(new LobbySubnetChangedEvent(changed));
        }
    }

    /**
     * Helper Method: Moves every lobby and its members into the new subnet
     * @return Map lobby id to its members, only changed lobbies
     */
    private Map<UUID, List<UUID>> readdressAllNetworksInTransaction() {
        Ipv4Subnet subnet = multiplayerSettings.lobbySubnet();
        Map<UUID, List<UUID>> changed = new LinkedHashMap<>();
        for (VirtualNetworkEntity network : networkRepository.findAll()) {
            if (subnet.networkAddress().equals(network.getBaseIp()) && subnet.netmask().equals(network.getSubnetMask())) {
                continue;
            }
            List<VirtualNetworkMemberEntity> members = new ArrayList<>(memberRepository.findByNetworkId(network.getId()));
            if (members.size() > subnet.memberCapacity()) {
                log.error("Lobby {} has {} members, subnet {} only fits {}: not re-addressed",
                        network.getId(), members.size(), subnet, subnet.memberCapacity());
                continue;
            }
            members.sort(Comparator.comparing(VirtualNetworkMemberEntity::getJoinedAt));
            // Two steps because, networkId, virtualIpAddress is unique: old and new ranges may overlap
            for (VirtualNetworkMemberEntity member : members) {
                member.setVirtualIpAddress("readdress-" + member.getId());
            }
            memberRepository.saveAllAndFlush(members);
            long address = subnet.firstMemberAddress();
            for (VirtualNetworkMemberEntity member : members) {
                member.setVirtualIpAddress(Ipv4Subnet.format(address++));
            }
            memberRepository.saveAllAndFlush(members);
            network.setBaseIp(subnet.networkAddress());
            network.setSubnetMask(subnet.netmask());
            networkRepository.save(network);
            changed.put(network.getId(), members.stream().map(VirtualNetworkMemberEntity::getUserId).toList());
            log.info("Lobby {} moved to subnet {} ({} members re-addressed)", network.getId(), subnet, members.size());
        }
        return changed;
    }

    /**
     * Helper Method: Random locally administered MAC not used in the lobby
     * @param networkId: UUID lobby
     * @return String MAC
     */
    private String generateUniqueMac(UUID networkId) {
        String generatedMac;
        do {
            byte[] mac = new byte[6];
            random.nextBytes(mac);
            mac[0] = (byte) ((mac[0] & 0xFC) | 0x02);

            generatedMac = String.format("%02x:%02x:%02x:%02x:%02x:%02x",
                    mac[0], mac[1], mac[2], mac[3], mac[4], mac[5]);

        } while (memberRepository.existsByNetworkIdAndVirtualMacAddress(networkId, generatedMac));

        return generatedMac;
    }
}