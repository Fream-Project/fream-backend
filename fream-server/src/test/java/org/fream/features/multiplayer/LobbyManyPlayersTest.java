package org.fream.features.multiplayer;

import org.fream.settings.SettingsServiceInterface;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.test.context.ActiveProfiles;

import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Lobbies with many players: addresses, leaving / rejoining, full lobbies, simultaneous joins, events, re-addressing
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(LobbyManyPlayersTest.Events.class)
class LobbyManyPlayersTest {

    /**
     * Records lobby events
     */
    @TestConfiguration
    static class Events {
        final List<LobbyMembersChangedEvent> changed = new CopyOnWriteArrayList<>();
        final List<LobbySubnetChangedEvent> readdressed = new CopyOnWriteArrayList<>();

        /**
         * Records a member change
         * @param e: LobbyMembersChangedEvent event
         */
        @EventListener
        void on(LobbyMembersChangedEvent e) {
            changed.add(e);
        }

        /**
         * Records a new subnet
         * @param e: LobbySubnetChangedEvent event
         */
        @EventListener
        void on(LobbySubnetChangedEvent e) {
            readdressed.add(e);
        }
    }

    @Autowired VirtualNetworkService service;
    @Autowired VirtualNetworkMemberRepository members;
    @Autowired SettingsServiceInterface settings;
    @Autowired Events events;

    /**
     * Cleanup after each test
     */
    @AfterEach
    void resetSubnet() {
        settings.updateSettingValue(MultiplayerSettings.LOBBY_SUBNET, MultiplayerSettings.DEFAULT_LOBBY_SUBNET);
        service.readdressAllNetworks();
    }

    /**
     * Helper Method: Random user id
     * @return UUID id
     */
    private static UUID user() {
        return UUID.randomUUID();
    }

    /**
     * Helper Method: Addresses of the members
     * @param network: UUID lobby
     * @return Set of addresses
     */
    private Set<String> ips(UUID network) {
        Set<String> ips = new HashSet<>();
        service.getMembersOfNetwork(network).forEach(m -> ips.add(m.getVirtualIpAddress()));
        return ips;
    }

    /**
     * Eight players get distinct addresses in order
     */
    @Test
    void eightPlayersGetDistinctAddressesInOrder() {
        UUID host = user();
        UUID lobby = service.createNetwork("LAN party", host).getId();
        List<UUID> players = new ArrayList<>(List.of(host));
        for (int i = 0; i < 7; i++) {
            UUID p = user();
            players.add(p);
            service.joinNetwork(lobby, p);
        }
        var list = service.getMembersOfNetwork(lobby);
        assertEquals(8, list.size());
        Set<String> ips = new HashSet<>();
        Set<String> macs = new HashSet<>();
        list.forEach(m -> {
            ips.add(m.getVirtualIpAddress());
            macs.add(m.getVirtualMacAddress());
            assertTrue(m.getVirtualMacAddress().matches("[0-9a-f]{2}(:[0-9a-f]{2}){5}"), m.getVirtualMacAddress());
            // locally administered unicast MAC
            assertEquals(2, Integer.parseInt(m.getVirtualMacAddress().substring(0, 2), 16) & 3);
        });
        assertEquals(8, ips.size(), "no address twice");
        assertEquals(8, macs.size(), "no MAC twice");
        Set<String> expected = new HashSet<>();
        for (int i = 2; i <= 9; i++) expected.add("10.0.0." + i);
        assertEquals(expected, ips, "first member addresses of 10.0.0.0/24, in join order");
        for (UUID p : players) {
            assertTrue(service.getNetworksForUser(p).stream().anyMatch(n -> n.getId().equals(lobby)));
        }
    }

    /**
     * A freed address is used again and nothing moves for the others
     */
    @Test
    void aFreedAddressIsUsedAgainAndNothingMovesForTheOthers() {
        UUID a = user(), b = user(), c = user(), d = user();
        UUID lobby = service.createNetwork("reuse", a).getId();
        service.joinNetwork(lobby, b);
        service.joinNetwork(lobby, c);
        String cIp = members.findByNetworkIdAndUserId(lobby, c).orElseThrow().getVirtualIpAddress();
        // 10.0.0.3 becomes free
        service.leaveNetwork(lobby, b);
        service.joinNetwork(lobby, d);
        assertEquals("10.0.0.3", members.findByNetworkIdAndUserId(lobby, d).orElseThrow().getVirtualIpAddress());
        assertEquals(cIp, members.findByNetworkIdAndUserId(lobby, c).orElseThrow().getVirtualIpAddress(), "others keep theirs");
        assertEquals(3, service.getMembersOfNetwork(lobby).size());
        // leaving twice: nothing
        service.leaveNetwork(lobby, b);
        assertEquals(3, service.getMembersOfNetwork(lobby).size());
    }

    /**
     * Joining twice or an unknown lobby is refused
     */
    @Test
    void joiningTwiceOrAnUnknownLobbyIsRefused() {
        UUID host = user();
        UUID lobby = service.createNetwork("x", host).getId();
        assertThrows(IllegalStateException.class, () -> service.joinNetwork(lobby, host));
        assertThrows(IllegalArgumentException.class, () -> service.joinNetwork(UUID.randomUUID(), user()));
        assertEquals(1, service.getMembersOfNetwork(lobby).size());
    }

    /**
     * A full lobby refuses the next player
     */
    @Test
    void aFullLobbyRefusesTheNextPlayer() {
        // .2 - .6: 5 members
        settings.updateSettingValue(MultiplayerSettings.LOBBY_SUBNET, "10.9.0.0/29");
        UUID lobby = service.createNetwork("small", user()).getId();
        for (int i = 0; i < 4; i++) service.joinNetwork(lobby, user());
        IllegalStateException full = assertThrows(IllegalStateException.class, () -> service.joinNetwork(lobby, user()));
        assertTrue(full.getMessage().contains("full"), full.getMessage());
        assertEquals(5, service.getMembersOfNetwork(lobby).size());
    }

    /**
     * Many players joining at the same time all get in
     */
    @Test
    void manyPlayersJoiningAtTheSameTimeAllGetIn() throws Exception {
        UUID lobby = service.createNetwork("rush", user()).getId();
        int players = 8;
        ExecutorService pool = Executors.newFixedThreadPool(players);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<?>> joins = new ArrayList<>();
        List<Throwable> failures = Collections.synchronizedList(new ArrayList<>());
        for (int i = 0; i < players; i++) {
            joins.add(pool.submit(() -> {
                go.await();
                try {
                    service.joinNetwork(lobby, user());
                } catch (Throwable t) {
                    failures.add(t);
                }
                return null;
            }));
        }
        go.countDown();
        for (Future<?> f : joins) f.get(30, TimeUnit.SECONDS);
        pool.shutdown();
        assertTrue(failures.isEmpty(), "failed joins: " + failures);
        assertEquals(players + 1, service.getMembersOfNetwork(lobby).size());
        assertEquals(players + 1, ips(lobby).size(), "no address twice");
    }

    /**
     * Every member hears about changes also those who left
     */
    @Test
    void everyMemberHearsAboutChangesAlsoThoseWhoLeft() {
        UUID a = user(), b = user(), c = user(), d = user();
        UUID lobby = service.createNetwork("events", a).getId();
        service.joinNetwork(lobby, b);
        service.joinNetwork(lobby, c);
        events.changed.clear();
        service.joinNetwork(lobby, d);
        assertEquals(Set.of(a, b, c, d), last(lobby).affectedUserIds());
        service.leaveNetwork(lobby, b);
        assertEquals(Set.of(a, b, c, d), last(lobby).affectedUserIds(), "the one who left too");
        service.deleteNetwork(lobby);
        assertEquals(Set.of(a, c, d), last(lobby).affectedUserIds());
        assertTrue(service.getMembersOfNetwork(lobby).isEmpty());
        assertFalse(service.getNetworksForUser(a).stream().anyMatch(n -> n.getId().equals(lobby)));
    }

    /**
     * Helper Method: Last member change of a lobby
     * @param lobby: UUID lobby id
     * @return LobbyMembersChangedEvent event
     */
    private LobbyMembersChangedEvent last(UUID lobby) {
        List<LobbyMembersChangedEvent> mine = events.changed.stream().filter(e -> e.networkId().equals(lobby)).toList();
        assertFalse(mine.isEmpty());
        return mine.getLast();
    }

    /**
     * Another subnet gives everyone new distinct addresses in join order
     */
    @Test
    void anotherSubnetGivesEveryoneNewDistinctAddressesInJoinOrder() throws Exception {
        UUID a = user(), b = user(), c = user(), d = user(), e = user();
        UUID lobby = service.createNetwork("move", a).getId();
        for (UUID u : List.of(b, c, d, e)) {
            // distinct join times
            Thread.sleep(2);
            service.joinNetwork(lobby, u);
        }
        events.readdressed.clear();
        settings.updateSettingValue(MultiplayerSettings.LOBBY_SUBNET, "172.20.0.0/24");
        service.readdressAllNetworks();
        assertEquals(List.of("172.20.0.2", "172.20.0.3", "172.20.0.4", "172.20.0.5", "172.20.0.6"),
                List.of(a, b, c, d, e).stream().map(u -> members.findByNetworkIdAndUserId(lobby, u).orElseThrow().getVirtualIpAddress()).toList());
        assertTrue(events.readdressed.stream().anyMatch(ev -> ev.membersByNetwork().get(lobby) != null
                && ev.membersByNetwork().get(lobby).size() == 5));
        // joining afterwards continues in the new subnet
        service.joinNetwork(lobby, user());
        assertTrue(ips(lobby).contains("172.20.0.7"));
    }
}
