package org.fream.plugin.launch;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.fream.FreamApplication;
import org.fream.permission.Grant;
import org.fream.permission.PermissionService;
import org.fream.plugin.PluginRegistry;
import org.fream.plugin.PluginSignature;
import org.fream.plugin.PluginState;
import org.fream.testsupport.TestLogin;
import org.fream.user.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ConfigurableApplicationContext;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Client parts with a real server: client-only jars, the list for clients, the zip, consents and user settings
 */
class ClientPluginEndToEndTest {

    @TempDir
    Path tmp;

    private PluginDirectory dir;
    private KeyPair keys;
    private ConfigurableApplicationContext context;
    private ClassLoader originalLoader;
    private final ObjectMapper mapper = new ObjectMapper();

    /**
     * Setup before each test
     */
    @BeforeEach
    void setUp() throws Exception {
        originalLoader = Thread.currentThread().getContextClassLoader();
        dir = new PluginDirectory(tmp.resolve("plugins"));
        dir.create();
        keys = PluginSignature.generateKeyPair();
        Files.writeString(dir.trustedKeys().resolve("author.pub"), PluginSignature.encode(keys.getPublic()));
    }

    /**
     * Cleanup after each test
     */
    @AfterEach
    void tearDown() {
        if (context != null) context.close();
        Thread.currentThread().setContextClassLoader(originalLoader);
    }

    /**
     * Helper Method: Unsigned client only jar
     * @param id: String plugin id
     * @param clientManifest: String client manifest
     * @param files: String array client files
     * @return Path jar
     */
    private Path clientOnlyUnsigned(String id, String clientManifest, String... files) throws Exception {
        PluginJarBuilder b = new PluginJarBuilder(tmp)
                .resource("fream-plugin.properties", "id=" + id + "\nname=" + id + "\nversion=1.0.0\nrequiredApi=>=0.1.0\ntype=client\n")
                .resource("fream-client/plugin.json", clientManifest);
        for (String f : files) b.resource("fream-client/" + f, "export function activate(fream) {}");
        return b.build(dir.staging().resolve(id + ".jar"));
    }

    /**
     * UI plugins run when signed by a trusted key or confirmed by the admin
     */
    @Test
    void uiPluginsRunWhenSignedByATrustedKeyOrConfirmedByTheAdmin() throws Exception {
        String ui = "{\"level\":\"ui\",\"script\":\"ui.js\"}";
        // trusted
        PluginSignature.sign(clientOnlyUnsigned("trusted-ui", ui, "ui.js"), keys.getPrivate(), keys.getPublic());
        // unsigned but confirmed by the admin: the admin decides
        clientOnlyUnsigned("confirmed-ui", ui, "ui.js");
        PluginLauncher.accept(dir, "confirmed-ui", true, org.fream.plugin.SemVer.parse(org.fream.plugin.PluginApi.VERSION),
                java.util.Optional.empty());
        // signed with a key nobody trusts, confirmed
        KeyPair stranger = PluginSignature.generateKeyPair();
        PluginSignature.sign(clientOnlyUnsigned("stranger-ui", ui, "ui.js"), stranger.getPrivate(), stranger.getPublic());
        PluginLauncher.accept(dir, "stranger-ui", true, org.fream.plugin.SemVer.parse(org.fream.plugin.PluginApi.VERSION),
                java.util.Optional.empty());
        // a sandbox plugin needs no signature once confirmed
        clientOnlyUnsigned("calm", "{\"level\":\"sandbox\",\"pages\":{\"page\":\"p.html\"}}", "p.html");
        PluginLauncher.accept(dir, "calm", true, org.fream.plugin.SemVer.parse(org.fream.plugin.PluginApi.VERSION),
                java.util.Optional.empty());
        start();

        PluginRegistry registry = context.getBean(PluginRegistry.class);
        assertEquals(PluginState.ENABLED, registry.find("trusted-ui").orElseThrow().state(), String.valueOf(registry.find("trusted-ui")));
        assertEquals(PluginState.ENABLED, registry.find("calm").orElseThrow().state(), String.valueOf(registry.find("calm")));
        for (String id : new String[]{"confirmed-ui", "stranger-ui"}) {
            assertEquals(PluginState.ENABLED, registry.find(id).orElseThrow().state(), id + " " + registry.find(id));
        }
        TestLogin.Login user = TestLogin.newUser(context);
        assertEquals("ui.js", listed(user, "trusted-ui").get("client").get("script").asText());
        assertEquals("ui.js", listed(user, "confirmed-ui").get("client").get("script").asText());
    }

    /**
     * Native plugins load when confirmed ship checksums and can always be declined
     */
    @Test
    void nativePluginsLoadWhenConfirmedShipChecksumsAndCanAlwaysBeDeclined() throws Exception {
        String manifest = "{\"level\":\"native\",\"script\":\"ui.js\",\"native\":{\"linux-x86_64\":\"helper\"}}";
        PluginJarBuilder trusted = new PluginJarBuilder(tmp)
                .resource("fream-plugin.properties", "id=helper\nname=helper\nversion=1.0.0\nrequiredApi=>=0.1.0\ntype=client\nclientRequired=true\n")
                .resource("fream-client/plugin.json", manifest)
                .resource("fream-client/ui.js", "export function activate(fream) {}")
                .resource("fream-client/helper", "#!/bin/sh\necho hi\n");
        PluginSignature.sign(trusted.build(dir.staging().resolve("helper.jar")), keys.getPrivate(), keys.getPublic());
        clientOnlyUnsigned("unsigned-helper", manifest, "ui.js", "helper");
        PluginLauncher.accept(dir, "unsigned-helper", true, org.fream.plugin.SemVer.parse(org.fream.plugin.PluginApi.VERSION),
                java.util.Optional.empty());
        start();

        PluginRegistry registry = context.getBean(PluginRegistry.class);
        assertEquals(PluginState.ENABLED, registry.find("helper").orElseThrow().state(), String.valueOf(registry.find("helper")));
        assertEquals(PluginState.ENABLED, registry.find("unsigned-helper").orElseThrow().state(), "confirmed by the admin");

        TestLogin.Login user = TestLogin.newUser(context);
        JsonNode client = listed(user, "helper").get("client");
        assertEquals("helper", client.get("native").get("linux-x86_64").asText());
        String expected = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest("#!/bin/sh\necho hi\n".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertEquals(expected, client.get("nativeSha256").get("linux-x86_64").asText());

        // required, but an own program: the user may say no
        String key = listed(user, "helper").get("versionKey").asText();
        assertEquals(200, send("PUT", "/api/user/plugin-consents/helper", user, "{\"versionKey\":\"" + key + "\",\"accepted\":false}").statusCode());
    }

    /**
     * Helper Method: Stages a client only jar
     * @param id: String plugin id
     * @param required: boolean required by the server
     * @param clientManifest: String client manifest
     * @param files: String array client files
     */
    private void clientOnly(String id, boolean required, String clientManifest, String... files) throws Exception {
        PluginJarBuilder b = new PluginJarBuilder(tmp)
                .resource("fream-plugin.properties", "id=" + id + "\nname=" + id + "\nversion=1.0.0\nrequiredApi=>=0.1.0\n"
                        + "type=client\nclientRequired=" + required + "\n")
                .resource("fream-client/plugin.json", clientManifest);
        for (String f : files) b.resource("fream-client/" + f, "<p>" + f + "</p>");
        Path jar = b.build(dir.staging().resolve(id + ".jar"));
        PluginSignature.sign(jar, keys.getPrivate(), keys.getPublic());
    }

    /**
     * Helper Method: Starts the server
     */
    private void start() {
        context = FreamApplication.start(new String[]{
                "--server.port=0",
                "--spring.datasource.url=jdbc:h2:mem:client-" + java.util.UUID.randomUUID() + ";DB_CLOSE_DELAY=-1",
                "--app.jwt.secret-file=" + tmp.resolve("jwt.secret"),
                "--spring.main.banner-mode=off",
        }, dir);
    }

    /**
     * Helper Method: Request to the started server
     * @param method: String HTTP method
     * @param path: String path
     * @param login: Login user, null for none
     * @param json: String body, null for none
     * @return HttpResponse answer
     */
    private HttpResponse<byte[]> send(String method, String path, TestLogin.Login login, String json) throws Exception {
        String port = context.getEnvironment().getProperty("local.server.port");
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json))
                .header("Authorization", login.header());
        if (json != null) b.header("Content-Type", "application/json");
        return HttpClient.newHttpClient().send(b.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    /**
     * Helper Method: Body as JSON
     * @param r: HttpResponse<byte[]> answer
     * @return JsonNode parsed body
     */
    private JsonNode json(HttpResponse<byte[]> r) throws Exception {
        return mapper.readTree(r.body());
    }

    /**
     * Helper Method: Client plugin entry of a user
     * @param login: Login user
     * @param id: String plugin id
     * @return JsonNode entry
     */
    private JsonNode listed(TestLogin.Login login, String id) throws Exception {
        for (JsonNode p : json(send("GET", "/api/plugins", login, null))) {
            if (p.get("id").asText().equals(id)) return p;
        }
        return null;
    }

    /**
     * A client only jar runs without server code and is delivered as zip
     */
    @Test
    void aClientOnlyJarRunsWithoutServerCodeAndIsDeliveredAsZip() throws Exception {
        clientOnly("skin", false, "{\"level\":\"theme\",\"title\":{\"en\":\"Skin\"},\"theme\":\"skin.css\",\"pages\":{\"settings\":\"s.html\"}}",
                "skin.css", "s.html", "img/logo.svg");
        start();
        PluginRegistry registry = context.getBean(PluginRegistry.class);
        assertEquals(PluginState.ENABLED, registry.find("skin").orElseThrow().state(), String.valueOf(registry.find("skin")));
        assertTrue(registry.isClientOnly("skin"));

        TestLogin.Login user = TestLogin.newUser(context);
        JsonNode p = listed(user, "skin");
        assertEquals("theme", p.get("client").get("level").asText());
        assertEquals("skin.css", p.get("client").get("theme").asText());
        assertEquals(64, p.get("versionKey").asText().length(), "the jar's checksum");
        assertFalse(p.get("clientRequired").asBoolean());

        HttpResponse<byte[]> zip = send("GET", "/api/plugins/skin/client.zip", user, null);
        assertEquals(200, zip.statusCode());
        assertEquals(String.valueOf(zip.body().length), zip.headers().firstValue("Content-Length").orElse(""));
        List<String> names = new ArrayList<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip.body()))) {
            for (ZipEntry e; (e = in.getNextEntry()) != null; ) names.add(e.getName());
        }
        assertEquals(List.of("img/logo.svg", "plugin.json", "s.html", "skin.css"), names, "only the client folder");
        assertTrue(java.util.Arrays.equals(zip.body(), send("GET", "/api/plugins/skin/client.zip", user, null).body()),
                "same bytes every time");
    }

    /**
     * Consents are for exactly one version and required plugins cannot be declined
     */
    @Test
    void consentsAreForExactlyOneVersionAndRequiredPluginsCannotBeDeclined() throws Exception {
        clientOnly("free", false, "{\"level\":\"sandbox\",\"pages\":{\"page\":\"p.html\"}}", "p.html");
        clientOnly("must", true, "{\"level\":\"sandbox\",\"pages\":{\"background\":\"b.html\"}}", "b.html");
        start();
        TestLogin.Login user = TestLogin.newUser(context);
        String freeKey = listed(user, "free").get("versionKey").asText();
        String mustKey = listed(user, "must").get("versionKey").asText();

        assertEquals(409, send("PUT", "/api/user/plugin-consents/free", user, "{\"versionKey\":\"old\",\"accepted\":true}").statusCode());
        assertEquals(400, send("PUT", "/api/user/plugin-consents/free", user, "{\"accepted\":true}").statusCode());
        assertEquals(404, send("PUT", "/api/user/plugin-consents/nothing", user, "{\"versionKey\":\"x\",\"accepted\":true}").statusCode());
        assertEquals(200, send("PUT", "/api/user/plugin-consents/free", user, "{\"versionKey\":\"" + freeKey + "\",\"accepted\":false}").statusCode());
        assertEquals(200, send("PUT", "/api/user/plugin-consents/free", user, "{\"versionKey\":\"" + freeKey + "\",\"accepted\":true}").statusCode());
        HttpResponse<byte[]> declineRequired = send("PUT", "/api/user/plugin-consents/must", user, "{\"versionKey\":\"" + mustKey + "\",\"accepted\":false}");
        assertEquals(409, declineRequired.statusCode());
        assertEquals("PLUGIN_REQUIRED", json(declineRequired).get("error").asText());
        assertEquals(200, send("PUT", "/api/user/plugin-consents/must", user, "{\"versionKey\":\"" + mustKey + "\",\"accepted\":true}").statusCode());

        JsonNode mine = json(send("GET", "/api/user/plugin-consents", user, null));
        assertTrue(mine.get("free").get("accepted").asBoolean());
        assertEquals(freeKey, mine.get("free").get("versionKey").asText());
        assertEquals(2, mine.size(), "one answer per plugin (updated, not added)");
        assertEquals(0, json(send("GET", "/api/user/plugin-consents", TestLogin.newUser(context), null)).size(), "per user");
    }

    /**
     * Settings per user are a validated JSON object
     */
    @Test
    void settingsPerUserAreAValidatedJsonObject() throws Exception {
        clientOnly("prefs", false, "{\"level\":\"sandbox\",\"pages\":{\"settings\":\"s.html\"}}", "s.html");
        start();
        TestLogin.Login user = TestLogin.newUser(context);
        assertEquals("{}", new String(send("GET", "/api/user/plugin-settings/prefs", user, null).body()));
        assertEquals(400, send("PUT", "/api/user/plugin-settings/prefs", user, "[1,2]").statusCode());
        assertEquals(400, send("PUT", "/api/user/plugin-settings/prefs", user, "{ not json").statusCode());
        assertEquals(400, send("PUT", "/api/user/plugin-settings/prefs", user, "{nope").statusCode());
        assertEquals(413, send("PUT", "/api/user/plugin-settings/prefs", user,
                "{\"x\":\"" + "a".repeat(64 * 1024) + "\"}").statusCode());
        assertEquals(404, send("PUT", "/api/user/plugin-settings/unknown", user, "{}").statusCode());
        assertEquals(200, send("PUT", "/api/user/plugin-settings/prefs", user, "{\"server\":\"http://jellyfin\"}").statusCode());
        assertEquals(200, send("PUT", "/api/user/plugin-settings/prefs", user, "{\"server\":\"http://other\"}").statusCode());
        assertEquals("{\"server\":\"http://other\"}", new String(send("GET", "/api/user/plugin-settings/prefs", user, null).body()));
        assertEquals("{}", new String(send("GET", "/api/user/plugin-settings/prefs", TestLogin.newUser(context), null).body()));
    }

    /**
     * Without the use right or when switched off the plugin is invisible
     */
    @Test
    void withoutTheUseRightOrWhenSwitchedOffThePluginIsInvisible() throws Exception {
        clientOnly("secret", false, "{\"level\":\"sandbox\",\"pages\":{\"page\":\"p.html\"}}", "p.html");
        start();
        TestLogin.Login user = TestLogin.newUser(context);
        var users = context.getBean(UserRepository.class);
        var entity = users.findById(user.userId()).orElseThrow();
        entity.getPersonalGrants().put("plugin.secret.use", Grant.DENY);
        users.save(entity);
        context.getBean(PermissionService.class).invalidateAll();

        assertEquals(null, listed(user, "secret"));
        assertEquals(404, send("GET", "/api/plugins/secret/client.zip", user, null).statusCode());
        assertEquals(404, send("GET", "/api/user/plugin-settings/secret", user, null).statusCode());

        TestLogin.Login other = TestLogin.newUser(context);
        assertEquals(200, send("GET", "/api/plugins/secret/client.zip", other, null).statusCode());
        context.getBean(PluginRegistry.class).setEnabled("secret", false);
        assertEquals(404, send("GET", "/api/plugins/secret/client.zip", other, null).statusCode());
        assertEquals(null, listed(other, "secret"));
    }

    /**
     * A client only jar with a broken client part is rejected
     */
    @Test
    void aClientOnlyJarWithABrokenClientPartIsRejected() throws Exception {
        clientOnly("broken", false, "{\"level\":\"god\",\"pages\":{\"page\":\"p.html\"}}", "p.html");
        clientOnly("hollow", false, "{\"level\":\"sandbox\",\"pages\":{\"page\":\"missing.html\"}}");
        start();
        var broken = context.getBean(PluginRegistry.class).find("broken").orElseThrow();
        assertEquals(PluginState.REJECTED, broken.state());
        assertTrue(broken.problems().stream().anyMatch(p -> p.contains("level must be")), broken.problems().toString());
        var hollow = context.getBean(PluginRegistry.class).find("hollow").orElseThrow();
        assertEquals(PluginState.REJECTED, hollow.state());
        assertTrue(hollow.problems().stream().anyMatch(p -> p.contains("missing")), hollow.problems().toString());
    }
}
