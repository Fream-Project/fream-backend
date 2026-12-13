package org.fream.permission;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.fream.authentication.AuthController;
import org.fream.authentication.JwtUtils;
import org.fream.gamemanagement.database.game.GameEntity;
import org.fream.gamemanagement.database.game.GameRepository;
import org.fream.gamemanagement.database.tag.TagEntity;
import org.fream.gamemanagement.database.tag.TagRepository;
import org.fream.settings.SettingsServiceInterface;
import org.fream.user.UserEntity;
import org.fream.user.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;

import static org.fream.permission.CorePermissions.*;
import static org.fream.permission.Grant.ALLOW;
import static org.fream.permission.Grant.DENY;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Rights through a real server with real tokens: a token stays valid, but what it may do is decided at every
 * request, locks, removed roles, deleted users apply at once
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PermissionHttpTest {

    @LocalServerPort int port;
    @Autowired RoleRepository roles;
    @Autowired UserRepository users;
    @Autowired PermissionService permissions;
    @Autowired RoleService roleService;
    @Autowired JwtUtils jwt;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired SettingsServiceInterface settings;
    @Autowired TagRepository tags;
    @Autowired GameRepository games;

    final HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
    final ObjectMapper mapper = new ObjectMapper();
    PermissionTestSupport t;

    /**
     * Setup before each test
     */
    @BeforeEach
    void setUp() {
        t = new PermissionTestSupport(roles, users, permissions);
        settings.updateSettingValue(AuthController.REGISTRATION_ENABLED, "true");
    }

    /**
     * Cleanup after each test
     */
    @AfterEach
    void reset() {
        settings.updateSettingValue(AuthController.REGISTRATION_ENABLED, "true");
    }

    /**
     * Helper Method: Request to the real server
     * @param method: String HTTP method
     * @param path: String path
     * @param token: String JWT, null for none
     * @param json: String body, null for none
     * @return HttpResponse answer
     */
    HttpResponse<String> send(String method, String path, String token, String json) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json));
        if (json != null) b.header("Content-Type", "application/json");
        if (token != null) b.header("Authorization", "Bearer " + token);
        return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    /**
     * Helper Method: JWT of a user
     * @param u: UserEntity user
     * @return String token
     */
    String token(UserEntity u) {
        return jwt.generateToken(u.getId(), u.getUsername(), jwt.getExpirationTime());
    }

    /**
     * Helper Method: Body as JSON
     * @param r: HttpResponse<String> answer
     * @return JsonNode parsed body
     */
    JsonNode json(HttpResponse<String> r) throws Exception {
        return mapper.readTree(r.body());
    }

    /**
     * Helper Method: Answer is an error with status and code
     * @param r: HttpResponse<String> answer
     * @param status: int expected status
     * @param code: String expected error code
     */
    void error(HttpResponse<String> r, int status, String code) throws Exception {
        assertEquals(status, r.statusCode(), r.body());
        assertEquals(code, json(r).get("error").asText(), r.body());
    }

    /**
     * Helper Method: Sets a password and saves the user
     * @param u: UserEntity user
     * @param password: String plain password
     * @return UserEntity saved user
     */
    UserEntity withPassword(UserEntity u, String password) {
        u.setEncPassword(passwordEncoder.encode(password));
        return users.save(u);
    }


    /**
     * A locked user is refused at once although his token is still valid
     */
    @Test
    void aLockedUserIsRefusedAtOnceAlthoughHisTokenIsStillValid() throws Exception {
        UserEntity u = withPassword(t.user(t.userRole()), "pw-123456");
        String token = token(u);
        assertEquals(200, send("GET", "/api/user/permissions", token, null).statusCode());

        UserEntity admin = t.user(t.adminRole());
        assertEquals(200, send("POST", "/api/admin/users/" + u.getId() + "/lock?value=true", token(admin), null).statusCode());

        for (String path : new String[]{"/api/user/permissions", "/api/gm/games", "/api/messaging/chat", "/api/auth/validate"}) {
            HttpResponse<String> r = send("GET", path, token, null);
            error(r, 403, "ACCOUNT_LOCKED");
        }
        // login: the right password says "locked", a wrong one only "wrong", no hint for guessers
        String form = "{\"username\":\"" + u.getUsername() + "\",\"password\":\"pw-123456\"}";
        error(send("POST", "/api/auth/login", null, form), 403, "ACCOUNT_LOCKED");
        assertEquals(401, send("POST", "/api/auth/login", null, form.replace("pw-123456", "wrong")).statusCode());

        assertEquals(200, send("POST", "/api/admin/users/" + u.getId() + "/lock?value=false", token(admin), null).statusCode());
        assertEquals(200, send("GET", "/api/user/permissions", token, null).statusCode(), "the old token works again");
        assertEquals(200, send("POST", "/api/auth/login", null, form).statusCode());
    }

    /**
     * Taken rights are gone with the next request and the error names the right
     */
    @Test
    void takenRightsAreGoneWithTheNextRequestAndTheErrorNamesTheRight() throws Exception {
        RoleEntity downloader = t.role("dl", PermissionTestSupport.prio(), false, Map.of(GAME_DOWNLOAD, ALLOW), Map.of());
        UserEntity u = t.user(t.userRole(), downloader);
        String token = token(u);
        UUID game = UUID.randomUUID();
        assertEquals(404, send("GET", "/api/gm/game/download/" + game + "/manifest", token, null).statusCode(), "allowed, game missing");

        u.getRoleAssignments().removeIf(a -> a.roleId().equals(downloader.getId()));
        users.save(u);
        permissions.invalidateAll();
        HttpResponse<String> r = send("GET", "/api/gm/game/download/" + game + "/manifest", token, null);
        error(r, 403, "PERMISSION_DENIED");
        assertEquals(GAME_DOWNLOAD, json(r).get("permission").asText());
        assertEquals(403, json(r).get("status").asInt());
        assertTrue(json(r).get("message").asText().contains("Download games"), r.body());
    }

    /**
     * Tokens of deleted users and broken tokens do not work
     */
    @Test
    void tokensOfDeletedUsersAndBrokenTokensDoNotWork() throws Exception {
        UserEntity u = t.user(t.userRole());
        String token = token(u);
        users.delete(u);
        permissions.invalidateAll();
        assertEquals(401, send("GET", "/api/user/permissions", token, null).statusCode());
        // garbage or no token, not logged in, 401 or 403, never data
        // invalid token treated like none, an old token does not block public endpoints like the login
        for (String bad : new String[]{"garbage", null}) {
            HttpResponse<String> r = send("GET", "/api/user/permissions", bad, null);
            assertTrue(r.statusCode() == 401 || r.statusCode() == 403, r.statusCode() + " " + r.body());
            assertFalse(r.body().contains("\"limits\""), r.body());
        }
        assertEquals(401, send("POST", "/api/auth/login", "garbage", "{\"username\":\"nobody-here\",\"password\":\"x\"}").statusCode(),
                "the login itself still works with an old token in the header");
        // a token signed with another key
        String forged = io.jsonwebtoken.Jwts.builder().json(org.fream.authentication.JwtJson.SERIALIZER).subject(t.user(t.adminRole()).getId().toString())
                .signWith(io.jsonwebtoken.security.Keys.hmacShaKeyFor(new byte[64])).compact();
        assertEquals(401, send("GET", "/api/admin/roles", forged, null).statusCode());
    }

    /**
     * A user without any role cannot do anything
     */
    @Test
    void aUserWithoutAnyRoleCannotDoAnything() throws Exception {
        UserEntity nobody = withPassword(t.user(), "pw-123456");
        error(send("POST", "/api/auth/login", null, "{\"username\":\"" + nobody.getUsername() + "\",\"password\":\"pw-123456\"}"),
                403, "NO_ROLE");
        error(send("GET", "/api/gm/games", token(nobody), null), 403, "NO_ROLE");
        // a personal right to log in is enough to get in, and nothing more
        t.personal(nobody, Map.of(ACCOUNT_LOGIN, ALLOW), Map.of());
        assertEquals(200, send("GET", "/api/user/permissions", token(nobody), null).statusCode());
        assertEquals("{}", send("GET", "/api/gm/games", token(nobody), null).body(), "no catalog: only own games (none)");
    }

    /**
     * My permissions tell the client what to show
     */
    @Test
    void myPermissionsTellTheClientWhatToShow() throws Exception {
        UserEntity u = t.personal(t.user(t.userRole()), Map.of(CHAT_GIFS, DENY), Map.of(LIMIT_CHAT_ATTACHMENT_MB, 7L));
        JsonNode me = json(send("GET", "/api/user/permissions", token(u), null));
        assertFalse(me.get("admin").asBoolean());
        java.util.Set<String> keys = new java.util.HashSet<>();
        me.get("permissions").forEach(p -> keys.add(p.asText()));
        assertTrue(keys.contains(CHAT_USE));
        assertFalse(keys.contains(CHAT_GIFS));
        assertFalse(keys.contains(GAME_DOWNLOAD));
        assertEquals(7, me.get("limits").get(LIMIT_CHAT_ATTACHMENT_MB).asLong());

        JsonNode admin = json(send("GET", "/api/user/permissions", token(t.user(t.adminRole())), null));
        assertTrue(admin.get("admin").asBoolean());
        assertEquals(-1, admin.get("limits").get(LIMIT_CHAT_ATTACHMENT_MB).asLong());
    }


    /**
     * Registration can be switched off and new users get the default roles
     */
    @Test
    void registrationCanBeSwitchedOffAndNewUsersGetTheDefaultRoles() throws Exception {
        String name = "reg-" + UUID.randomUUID().toString().substring(0, 8);
        String form = "{\"username\":\"" + name + "\",\"password\":\"pw-123456\"}";
        assertTrue(json(send("GET", "/api/auth/exists?username=x", null, null)).get("registrationEnabled").asBoolean());

        settings.updateSettingValue(AuthController.REGISTRATION_ENABLED, "false");
        assertFalse(json(send("GET", "/api/auth/exists?username=x", null, null)).get("registrationEnabled").asBoolean());
        error(send("POST", "/api/auth/register", null, form), 403, "REGISTRATION_DISABLED");
        assertTrue(users.findByUsername(name).isEmpty());
        settings.updateSettingValue(AuthController.REGISTRATION_ENABLED, " FALSE ");
        error(send("POST", "/api/auth/register", null, form), 403, "REGISTRATION_DISABLED");

        settings.updateSettingValue(AuthController.REGISTRATION_ENABLED, "true");
        assertEquals(400, send("POST", "/api/auth/register", null, "{\"username\":\" \",\"password\":\"x\"}").statusCode());
        assertEquals(400, send("POST", "/api/auth/register", null, "{\"username\":\"abc\"}").statusCode());
        assertEquals(200, send("POST", "/api/auth/register", null, form).statusCode());
        UserEntity created = users.findByUsername(name).orElseThrow();
        assertTrue(created.getRoleAssignments().stream().anyMatch(a -> a.roleId().equals(t.userRole().getId())));
        assertEquals(200, send("POST", "/api/auth/login", null, form).statusCode());
    }

    /**
     * SSO accounts cannot log in with a password
     */
    @Test
    void ssoAccountsCannotLogInWithAPassword() throws Exception {
        UserEntity u = withPassword(t.user(t.userRole()), "pw-123456");
        u.setSsoAccount(true);
        users.save(u);
        assertEquals(401, send("POST", "/api/auth/login", null,
                "{\"username\":\"" + u.getUsername() + "\",\"password\":\"pw-123456\"}").statusCode());
        assertEquals(401, send("POST", "/api/auth/login", null, "{\"username\":\"" + u.getUsername() + "\"}").statusCode(),
                "a missing password is just wrong");
    }


    /**
     * Escalation attempts over HTTP are refused with a clear code
     */
    @Test
    void escalationAttemptsOverHttpAreRefusedWithAClearCode() throws Exception {
        int base = PermissionTestSupport.prio();
        RoleEntity managerRole = t.role("m", base + 10, false, Map.of(ACCOUNT_LOGIN, ALLOW, ADMIN_ROLES, ALLOW, ADMIN_PANEL, ALLOW), Map.of());
        RoleEntity low = t.role("l", base, false, Map.of(), Map.of());
        UserEntity manager = t.user(managerRole);
        String token = token(manager);

        error(send("PUT", "/api/admin/roles/" + managerRole.getId(), token, "{\"grants\":{\"admin.panel\":\"ALLOW\"}}"), 403, "ROLE_TOO_HIGH");
        error(send("PUT", "/api/admin/roles/" + low.getId(), token, "{\"grants\":{\"game.download\":\"ALLOW\"}}"), 403, "PERMISSION_DENIED");
        error(send("PUT", "/api/admin/users/" + manager.getId() + "/roles", token,
                "{\"roleIds\":[\"" + t.adminRole().getId() + "\"]}"), 403, "USER_TOO_HIGH");
        UserEntity lowUser = t.user(low);
        error(send("PUT", "/api/admin/users/" + lowUser.getId() + "/roles", token,
                "{\"roleIds\":[\"" + t.adminRole().getId() + "\"]}"), 403, "ROLE_TOO_HIGH");
        error(send("PUT", "/api/admin/users/" + lowUser.getId() + "/roles", token,
                "{\"roleIds\":[\"" + managerRole.getId() + "\"]}"), 403, "ROLE_TOO_HIGH");
        error(send("PUT", "/api/admin/users/" + manager.getId() + "/personal", token,
                "{\"grants\":{\"admin.settings.manage\":\"ALLOW\"}}"), 403, "USER_TOO_HIGH");
        error(send("PUT", "/api/admin/roles/" + low.getId(), token, "{\"grants\":{\"nope\":\"ALLOW\"}}"), 400, "INVALID");
        error(send("GET", "/api/settings/get", token, null), 403, "PERMISSION_DENIED");
        error(send("POST", "/api/admin/system/restart", token, null), 403, "PERMISSION_DENIED");

        // what he may: lower roles with his own rights
        assertEquals(200, send("PUT", "/api/admin/roles/" + low.getId(), token, "{\"grants\":{\"admin.panel\":\"DENY\"}}").statusCode());
        JsonNode list = json(send("GET", "/api/admin/roles", token, null));
        for (JsonNode r : list) {
            if (r.get("id").asText().equals(managerRole.getId().toString())) assertFalse(r.get("editable").asBoolean());
            if (r.get("id").asText().equals(low.getId().toString())) assertTrue(r.get("editable").asBoolean());
            if (r.get("adminRole").asBoolean()) assertFalse(r.get("assignable").asBoolean());
        }
    }

    /**
     * SSO managers cannot map groups to roles above them
     */
    @Test
    void ssoManagersCannotMapGroupsToRolesAboveThem() throws Exception {
        int base = PermissionTestSupport.prio();
        RoleEntity ssoRole = t.role("sso", base + 10, false, Map.of(ACCOUNT_LOGIN, ALLOW, ADMIN_SSO, ALLOW), Map.of());
        RoleEntity low = t.role("low", base, false, Map.of(), Map.of());
        String token = token(t.user(ssoRole));
        String provider = "{\"name\":\"idp-" + UUID.randomUUID().toString().substring(0, 6) + "\",\"openIdEndpoint\":\"https://x\","
                + "\"clientId\":\"c\",\"clientSecret\":\"s\",\"roleMappings\":[{\"group\":\"g\",\"roleId\":\"%s\"}]}";
        error(send("POST", "/api/sso/provider/create", token, provider.formatted(t.adminRole().getId())), 403, "ROLE_TOO_HIGH");
        error(send("POST", "/api/sso/provider/create", token, provider.formatted(ssoRole.getId())), 403, "ROLE_TOO_HIGH");
        HttpResponse<String> ok = send("POST", "/api/sso/provider/create", token, provider.formatted(low.getId()));
        assertEquals(200, ok.statusCode(), ok.body());
        String id = json(ok).get("id").asText();

        // an admin adds an admin mapping, the SSO manager may still edit the provider as long as he keeps it
        String admin = token(t.user(t.adminRole()));
        String both = "{\"roleMappings\":[{\"group\":\"g\",\"roleId\":\"" + low.getId() + "\"},{\"group\":\"a\",\"roleId\":\"" + t.adminRole().getId() + "\"}]}";
        assertEquals(200, send("POST", "/api/sso/provider/" + id + "/edit", admin, both).statusCode());
        assertEquals(200, send("POST", "/api/sso/provider/" + id + "/edit", token, both.replace("{\"roleMappings\"", "{\"clientId\":\"new\",\"roleMappings\"")).statusCode());
        error(send("POST", "/api/sso/provider/" + id + "/edit", token,
                "{\"roleMappings\":[{\"group\":\"g\",\"roleId\":\"" + low.getId() + "\"}]}"), 403, "ROLE_TOO_HIGH");
    }

    /**
     * Plugin managers may change plugin settings but no others
     */
    @Test
    void pluginManagersMayChangePluginSettingsButNoOthers() throws Exception {
        RoleEntity pluginRole = t.role("pm", PermissionTestSupport.prio(), false, Map.of(ACCOUNT_LOGIN, ALLOW, ADMIN_PLUGINS, ALLOW), Map.of());
        String token = token(t.user(pluginRole));
        error(send("POST", "/api/settings/set?key=registration_enabled&value=false", token, null), 403, "PERMISSION_DENIED");
        error(send("POST", "/api/settings/set?key=plugin.demo.enabled&value=false", token, null), 403, "PERMISSION_DENIED");
        // a plugin setting, unknown here: passes the right check, then 404
        assertEquals(404, send("POST", "/api/settings/set?key=plugin.demo.colour&value=red", token, null).statusCode());
        assertEquals("true", settings.getSettingValueByKeyOr(AuthController.REGISTRATION_ENABLED, "?"));
    }


    /**
     * Hidden games are missing everywhere
     */
    @Test
    void hiddenGamesAreMissingEverywhere() throws Exception {
        TagEntity tag = new TagEntity();
        tag.setName("FSK18-" + UUID.randomUUID().toString().substring(0, 6));
        tag = tags.save(tag);
        GameEntity game = new GameEntity();
        game.setTitle("adult-" + UUID.randomUUID());
        game.setFolderName("f");
        game.getTagIds().add(tag.getId());
        game = games.save(game);
        permissions.invalidateAll();

        RoleEntity kids = t.role("kids", t.aboveUser(), false,
                Map.of(CONTENT_TAG_PREFIX + tag.getId(), DENY, GAME_DOWNLOAD, ALLOW), Map.of());
        String child = token(t.user(t.userRole(), kids));
        String adult = token(t.user(t.userRole()));

        assertFalse(send("GET", "/api/gm/games", child, null).body().contains(game.getId().toString()));
        assertTrue(send("GET", "/api/gm/games", adult, null).body().contains(game.getId().toString()));
        assertEquals(404, send("GET", "/api/gm/game?gameUUID=" + game.getId(), child, null).statusCode());
        assertEquals(200, send("GET", "/api/gm/game?gameUUID=" + game.getId(), adult, null).statusCode());
        assertEquals(404, send("POST", "/api/gm/game/buy?gameUUID=" + game.getId(), child, null).statusCode());
        assertEquals(404, send("GET", "/api/gm/game/download/" + game.getId() + "/manifest", child, null).statusCode());
        assertEquals(404, send("GET", "/api/gm/game/download/" + game.getId() + "/chunk/a.bin", child, null).statusCode());
        assertEquals("[]", send("GET", "/api/comment/get?commentableObjectUUID=" + game.getId(), child, null).body());
        assertEquals(404, send("POST", "/api/comment/write", child,
                "{\"commentableObjectUUID\":\"" + game.getId() + "\",\"commentText\":\"hi\"}").statusCode());

        // owned before the tag was denied: not listed any more
        assertEquals(200, send("POST", "/api/gm/game/buy?gameUUID=" + game.getId(), adult, null).statusCode());
        assertTrue(send("GET", "/api/gm/games/owned", adult, null).body().contains(game.getId().toString()));
    }

    /**
     * Without the catalog right the game list has only the own games
     */
    @Test
    void withoutTheCatalogRightTheGameListHasOnlyTheOwnGames() throws Exception {
        GameEntity mine = new GameEntity();
        mine.setTitle("mine-" + UUID.randomUUID());
        mine.setFolderName("f");
        mine = games.save(mine);
        GameEntity other = new GameEntity();
        other.setTitle("other-" + UUID.randomUUID());
        other.setFolderName("f");
        other = games.save(other);
        UserEntity u = t.personal(t.user(t.userRole()), Map.of(STORE_VIEW, DENY), Map.of());
        String token = token(u);
        assertEquals(200, send("POST", "/api/gm/game/buy?gameUUID=" + mine.getId(), token, null).statusCode());
        String list = send("GET", "/api/gm/games", token, null).body();
        assertTrue(list.contains(mine.getId().toString()), "own game listed (library)");
        assertFalse(list.contains(other.getId().toString()), "no catalog");
        String all = send("GET", "/api/gm/games", token(t.user(t.userRole())), null).body();
        assertTrue(all.contains(other.getId().toString()) && all.contains(mine.getId().toString()), "with the right: everything");
    }

    /**
     * Tags are managed by game managers and deleting one cleans up
     */
    @Test
    void tagsAreManagedByGameManagersAndDeletingOneCleansUp() throws Exception {
        String admin = token(t.user(t.adminRole()));
        String normal = token(t.user(t.userRole()));
        error(send("POST", "/api/admin/tags", normal, "{\"name\":\"x\"}"), 403, "PERMISSION_DENIED");
        String name = "T-" + UUID.randomUUID().toString().substring(0, 6);
        HttpResponse<String> created = send("POST", "/api/admin/tags", admin, "{\"name\":\"  " + name + "  \"}");
        assertEquals(200, created.statusCode(), created.body());
        String id = json(created).get("id").asText();
        assertEquals(name, json(created).get("name").asText(), "trimmed");
        assertEquals(400, send("POST", "/api/admin/tags", admin, "{\"name\":\"" + name.toLowerCase() + "\"}").statusCode(), "duplicate");
        assertEquals(400, send("POST", "/api/admin/tags", admin, "{\"name\":\"\"}").statusCode());
        assertEquals(400, send("POST", "/api/admin/tags", admin, "{\"name\":\"" + "x".repeat(41) + "\"}").statusCode());
        assertTrue(send("GET", "/api/gm/tags", normal, null).body().contains(name));

        GameEntity game = new GameEntity();
        game.setTitle("tagged");
        game.setFolderName("f");
        game = games.save(game);
        assertEquals(400, send("PUT", "/api/admin/games/" + game.getId() + "/tags", admin, "[\"" + UUID.randomUUID() + "\"]").statusCode());
        assertEquals(404, send("PUT", "/api/admin/games/" + UUID.randomUUID() + "/tags", admin, "[]").statusCode());
        assertEquals(200, send("PUT", "/api/admin/games/" + game.getId() + "/tags", admin, "[\"" + id + "\", null]").statusCode());
        assertEquals(1, games.findById(game.getId()).orElseThrow().getTagIds().size());

        RoleEntity r = t.role("tagged", PermissionTestSupport.prio(), false, Map.of(CONTENT_TAG_PREFIX + id, DENY), Map.of());
        assertEquals(200, send("DELETE", "/api/admin/tags/" + id, admin, null).statusCode());
        assertTrue(games.findById(game.getId()).orElseThrow().getTagIds().isEmpty());
        assertFalse(roles.findById(r.getId()).orElseThrow().getGrants().containsKey(CONTENT_TAG_PREFIX + id));
        assertEquals(404, send("DELETE", "/api/admin/tags/" + id, admin, null).statusCode());
    }


    /**
     * Group chats attachments device commands and profiles follow their rights
     */
    @Test
    void groupChatsAttachmentsDeviceCommandsAndProfilesFollowTheirRights() throws Exception {
        RoleEntity limited = t.role("lim", t.aboveUser(), false,
                Map.of(CHAT_GROUP_CREATE, DENY, REMOTEPLAY_OWN, DENY, PROFILE_VIEW_OTHERS, DENY, PROFILE_MEDIA_FRAME, DENY),
                Map.of());
        UserEntity me = t.user(t.userRole(), limited);
        String token = token(me);
        UserEntity a = t.user(t.userRole());
        UserEntity b = t.user(t.userRole());

        assertEquals(200, send("POST", "/api/messaging/chat/create?targetUserId=" + a.getId(), token, null).statusCode(), "two people");
        error(send("POST", "/api/messaging/chat/create?targetUserId=" + a.getId() + "&targetUserId=" + b.getId(), token, null),
                403, "PERMISSION_DENIED");

        error(send("POST", "/api/devices/command", token, "{\"targetDeviceId\":\"d1\",\"type\":\"START_REMOTE_PLAY\"}"), 403, "PERMISSION_DENIED");
        error(send("POST", "/api/devices/command", token, "{\"targetDeviceId\":\"d1\",\"type\":\"DOWNLOAD_GAME\"}"), 403, "PERMISSION_DENIED");
        assertEquals(200, send("POST", "/api/devices/command", token, "{\"targetDeviceId\":\"d1\",\"type\":\"SAVE_CONFLICT\"}").statusCode());

        error(send("GET", "/api/profile/" + a.getId(), token, null), 403, "PERMISSION_DENIED");
        assertEquals(200, send("GET", "/api/profile/" + me.getId(), token, null).statusCode(), "the own profile");

        error(send("DELETE", "/api/user/profile-media/frame", token, null), 403, "PERMISSION_DENIED");

        // without profile.edit: no new name, but the own password can always be changed
        UserEntity noEdit = t.personal(t.user(t.userRole()), Map.of(PROFILE_EDIT, DENY), Map.of());
        error(send("POST", "/api/profile/me/edit/description?value=x", token(noEdit), null), 403, "PERMISSION_DENIED");
        assertEquals(200, send("POST", "/api/profile/me/edit/password?value=pw-999999", token(noEdit), null).statusCode());
        assertEquals(200, send("DELETE", "/api/user/profile-media/picture", token, null).statusCode());
    }
}
