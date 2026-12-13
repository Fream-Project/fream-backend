package org.fream.features.multiplayer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.fream.authentication.JwtUtils;
import org.fream.permission.Grant;
import org.fream.permission.PermissionService;
import org.fream.permission.RoleService;
import org.fream.user.UserEntity;
import org.fream.user.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Lobbies with several players through a real server: HTTP with real tokens and the signaling WebSocket
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class LobbyEndToEndTest {

    @LocalServerPort int port;
    @Autowired UserRepository users;
    @Autowired RoleService roles;
    @Autowired PermissionService permissions;
    @Autowired JwtUtils jwt;

    final HttpClient http = HttpClient.newHttpClient();
    final ObjectMapper mapper = new ObjectMapper();
    final List<Peer> peers = new ArrayList<>();

    /**
     * Logged in test user
     * @param id: UUID user id
     * @param token: String JWT
     */
    record Player(UUID id, String token) {
    }

    /**
     * Cleanup after each test
     */
    @AfterEach
    void closeSockets() {
        peers.forEach(p -> p.ws.abort());
    }

    /**
     * Helper Method: New user with lobby rights
     * @return Player logged in
     */
    Player player() {
        UserEntity u = new UserEntity();
        u.setUsername("mp-" + UUID.randomUUID().toString().substring(0, 8));
        roles.assignDefaultRoles(u);
        u = users.save(u);
        permissions.invalidateAll();
        return new Player(u.getId(), jwt.generateToken(u.getId(), u.getUsername(), jwt.getExpirationTime()));
    }

    /**
     * Helper Method: Request as a player
     * @param method: String HTTP method
     * @param path: String path
     * @param p: Player player
     * @param json: String body, null for none
     * @return HttpResponse answer
     */
    HttpResponse<String> send(String method, String path, Player p, String json) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json))
                .header("Authorization", "Bearer " + p.token());
        if (json != null) b.header("Content-Type", "application/json");
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    /**
     * Helper Method: Creates a lobby
     * @param host: Player player
     * @param name: String lobby name
     * @return UUID lobby id
     */
    UUID create(Player host, String name) throws Exception {
        HttpResponse<String> r = send("POST", "/api/multiplayer/network/create", host, "{\"name\":\"" + name + "\",\"invitedUserIds\":[]}");
        assertEquals(200, r.statusCode(), r.body());
        return UUID.fromString(mapper.readTree(r.body()).get("id").asText());
    }

    /**
     * Helper Method: Joins a lobby
     * @param p: Player player
     * @param lobby: UUID lobby id
     * @return int HTTP status
     */
    int join(Player p, UUID lobby) throws Exception {
        return send("POST", "/api/multiplayer/network/join?networkId=" + lobby, p, null).statusCode();
    }

    /**
     * Helper Method: Members of a lobby
     * @param p: Player player asking
     * @param lobby: UUID lobby id
     * @return JsonNode member list
     */
    JsonNode members(Player p, UUID lobby) throws Exception {
        HttpResponse<String> r = send("GET", "/api/multiplayer/network/members?networkId=" + lobby, p, null);
        return r.statusCode() == 200 ? mapper.readTree(r.body()) : null;
    }


    /**
     * Five players over HTTP and strangers see nothing
     */
    @Test
    void fivePlayersOverHttpAndStrangersSeeNothing() throws Exception {
        Player host = player();
        List<Player> guests = List.of(player(), player(), player(), player());
        UUID lobby = create(host, "LAN party");
        for (Player g : guests) assertEquals(200, join(g, lobby));

        JsonNode list = members(guests.get(2), lobby);
        assertEquals(5, list.size());
        Set<String> ips = new HashSet<>();
        list.forEach(m -> ips.add(m.get("virtualIpAddress").asText()));
        assertEquals(5, ips.size(), "distinct addresses");
        list.forEach(m -> assertTrue(m.get("permissions").toString().contains("call.voice"), m.toString()));

        Player stranger = player();
        assertNull(members(stranger, lobby), "no member list for strangers");
        assertEquals(404, send("GET", "/api/multiplayer/network/members?networkId=" + lobby, stranger, null).statusCode());
        assertEquals(404, send("POST", "/api/multiplayer/network/invite?networkId=" + lobby + "&targetUserId=" + player().id(), stranger, null).statusCode(),
                "strangers cannot push people into the lobby");

        Player friend = player();
        assertEquals(200, send("POST", "/api/multiplayer/network/invite?networkId=" + lobby + "&targetUserId=" + friend.id(), host, null).statusCode());
        assertEquals(6, members(host, lobby).size());
        assertEquals(409, join(friend, lobby), "twice");
        assertEquals(404, join(friend, UUID.randomUUID()));
        assertEquals(400, send("POST", "/api/multiplayer/network/create", host, "{\"name\":\"  \"}").statusCode());
        assertTrue(send("GET", "/api/multiplayer/networks", friend, null).body().contains(lobby.toString()));
    }

    /**
     * Rights decide who creates joins and what others see
     */
    @Test
    void rightsDecideWhoCreatesJoinsAndWhatOthersSee() throws Exception {
        Player host = player();
        UUID lobby = create(host, "rights");
        Player muted = player();
        UserEntity u = users.findById(muted.id()).orElseThrow();
        u.getPersonalGrants().put("multiplayer.join", Grant.DENY);
        u.getPersonalGrants().put("multiplayer.create", Grant.DENY);
        u.getPersonalGrants().put("call.voice", Grant.DENY);
        users.save(u);
        permissions.invalidateAll();
        assertEquals(403, join(muted, lobby));
        assertEquals(403, send("POST", "/api/multiplayer/network/create", muted, "{\"name\":\"x\"}").statusCode());
        // invited by the host anyway: in, but the others see he may not talk
        assertEquals(200, send("POST", "/api/multiplayer/network/invite?networkId=" + lobby + "&targetUserId=" + muted.id(), host, null).statusCode());
        for (JsonNode m : members(host, lobby)) {
            if (m.get("userId").asText().equals(muted.id().toString())) {
                assertFalse(m.get("permissions").toString().contains("call.voice"), m.toString());
                assertTrue(m.get("permissions").toString().contains("call.screenshare"));
            }
        }
        // only moderators delete lobbies of others
        assertEquals(403, send("DELETE", "/api/multiplayer/network/delete?networkId=" + lobby, host, null).statusCode());
    }

    /**
     * When the last player leaves the lobby is gone
     */
    @Test
    void whenTheLastPlayerLeavesTheLobbyIsGone() throws Exception {
        Player a = player(), b = player(), c = player();
        UUID lobby = create(a, "short");
        assertEquals(200, join(b, lobby));
        assertEquals(200, join(c, lobby));
        // the host leaves: the lobby stays
        send("POST", "/api/multiplayer/network/leave?networkId=" + lobby, a, null);
        assertEquals(2, members(b, lobby).size());
        send("POST", "/api/multiplayer/network/leave?networkId=" + lobby, b, null);
        send("POST", "/api/multiplayer/network/leave?networkId=" + lobby, c, null);
        assertEquals(404, join(player(), lobby), "nobody left: deleted");
        assertEquals("[]", send("GET", "/api/multiplayer/networks", c, null).body());
    }


    /**
     * A WebSocket client that collects every message
     */
    final class Peer implements WebSocket.Listener {
        final Player player;
        final BlockingQueue<JsonNode> inbox = new LinkedBlockingQueue<>();
        final CompletableFuture<Integer> closed = new CompletableFuture<>();
        WebSocket ws;
        private final StringBuilder partial = new StringBuilder();

        Peer(Player player) throws Exception {
            this.player = player;
            this.ws = http.newWebSocketBuilder()
                    .buildAsync(URI.create("ws://localhost:" + port + "/api/ws/signaling?token=" + player.token()), this)
                    .get(10, TimeUnit.SECONDS);
            peers.add(this);
        }

        /**
         * Collects text parts, whole messages go to the inbox
         * @param webSocket: WebSocket socket
         * @param data: CharSequence text part
         * @param last: boolean last part
         * @return CompletionStage next request
         */
        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            partial.append(data);
            if (last) {
                try {
                    inbox.add(mapper.readTree(partial.toString()));
                } catch (Exception ignored) {
                    // not JSON
                }
                partial.setLength(0);
            }
            webSocket.request(1);
            return null;
        }

        /**
         * Remembers the close code
         * @param webSocket: WebSocket socket
         * @param statusCode: int close code
         * @param reason: String close reason
         * @return CompletionStage null
         */
        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            closed.complete(statusCode);
            return null;
        }

        /**
         * Closes with an error
         * @param webSocket: WebSocket socket
         * @param error: Throwable thrown
         */
        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            closed.complete(-1);
        }

        /**
         * Sends a signaling message
         * @param type: String message type
         * @param sender: UUID own id
         * @param target: UUID receiver
         * @param network: UUID lobby network
         * @param payload: String content
         */
        void send(String type, UUID sender, UUID target, UUID network, String payload) {
            var m = mapper.createObjectNode().put("type", type);
            if (sender != null) m.put("senderId", sender.toString());
            if (target != null) m.put("targetId", target.toString());
            if (network != null) m.put("networkId", network.toString());
            if (payload != null) m.put("payload", payload);
            ws.sendText(m.toString(), true).join();
        }

        /**
         * Registers the peer for a lobby
         * @param lobby: UUID lobby id
         */
        void register(UUID lobby) {
            send("REGISTER", player.id(), null, lobby, null);
        }

        /**
         * Next message of this type, others are skipped, null after the timeout
         */
        JsonNode await(String type, long millis) throws InterruptedException {
            long end = System.currentTimeMillis() + millis;
            while (System.currentTimeMillis() < end) {
                JsonNode m = inbox.poll(end - System.currentTimeMillis(), TimeUnit.MILLISECONDS);
                if (m != null && type.equals(m.path("type").asText())) return m;
            }
            return null;
        }

        /**
         * All messages of this type that arrive within the time
         */
        List<JsonNode> collect(String type, long millis) throws InterruptedException {
            List<JsonNode> all = new ArrayList<>();
            long end = System.currentTimeMillis() + millis;
            while (System.currentTimeMillis() < end) {
                JsonNode m = inbox.poll(end - System.currentTimeMillis(), TimeUnit.MILLISECONDS);
                if (m != null && type.equals(m.path("type").asText())) all.add(m);
            }
            return all;
        }
    }

    /**
     * Four players find each other and messages go only where they belong
     */
    @Test
    void fourPlayersFindEachOtherAndMessagesGoOnlyWhereTheyBelong() throws Exception {
        Player p1 = player(), p2 = player(), p3 = player(), p4 = player();
        UUID lobby = create(p1, "signaling");
        for (Player p : List.of(p2, p3, p4)) assertEquals(200, join(p, lobby));
        Player other = player();
        UUID otherLobby = create(other, "elsewhere");

        Peer s1 = new Peer(p1), s2 = new Peer(p2), s3 = new Peer(p3);
        s1.register(lobby);
        s2.register(lobby);
        s3.register(lobby);
        Peer sOther = new Peer(other);
        sOther.register(otherLobby);
        // the three see each other
        assertNotNull(s1.await("PEER_ONLINE", 3000));
        Thread.sleep(300);

        Peer s4 = new Peer(p4);
        s4.register(lobby);
        // the newcomer learns about all three, each of them about the newcomer
        Set<String> seen = new HashSet<>();
        for (JsonNode m : s4.collect("PEER_ONLINE", 1500)) seen.add(m.get("senderId").asText());
        assertEquals(Set.of(p1.id().toString(), p2.id().toString(), p3.id().toString()), seen);
        for (Peer s : List.of(s1, s2, s3)) {
            assertTrue(s.collect("PEER_ONLINE", 800).stream().anyMatch(m -> m.get("senderId").asText().equals(p4.id().toString())));
        }
        assertTrue(sOther.collect("PEER_ONLINE", 500).isEmpty(), "other lobbies hear nothing");

        // a relay packet reaches exactly its target, with the true sender, even when the sender lies
        s1.send("RELAY_PACKET", p2.id(), p3.id(), otherLobby, "hello-3");
        JsonNode got = s3.await("RELAY_PACKET", 2000);
        assertNotNull(got);
        assertEquals("hello-3", got.get("payload").asText());
        assertEquals(p1.id().toString(), got.get("senderId").asText(), "sender set by the server");
        assertEquals(lobby.toString(), got.get("networkId").asText());
        for (Peer s : List.of(s1, s2, s4, sOther)) assertTrue(s.collect("RELAY_PACKET", 300).isEmpty());

        // a broadcast reaches every other member of the lobby, nobody else
        s2.send("BROADCAST_CHAT", null, null, null, "gg");
        for (Peer s : List.of(s1, s3, s4)) {
            JsonNode chat = s.await("BROADCAST_CHAT", 2000);
            assertNotNull(chat);
            assertEquals(p2.id().toString(), chat.get("senderId").asText());
        }
        assertTrue(s2.collect("BROADCAST_CHAT", 300).isEmpty(), "not back to the sender");
        assertTrue(sOther.collect("BROADCAST_CHAT", 300).isEmpty(), "not to other lobbies");

        // someone of another lobby cannot reach these players
        sOther.send("RELAY_PACKET", null, p1.id(), lobby, "intrusion");
        assertTrue(s1.collect("RELAY_PACKET", 500).isEmpty());

        // a player leaves on purpose: the others see him go
        s4.send("BYE", null, null, null, null);
        for (Peer s : List.of(s1, s2, s3)) {
            JsonNode off = s.await("PEER_OFFLINE", 2000);
            assertNotNull(off);
            assertEquals(p4.id().toString(), off.get("senderId").asText());
        }
    }

    /**
     * Strangers and impostors are thrown out
     */
    @Test
    void strangersAndImpostorsAreThrownOut() throws Exception {
        Player host = player();
        UUID lobby = create(host, "closed");
        Player stranger = player();

        Peer intruder = new Peer(stranger);
        // not a member
        intruder.register(lobby);
        assertNotNull(intruder.closed.get(3, TimeUnit.SECONDS), "closed");

        Peer impostor = new Peer(player());
        // pretends to be the host
        impostor.send("REGISTER", host.id(), null, lobby, null);
        assertNotNull(impostor.closed.get(3, TimeUnit.SECONDS), "closed");

        // a broken token: no connection at all, the handshake is refused
        java.util.concurrent.ExecutionException refused = org.junit.jupiter.api.Assertions.assertThrows(
                java.util.concurrent.ExecutionException.class,
                () -> http.newWebSocketBuilder().buildAsync(URI.create("ws://localhost:" + port + "/api/ws/signaling?token=garbage"),
                        new WebSocket.Listener() {}).get(5, TimeUnit.SECONDS));
        assertTrue(String.valueOf(refused.getCause()).contains("401") || refused.getCause() instanceof java.net.http.WebSocketHandshakeException,
                String.valueOf(refused.getCause()));
    }

    /**
     * A player locked during the game loses the connection
     */
    @Test
    void aPlayerLockedDuringTheGameLosesTheConnection() throws Exception {
        Player host = player(), guest = player();
        UUID lobby = create(host, "lock");
        assertEquals(200, join(guest, lobby));
        Peer sHost = new Peer(host), sGuest = new Peer(guest);
        sHost.register(lobby);
        sGuest.register(lobby);
        assertNotNull(sHost.await("PEER_ONLINE", 3000));

        UserEntity u = users.findById(guest.id()).orElseThrow();
        u.getPersonalGrants().put("account.login", Grant.DENY);
        users.save(u);
        permissions.invalidateAll();

        sGuest.send("RELAY_PACKET", null, host.id(), null, "still here?");
        assertNotNull(sGuest.closed.get(3, TimeUnit.SECONDS), "closed with the next message");
        assertTrue(sHost.collect("RELAY_PACKET", 500).isEmpty(), "the packet did not arrive");
    }
}
