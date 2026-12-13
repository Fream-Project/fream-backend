package org.fream.features.multiplayer;

import org.fream.settings.*;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Settings of the multiplayer feature: registration, category MULTIPLAYER, validation and typed access
 */
@Component
public class MultiplayerSettings implements SettingsContributor, SettingValidator {

    /**
     * Subnet all lobbies take their members' virtual IPs from, all lobbies share it, a client is in one at a time
     */
    public static final String LOBBY_SUBNET = "multiplayer.lobby-subnet";
    /**
     * Subnets whose local addresses are never offered / used as P2P candidates, e.g. a split VPN to reach Fream
     */
    public static final String P2P_IGNORED_SUBNETS = "multiplayer.p2p-ignored-subnets";
    /**
     * Dev/test only: drop P2P signaling so every connection goes over the relay
     */
    public static final String FORCE_RELAY = "multiplayer.force-relay";
    /**
     * STUN servers clients ask for their public UDP address, comma-separated host[:port], tried in order
     */
    public static final String STUN_SERVERS = "multiplayer.stun-servers";

    public static final String DEFAULT_LOBBY_SUBNET = "10.0.0.0/24";
    public static final String DEFAULT_STUN_SERVERS =
            "stun.l.google.com:19302, stun1.l.google.com:19302, stun.cloudflare.com:3478";
    /**
     * Standard STUN port, RFC 8489, used when an entry has none
     */
    private static final int DEFAULT_STUN_PORT = 3478;
    /**
     * Smallest prefix, largest subnet allowed for lobbies, larger nets would only waste memory in the clients
     */
    private static final int MIN_LOBBY_PREFIX = 16;
    /**
     * Largest prefix allowed for lobbies: /29 still leaves room for 5 members
     */
    private static final int MAX_LOBBY_PREFIX = 29;

    private final SettingsServiceInterface settingsService;
    private final VirtualNetworkMemberRepository memberRepository;

    public MultiplayerSettings(SettingsServiceInterface settingsService, VirtualNetworkMemberRepository memberRepository) {
        this.settingsService = settingsService;
        this.memberRepository = memberRepository;
    }

    @Override
    public List<SettingDefinition> getInitialSettings() {
        return List.of(
                new SettingDefinition("Lobby Subnet (CIDR, all lobbies, e.g. 10.0.0.0/24)", LOBBY_SUBNET,
                        SettingCategory.MULTIPLAYER, DEFAULT_LOBBY_SUBNET),
                new SettingDefinition("Subnets ignored for P2P (comma-separated CIDRs, e.g. VPN)", P2P_IGNORED_SUBNETS,
                        SettingCategory.MULTIPLAYER, ""),
                new SettingDefinition("STUN Servers for P2P (comma-separated host[:port], empty = no public address)",
                        STUN_SERVERS, SettingCategory.MULTIPLAYER, DEFAULT_STUN_SERVERS),
                new SettingDefinition("Force Relay, no direct P2P (DEV/TEST ONLY)", FORCE_RELAY,
                        SettingCategory.MULTIPLAYER, "false")
        );
    }

    /**
     * Validator is responsible for the multiplayer settings
     * @param key: String setting key
     * @return true for lobby subnet, ignored subnets, force relay and STUN servers
     */
    @Override
    public boolean supports(String key) {
        return LOBBY_SUBNET.equals(key) || P2P_IGNORED_SUBNETS.equals(key) || FORCE_RELAY.equals(key)
                || STUN_SERVERS.equals(key);
    }

    /**
     * Checks a new value of a multiplayer setting
     * @param key: String setting key
     * @param value: String new value
     * @return Optional reason for rejecting, empty when valid
     */
    @Override
    public Optional<String> validate(String key, String value) {
        try {
            switch (key) {
                case LOBBY_SUBNET -> {
                    Ipv4Subnet subnet = Ipv4Subnet.parse(value);
                    if (subnet.prefix() < MIN_LOBBY_PREFIX || subnet.prefix() > MAX_LOBBY_PREFIX) {
                        return Optional.of("Lobby subnet prefix must be between /" + MIN_LOBBY_PREFIX + " and /"
                                + MAX_LOBBY_PREFIX + " (got /" + subnet.prefix() + ")");
                    }
                    long largestLobby = memberRepository.countMembersOfLargestNetwork();
                    if (largestLobby > subnet.memberCapacity()) {
                        return Optional.of("Subnet " + subnet + " only has room for " + subnet.memberCapacity()
                                + " members, but a lobby already has " + largestLobby);
                    }
                }
                case P2P_IGNORED_SUBNETS -> Ipv4Subnet.parseList(value);
                case STUN_SERVERS -> parseStunServers(value);
                case FORCE_RELAY -> {
                    if (!"true".equalsIgnoreCase(value.trim()) && !"false".equalsIgnoreCase(value.trim())) {
                        return Optional.of("Value must be true or false");
                    }
                }
                default -> {
                    return Optional.empty();
                }
            }
        } catch (IllegalArgumentException e) {
            return Optional.of(e.getMessage());
        }
        return Optional.empty();
    }

    /**
     * Subnet of the lobbies, default when the setting is broken
     * @return Ipv4Subnet
     */
    public Ipv4Subnet lobbySubnet() {
        try {
            return Ipv4Subnet.parse(settingsService.getSettingValueByKeyOr(LOBBY_SUBNET, DEFAULT_LOBBY_SUBNET));
        } catch (IllegalArgumentException e) {
            return Ipv4Subnet.parse(DEFAULT_LOBBY_SUBNET);
        }
    }

    /**
     * Subnets never used as P2P candidates
     * @return List of subnets, empty when the setting is broken
     */
    public List<Ipv4Subnet> p2pIgnoredSubnets() {
        try {
            return Ipv4Subnet.parseList(settingsService.getSettingValueByKeyOr(P2P_IGNORED_SUBNETS, ""));
        } catch (IllegalArgumentException e) {
            return List.of();
        }
    }

    /**
     * Configured STUN servers, normalized to host:port, empty when none are configured
     */
    public List<String> stunServers() {
        try {
            return parseStunServers(settingsService.getSettingValueByKeyOr(STUN_SERVERS, DEFAULT_STUN_SERVERS));
        } catch (IllegalArgumentException e) {
            return parseStunServers(DEFAULT_STUN_SERVERS);
        }
    }

    /**
     * Parses a comma-separated list of host[:port] entries, optional stun: scheme of WebRTC URLs accepted
     * Entries without port get DEFAULT_STUN_PORT
     *
     * @throws IllegalArgumentException naming the first invalid entry
     */
    static List<String> parseStunServers(String value) {
        List<String> servers = new ArrayList<>();
        if (value == null) return servers;
        for (String raw : value.split(",")) {
            String entry = raw.trim();
            if (entry.isEmpty()) continue;
            String hostPort = entry.regionMatches(true, 0, "stun:", 0, 5) ? entry.substring(5) : entry;
            String host = hostPort;
            int port = DEFAULT_STUN_PORT;
            int colon = hostPort.lastIndexOf(':');
            if (colon >= 0) {
                host = hostPort.substring(0, colon);
                try {
                    port = Integer.parseInt(hostPort.substring(colon + 1));
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Invalid port in STUN server '" + entry + "'");
                }
            }
            if (port < 1 || port > 65535) {
                throw new IllegalArgumentException("Port of STUN server '" + entry + "' must be between 1 and 65535");
            }
            if (!host.matches("[A-Za-z0-9.-]+")) {
                throw new IllegalArgumentException("Invalid host in STUN server '" + entry
                        + "' (expected host name or IPv4 address, e.g. stun.example.org:3478)");
            }
            String normalized = host.toLowerCase() + ":" + port;
            if (!servers.contains(normalized)) servers.add(normalized);
        }
        return servers;
    }

    /**
     * Every connection over the relay, dev and test only
     * @return true if forced
     */
    public boolean forceRelay() {
        return settingsService.getBooleanSetting(FORCE_RELAY, false);
    }
}
