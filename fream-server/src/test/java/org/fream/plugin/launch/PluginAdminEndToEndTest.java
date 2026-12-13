package org.fream.plugin.launch;

import org.fream.FreamApplication;
import org.fream.plugin.PluginMessenger;
import org.fream.plugin.PluginRegistry;
import org.fream.plugin.PluginSignature;
import org.fream.plugin.PluginState;
import org.fream.social.messaging.MessagingTrackerInterface;
import org.fream.social.messaging.RawMessage;
import org.fream.social.messaging.RawMessageServiceInterface;
import org.fream.social.messaging.systemmessage.SystemMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ConfigurableApplicationContext;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The plugin menu's backend with a real server: plugin files, restart, safe mode, uninstall, plugin messages
 */
class PluginAdminEndToEndTest {

    @TempDir
    Path tmp;

    private PluginDirectory dir;
    private KeyPair keys;
    private ClassLoader originalLoader;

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
        ConfigurableApplicationContext context = FreamApplication.currentContext();
        if (context != null) context.close();
        Thread.currentThread().setContextClassLoader(originalLoader);
    }

    /**
     * Helper Method: Starts the server
     * @return ConfigurableApplicationContext context
     */
    private ConfigurableApplicationContext start() {
        return FreamApplication.start(new String[]{
                "--server.port=0",
                "--spring.datasource.url=jdbc:h2:file:" + tmp.resolve("db/fream") + ";DB_CLOSE_ON_EXIT=FALSE",
                "--app.jwt.secret-file=" + tmp.resolve("jwt.secret"),
                "--spring.main.banner-mode=off",
        }, dir);
    }

    /**
     * Helper Method: Builds and stages a jar
     * @param builder: PluginJarBuilder jar builder
     * @param id: String plugin id
     */
    private void stage(PluginJarBuilder builder, String id) throws Exception {
        Path jar = builder.build(dir.staging().resolve(id + ".jar"));
        PluginSignature.sign(jar, keys.getPrivate(), keys.getPublic());
    }

    /**
     * Helper Method: Jar of a plugin with admin pages
     * @param id: String plugin id
     * @return PluginJarBuilder builder
     */
    private PluginJarBuilder uiPlugin(String id) {
        String pkg = "org.fream.plugins." + id.replace('-', '_');
        return new PluginJarBuilder(tmp).manifest(id, "1.0.0")
                .source(pkg + ".ThePlugin", """
                        package %s;
                        @org.springframework.stereotype.Component
                        public class ThePlugin implements org.fream.plugin.FreamPlugin {
                            private final org.fream.plugin.PluginDescriptor d = org.fream.plugin.PluginManifest
                                    .ofJarOf(ThePlugin.class).toDescriptorBuilder().configPage("index.html").clientBundle("plugin.json", false).build();
                            public org.fream.plugin.PluginDescriptor descriptor() { return d; }
                        }
                        """.formatted(pkg))
                .resource("fream-admin/index.html", "<h1>config of " + id + "</h1>")
                .resource("fream-admin/js/page.js", "console.log('page');")
                .resource("fream-client/app.js", "export const id = '" + id + "';")
                .resource("fream-client/plugin.json", "{\"level\":\"sandbox\",\"pages\":{\"page\":\"app.js\"}}")
                .resource("secret.txt", "not served");
    }

    /**
     * Helper Method: GET on a running server
     * @param context: ConfigurableApplicationContext server
     * @param path: String path
     * @return HttpResponse answer
     */
    private static HttpResponse<String> get(ConfigurableApplicationContext context, String path) throws Exception {
        String port = context.getEnvironment().getProperty("local.server.port");
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    /**
     * Helper Method: Waits for the restarted server
     * @param old: ConfigurableApplicationContext context before the restart
     * @return ConfigurableApplicationContext new context
     */
    private static ConfigurableApplicationContext waitForRestart(ConfigurableApplicationContext old) throws InterruptedException {
        for (int i = 0; i < 300; i++) {
            ConfigurableApplicationContext now = FreamApplication.currentContext();
            if (now != null && now != old && now.isActive()) return now;
            Thread.sleep(100);
        }
        throw new AssertionError("no restart within 30 s");
    }

    /**
     * Plugin files are served from its own jar only
     */
    @Test
    void pluginFilesAreServedFromItsOwnJarOnly() throws Exception {
        stage(uiPlugin("ui-demo"), "ui-demo");
        ConfigurableApplicationContext context = start();

        HttpResponse<String> page = get(context, "/api/plugins/ui-demo/admin/");
        assertEquals(200, page.statusCode());
        assertEquals("<h1>config of ui-demo</h1>", page.body());
        assertTrue(page.headers().firstValue("Content-Type").orElse("").startsWith("text/html"));
        assertEquals("nosniff", page.headers().firstValue("X-Content-Type-Options").orElse(""));
        assertEquals(200, get(context, "/api/plugins/ui-demo/admin/index.html").statusCode());
        assertTrue(get(context, "/api/plugins/ui-demo/admin/js/page.js").headers().firstValue("Content-Type").orElse("").startsWith("text/javascript"));
        assertEquals("export const id = 'ui-demo';", get(context, "/api/plugins/ui-demo/client/app.js").body());

        for (String evil : new String[]{"/api/plugins/ui-demo/admin/../secret.txt", "/api/plugins/ui-demo/admin/%2e%2e/secret.txt",
                "/api/plugins/ui-demo/admin/..%2fsecret.txt", "/api/plugins/ui-demo/admin/%2e%2e%2ffream-plugin.properties",
                "/api/plugins/ui-demo/client/..%5csecret.txt", "/api/plugins/ui-demo/admin/missing.html",
                "/api/plugins/ui-demo/admin/js/"}) {
            HttpResponse<String> r = get(context, evil);
            assertTrue(r.statusCode() >= 400, evil + " -> " + r.statusCode() + " " + r.body());
            assertFalse(r.body().contains("not served") || r.body().contains("id=ui-demo"), evil + " leaked: " + r.body());
        }

        context.getBean(PluginRegistry.class).setEnabled("ui-demo", false);
        assertEquals(404, get(context, "/api/plugins/ui-demo/admin/").statusCode(), "only while it runs");
    }

    /**
     * Restart takes over new plugins uninstalls and falls back to safe mode
     */
    @Test
    void restartTakesOverNewPluginsUninstallsAndFallsBackToSafeMode() throws Exception {
        ConfigurableApplicationContext first = start();
        assertTrue(first.getBean(PluginRegistry.class).findAll().isEmpty());

        // A plugin uploaded while running: there after the restart
        stage(uiPlugin("later"), "later");
        assertTrue(FreamApplication.restart(0));
        assertFalse(FreamApplication.restart(0), "only one restart at a time");
        ConfigurableApplicationContext second = waitForRestart(first);
        assertFalse(first.isActive());
        assertEquals(PluginState.ENABLED, second.getBean(PluginRegistry.class).find("later").orElseThrow().state());
        assertEquals(200, get(second, "/api/plugins/later/admin/").statusCode());

        // Uninstalled: gone after the next restart, its folder too
        PluginLauncher.markForRemoval(dir, "later", true);
        assertTrue(FreamApplication.restart(0));
        ConfigurableApplicationContext third = waitForRestart(second);
        assertTrue(third.getBean(PluginRegistry.class).find("later").isEmpty());
        assertFalse(Files.exists(dir.installed().resolve("later")));
        assertTrue(LaunchState.read(dir.stateFile()).pendingRemoval().isEmpty());

        // A plugin that breaks the whole start, its bean throws: the server comes back WITHOUT plugins
        String pkg = "org.fream.plugins.bomb";
        stage(new PluginJarBuilder(tmp).manifest("bomb", "1.0.0")
                .source(pkg + ".ThePlugin", PluginJarBuilder.pluginClass(pkg))
                .source(pkg + ".Bomb", """
                        package %s;
                        @org.springframework.stereotype.Component
                        public class Bomb {
                            public Bomb() { throw new IllegalStateException("boom at start"); }
                        }
                        """.formatted(pkg)), "bomb");
        assertTrue(FreamApplication.restart(0));
        ConfigurableApplicationContext safe = waitForRestart(third);
        PluginBootstrap.Launch launch = safe.getBean(PluginBootstrap.Launch.class);
        assertTrue(launch.error().contains("safe mode"), launch.error());
        assertTrue(safe.getBean(PluginRegistry.class).findAll().isEmpty(), "no plugin loaded in safe mode");
        assertEquals(200, get(safe, "/api/info").statusCode(), "the server is up");
    }

    /**
     * Plugin messages reach the user
     */
    @Test
    void pluginMessagesReachTheUser() throws Exception {
        stage(uiPlugin("talker"), "talker");
        ConfigurableApplicationContext context = start();
        PluginMessenger messenger = context.getBean(PluginMessenger.class);
        UUID user = UUID.randomUUID();

        messenger.send("talker", user, "sale", "{\"percent\":20}");

        Set<UUID> pulled = context.getBean(MessagingTrackerInterface.class).pullMessages(user);
        assertEquals(1, pulled.size());
        RawMessage message = context.getBean(RawMessageServiceInterface.class).findById(pulled.iterator().next()).orElseThrow();
        SystemMessage system = (SystemMessage) message.getMessage();
        assertEquals("plugin.talker.sale", system.getSystemMessageType().name());
        assertEquals("{\"percent\":20}", system.getPayload());
        assertNotNull(system.getTimestamp());

        assertThrows(IllegalArgumentException.class, () -> messenger.send("talker", user, "Bad Type", "x"));
        assertThrows(IllegalArgumentException.class, () -> messenger.send("talker", user, "ok", "x".repeat(PluginMessenger.MAX_PAYLOAD_CHARS + 1)));
        assertThrows(IllegalArgumentException.class, () -> messenger.send("talker", null, "ok", "{}"));
        assertThrows(IllegalStateException.class, () -> messenger.send("not-installed", user, "ok", "{}"));
        context.getBean(PluginRegistry.class).setEnabled("talker", false);
        assertThrows(IllegalStateException.class, () -> messenger.send("talker", user, "ok", "{}"), "only while it runs");
        assertNotSame(null, system);
    }
}
