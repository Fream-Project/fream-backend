package org.fream.social;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.fream.authentication.JwtUtils;
import org.fream.gamemanagement.database.game.GameEntity;
import org.fream.gamemanagement.database.game.GameRepository;
import org.fream.permission.Grant;
import org.fream.permission.PermissionService;
import org.fream.permission.RoleService;
import org.fream.social.friend.FriendRelationServiceInterface;
import org.fream.user.UserEntity;
import org.fream.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Friends, chats with several people and comments through a real server, trying to get in where one should not
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class SocialEndToEndTest {

    @LocalServerPort int port;
    @Autowired UserRepository users;
    @Autowired RoleService roles;
    @Autowired PermissionService permissions;
    @Autowired JwtUtils jwt;
    @Autowired FriendRelationServiceInterface friends;
    @Autowired GameRepository games;
    @Autowired org.springframework.transaction.PlatformTransactionManager tx;

    /**
     * Friend request sets of a user, lazy collections: read inside a transaction
     */
    java.util.Set<UUID> incoming(P p) {
        return new org.springframework.transaction.support.TransactionTemplate(tx).execute(_ ->
                new java.util.HashSet<>(users.findById(p.id()).orElseThrow().getIncomingFriendRequest()));
    }

    /**
     * Outgoing friend requests
     * @param p: P user
     * @return Set of user ids
     */
    java.util.Set<UUID> outgoing(P p) {
        return new org.springframework.transaction.support.TransactionTemplate(tx).execute(_ ->
                new java.util.HashSet<>(users.findById(p.id()).orElseThrow().getOutgoingFriendRequest()));
    }

    final HttpClient http = HttpClient.newHttpClient();
    final ObjectMapper mapper = new ObjectMapper();

    /**
     * Logged in test user
     * @param id: UUID user id
     * @param token: String JWT
     */
    record P(UUID id, String token) {
    }

    /**
     * New user with personal grants
     * @param personal: Map<String, Grant> grants
     * @return P logged in
     */
    P user(Map<String, Grant> personal) {
        UserEntity u = new UserEntity();
        u.setUsername("s-" + UUID.randomUUID().toString().substring(0, 8));
        roles.assignDefaultRoles(u);
        u.getPersonalGrants().putAll(personal);
        u = users.save(u);
        permissions.invalidateAll();
        return new P(u.getId(), jwt.generateToken(u.getId(), u.getUsername(), jwt.getExpirationTime()));
    }

    /**
     * New user
     * @return P logged in
     */
    P user() {
        return user(Map.of());
    }

    /**
     * Request as a user
     * @param method: String HTTP method
     * @param path: String path
     * @param p: P user
     * @param json: String body, null for none
     * @return HttpResponse answer
     */
    HttpResponse<String> send(String method, String path, P p, String json) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json))
                .header("Authorization", "Bearer " + p.token());
        if (json != null) b.header("Content-Type", "application/json");
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    /**
     * multipart/form-data with text fields and an optional file
     */
    HttpResponse<String> multipart(String path, P p, Map<String, String> fields, byte[] file) throws Exception {
        String boundary = "----fream" + UUID.randomUUID();
        StringBuilder sb = new StringBuilder();
        fields.forEach((k, v) -> sb.append("--").append(boundary).append("\r\nContent-Disposition: form-data; name=\"").append(k)
                .append("\"\r\n\r\n").append(v).append("\r\n"));
        byte[] head = sb.toString().getBytes(StandardCharsets.UTF_8);
        byte[] fileHead = file == null ? new byte[0] : ("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.png\"\r\n"
                + "Content-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] tail = ((file == null ? "" : "\r\n") + "--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] body = new byte[head.length + fileHead.length + (file == null ? 0 : file.length) + tail.length];
        int o = 0;
        System.arraycopy(head, 0, body, o, head.length); o += head.length;
        System.arraycopy(fileHead, 0, body, o, fileHead.length); o += fileHead.length;
        if (file != null) { System.arraycopy(file, 0, body, o, file.length); o += file.length; }
        System.arraycopy(tail, 0, body, o, tail.length);
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + p.token())
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    /**
     * Two users are friends
     * @param a: P user
     * @param b: P other user
     * @return boolean true if friends
     */
    boolean areFriends(P a, P b) {
        return friends.findAllWithUserInRelation(a.id()).stream()
                .anyMatch(r -> r.getUser1UUID().equals(b.id()) || r.getUser2UUID().equals(b.id()));
    }


    /**
     * Friend requests accept decline cross and remove
     */
    @Test
    void friendRequestsAcceptDeclineCrossAndRemove() throws Exception {
        P a = user(), b = user(), c = user();
        assertEquals(200, send("POST", "/api/profile/FriendRequest/send?friendUUID=" + b.id(), a, null).statusCode());
        assertTrue(incoming(b).contains(a.id()));
        assertEquals(200, send("POST", "/api/profile/FriendRequest/accept?friendUUID=" + a.id(), b, null).statusCode());
        assertTrue(areFriends(a, b));
        assertFalse(incoming(b).contains(a.id()), "request gone");

        // both ask each other: the second request accepts the first
        assertEquals(200, send("POST", "/api/profile/FriendRequest/send?friendUUID=" + a.id(), c, null).statusCode());
        assertEquals(200, send("POST", "/api/profile/FriendRequest/send?friendUUID=" + c.id(), a, null).statusCode());
        assertTrue(areFriends(a, c));

        // declined: no friendship, no request
        P d = user();
        send("POST", "/api/profile/FriendRequest/send?friendUUID=" + b.id(), d, null);
        assertEquals(200, send("POST", "/api/profile/FriendRequest/decline?friendUUID=" + d.id(), b, null).statusCode());
        assertFalse(areFriends(b, d));
        assertFalse(outgoing(d).contains(b.id()));

        // nonsense
        assertEquals(400, send("POST", "/api/profile/FriendRequest/send?friendUUID=" + a.id(), a, null).statusCode(), "self");
        assertEquals(404, send("POST", "/api/profile/FriendRequest/send?friendUUID=" + UUID.randomUUID(), a, null).statusCode());
        assertEquals(404, send("POST", "/api/profile/FriendRequest/accept?friendUUID=" + d.id(), b, null).statusCode(), "no pending request");
        assertEquals(400, send("POST", "/api/profile/FriendRequest/maybe?friendUUID=" + d.id(), b, null).statusCode());

        // remove, then again
        assertEquals(200, send("POST", "/api/profile/friend/remove?friendsUUID=" + b.id(), a, null).statusCode());
        assertFalse(areFriends(a, b));
        assertEquals(404, send("POST", "/api/profile/friend/remove?friendsUUID=" + b.id(), a, null).statusCode());
    }

    /**
     * A request to someone who is already a friend creates no duplicate friendship
     */
    @Test
    void aRequestToSomeoneWhoIsAlreadyAFriendCreatesNoDuplicateFriendship() throws Exception {
        P a = user(), b = user();
        send("POST", "/api/profile/FriendRequest/send?friendUUID=" + b.id(), a, null);
        send("POST", "/api/profile/FriendRequest/accept?friendUUID=" + a.id(), b, null);
        assertEquals(409, send("POST", "/api/profile/FriendRequest/send?friendUUID=" + b.id(), a, null).statusCode(), "already friends");
        assertEquals(409, send("POST", "/api/profile/FriendRequest/send?friendUUID=" + a.id(), b, null).statusCode());
        assertFalse(incoming(b).contains(a.id()), "no pending request between friends");
        long relations = friends.findAllWithUserInRelation(a.id()).stream()
                .filter(r -> r.getUser1UUID().equals(b.id()) || r.getUser2UUID().equals(b.id())).count();
        assertEquals(1, relations, "one friendship, not two");
    }


    /**
     * Creates a chat
     * @param creator: P user
     * @param others: P array members
     * @return UUID chat id
     */
    UUID chat(P creator, P... others) throws Exception {
        StringBuilder q = new StringBuilder();
        for (P o : others) q.append(q.isEmpty() ? "?" : "&").append("targetUserId=").append(o.id());
        HttpResponse<String> r = send("POST", "/api/messaging/chat/create" + q, creator, null);
        assertEquals(200, r.statusCode(), r.body());
        return UUID.fromString(r.body().replace("\"", "").trim());
    }

    /**
     * Group chat of four stays among its members
     */
    @Test
    void groupChatOfFourStaysAmongItsMembers() throws Exception {
        P a = user(), b = user(), c = user(), d = user(), stranger = user();
        UUID direct = chat(a, b);
        assertEquals(direct, chat(a, b), "the same two people: the same chat");
        assertEquals(direct, chat(b, a));

        UUID group = chat(a, b, c, d);
        for (P p : List.of(a, b, c, d)) {
            assertTrue(send("GET", "/api/messaging/chat", p, null).body().contains(group.toString()), "listed for every member");
        }
        assertFalse(send("GET", "/api/messaging/chat", stranger, null).body().contains(group.toString()));

        assertEquals(200, multipart("/api/messaging/send", b, Map.of("chatId", group.toString(), "content", "hello all"), null).statusCode());
        assertTrue(send("GET", "/api/messaging/chat/" + group + "/messages", d, null).body().contains("hello all"));
        assertEquals(400, multipart("/api/messaging/send", b, Map.of("chatId", group.toString(), "content", "   "), null).statusCode());

        // strangers: no reading, no writing
        assertEquals(403, send("GET", "/api/messaging/chat/" + group + "/messages", stranger, null).statusCode());
        assertEquals(403, multipart("/api/messaging/send", stranger, Map.of("chatId", group.toString(), "content", "spam"), null).statusCode());

        // c leaves: c reads nothing any more, the others go on
        assertEquals(200, send("DELETE", "/api/messaging/chat/" + group + "/leave", c, null).statusCode());
        assertEquals(403, send("GET", "/api/messaging/chat/" + group + "/messages", c, null).statusCode());
        assertEquals(200, multipart("/api/messaging/send", d, Map.of("chatId", group.toString(), "content", "bye c"), null).statusCode());
        assertTrue(send("GET", "/api/messaging/chat/" + group + "/messages", a, null).body().contains("bye c"));
    }

    /**
     * Strangers cannot write into a chat by leaving it
     */
    @Test
    void strangersCannotWriteIntoAChatByLeavingIt() throws Exception {
        P a = user(), b = user(), c = user(), stranger = user();
        UUID group = chat(a, b, c);
        String before = send("GET", "/api/messaging/chat/" + group + "/messages", a, null).body();
        assertEquals(404, send("DELETE", "/api/messaging/chat/" + group + "/leave", stranger, null).statusCode());
        String after = send("GET", "/api/messaging/chat/" + group + "/messages", a, null).body();
        assertEquals(before, after, "no 'user left' notice from someone who was never in the chat");
    }

    /**
     * Attachments follow the right and the limit
     */
    @Test
    void attachmentsFollowTheRightAndTheLimit() throws Exception {
        P a = user(), b = user();
        UUID direct = chat(a, b);
        byte[] png = new byte[2 * 1024 * 1024];
        P small = user(Map.of());
        UserEntity u = users.findById(small.id()).orElseThrow();
        u.getPersonalLimits().put("chat.attachment_mb", 1L);
        users.save(u);
        permissions.invalidateAll();
        UUID withSmall = chat(small, b);
        assertEquals(413, multipart("/api/messaging/send", small, Map.of("chatId", withSmall.toString()), png).statusCode(), "over his 1 MB");

        P noFiles = user(Map.of("chat.attachments", Grant.DENY));
        UUID withNoFiles = chat(noFiles, b);
        HttpResponse<String> denied = multipart("/api/messaging/send", noFiles, Map.of("chatId", withNoFiles.toString()), new byte[10]);
        assertEquals(403, denied.statusCode());
        assertTrue(denied.body().contains("chat.attachments"), denied.body());
        assertEquals(200, multipart("/api/messaging/send", noFiles, Map.of("chatId", withNoFiles.toString(), "content", "text is fine"), null).statusCode());
        assertTrue(direct != null);
    }


    /**
     * Comments on an object
     * @param viewer: P user asking
     * @param target: UUID object id
     * @return JsonNode comment list
     */
    JsonNode comments(P viewer, UUID target) throws Exception {
        return mapper.readTree(send("GET", "/api/comment/get?commentableObjectUUID=" + target, viewer, null).body());
    }

    /**
     * Comments on profiles and games with the right people deleting
     */
    @Test
    void commentsOnProfilesAndGamesWithTheRightPeopleDeleting() throws Exception {
        P owner = user(), writer = user(), stranger = user();
        P moderator = user(Map.of("moderation.comments.delete", Grant.ALLOW));
        String body = "{\"commentableObjectUUID\":\"" + owner.id() + "\",\"commentText\":\"nice profile\"}";
        assertEquals(200, send("POST", "/api/comment/write", writer, body).statusCode());
        assertEquals(200, send("POST", "/api/comment/write", writer, body.replace("nice profile", "second")).statusCode());

        JsonNode asOwner = comments(owner, owner.id());
        assertEquals(2, asOwner.size());
        asOwner.forEach(c -> assertTrue(c.get("deleteAble").asBoolean(), "the profile owner may delete"));
        comments(stranger, owner.id()).forEach(c -> assertFalse(c.get("deleteAble").asBoolean()));
        comments(writer, owner.id()).forEach(c -> assertTrue(c.get("deleteAble").asBoolean()));
        comments(moderator, owner.id()).forEach(c -> assertTrue(c.get("deleteAble").asBoolean()));

        String first = asOwner.get(0).get("commentUUID").asText();
        String second = asOwner.get(1).get("commentUUID").asText();
        assertEquals(403, send("DELETE", "/api/comment/delete?commentUUID=" + first, stranger, null).statusCode());
        assertEquals(200, send("DELETE", "/api/comment/delete?commentUUID=" + first, owner, null).statusCode());
        assertEquals(200, send("DELETE", "/api/comment/delete?commentUUID=" + second, moderator, null).statusCode());
        assertEquals(404, send("DELETE", "/api/comment/delete?commentUUID=" + second, owner, null).statusCode());
        assertEquals(0, comments(owner, owner.id()).size());

        // on a game, and on things that do not exist
        GameEntity game = new GameEntity();
        game.setTitle("commented");
        game.setFolderName("f");
        game = games.save(game);
        assertEquals(200, send("POST", "/api/comment/write", writer,
                "{\"commentableObjectUUID\":\"" + game.getId() + "\",\"commentText\":\"good game\"}").statusCode());
        assertEquals(1, comments(stranger, game.getId()).size());
        assertEquals(404, send("POST", "/api/comment/write", writer,
                "{\"commentableObjectUUID\":\"" + UUID.randomUUID() + "\",\"commentText\":\"void\"}").statusCode());
        P mute = user(Map.of("comment.write", Grant.DENY));
        assertEquals(403, send("POST", "/api/comment/write", mute, body).statusCode());
    }
}
