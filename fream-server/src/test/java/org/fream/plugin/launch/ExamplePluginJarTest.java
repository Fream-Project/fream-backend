package org.fream.plugin.launch;

import org.fream.FreamApplication;
import org.fream.permission.PermissionService;
import org.fream.permission.RoleAssignment;
import org.fream.permission.RoleService;
import org.fream.plugin.PluginRegistry;
import org.fream.plugin.PluginSignature;
import org.fream.plugin.PluginState;
import org.fream.testsupport.TestLogin;
import org.fream.user.UserEntity;
import org.fream.user.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ConfigurableApplicationContext;

import java.io.File;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The real template plugin fream-example-plugin on a real server: its compiled classes and resources are
 * packed into a jar, signed, put into staging and loaded like any installed plugin, checks that the template passes
 * the code rules and that every building block it shows works over HTTP
 * <p>
 * Needs fream-example-plugin cloned next to fream-backend and built there, mvn package, without its classes the test
 * is skipped
 */
class ExamplePluginJarTest {

    private static final Path EXAMPLE_CLASSES = Path.of("..", "..", "fream-example-plugin", "target", "classes");

    @TempDir
    Path tmp;

    private ConfigurableApplicationContext context;
    private ClassLoader originalLoader;

    /**
     * Cleanup after each test
     */
    @AfterEach
    void tearDown() {
        if (context != null) {
            context.close();
        }
        if (originalLoader != null) {
            Thread.currentThread().setContextClassLoader(originalLoader);
        }
    }

    /**
     * Helper Method: Packs the example plugin into a jar
     * @param dir: PluginDirectory plugin folder
     * @return Path jar
     */
    private Path packExample(PluginDirectory dir) throws Exception {
        Path jar = dir.staging().resolve("example.jar");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(jar)); Stream<Path> files = Files.walk(EXAMPLE_CLASSES)) {
            for (Path p : files.sorted().toList()) {
                if (p.equals(EXAMPLE_CLASSES)) continue;
                String name = EXAMPLE_CLASSES.relativize(p).toString().replace(File.separatorChar, '/');
                zip.putNextEntry(new ZipEntry(Files.isDirectory(p) ? name + "/" : name));
                if (!Files.isDirectory(p)) zip.write(Files.readAllBytes(p));
                zip.closeEntry();
            }
        }
        return jar;
    }

    /**
     * Helper Method: Request to the started server
     * @param method: String HTTP method
     * @param path: String path
     * @param auth: String Authorization header, null for none
     * @param json: String body, null for none
     * @return HttpResponse answer
     */
    private HttpResponse<String> call(String method, String path, String auth, String json) throws Exception {
        String port = context.getEnvironment().getProperty("local.server.port");
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).header("Authorization", auth);
        if (json != null) {
            b.header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(json));
        } else {
            b.method(method, HttpRequest.BodyPublishers.noBody());
        }
        return HttpClient.newHttpClient().send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    /**
     * Helper Method: Logged in admin
     * @return Login login
     */
    private TestLogin.Login admin() {
        TestLogin.Login login = TestLogin.newUser(context);
        UserRepository users = context.getBean(UserRepository.class);
        UserEntity user = users.findById(login.userId()).orElseThrow();
        user.getRoleAssignments().add(new RoleAssignment(context.getBean(RoleService.class).adminRole().getId(), RoleAssignment.MANUAL));
        users.save(user);
        context.getBean(PermissionService.class).invalidateAll();
        return login;
    }

    /**
     * Template plugin loads and every building block works
     */
    @Test
    void templatePluginLoadsAndEveryBuildingBlockWorks() throws Exception {
        Assumptions.assumeTrue(Files.exists(EXAMPLE_CLASSES.resolve("fream-plugin.properties")),
                "fream-example-plugin is not built");
        originalLoader = Thread.currentThread().getContextClassLoader();
        PluginDirectory dir = new PluginDirectory(tmp.resolve("plugins"));
        dir.create();
        KeyPair keys = PluginSignature.generateKeyPair();
        Files.writeString(dir.trustedKeys().resolve("author.pub"), PluginSignature.encode(keys.getPublic()));
        PluginSignature.sign(packExample(dir), keys.getPrivate(), keys.getPublic());

        context = FreamApplication.start(new String[]{
                "--server.port=0",
                "--spring.datasource.url=jdbc:h2:mem:example-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1",
                "--app.jwt.secret-file=" + tmp.resolve("jwt.secret"),
                "--spring.main.banner-mode=off",
        }, dir);

        var info = context.getBean(PluginRegistry.class).find("example").orElseThrow();
        assertEquals(PluginState.ENABLED, info.state(), "the template passes every check: " + info.problems());

        TestLogin.Login user = TestLogin.newUser(context);
        String auth = user.header();

        // Right greet, granted by default and the setting with its default value
        HttpResponse<String> hello = call("GET", "/api/plugins/example/hello", auth, null);
        assertEquals(200, hello.statusCode());
        assertTrue(hello.body().contains("Hello from the example plugin"), hello.body());

        // Notes in the key value store, with the default limit of 20
        assertEquals(200, call("POST", "/api/plugins/example/notes", auth, "{\"text\":\"first note\"}").statusCode());
        HttpResponse<String> notes = call("GET", "/api/plugins/example/notes", auth, null);
        assertEquals(200, notes.statusCode());
        assertTrue(notes.body().contains("first note") && notes.body().contains("\"limit\":20"), notes.body());
        assertEquals(400, call("POST", "/api/plugins/example/notes", auth, "{\"text\":\"   \"}").statusCode());

        // A personal limit of 1 is reached by the note above
        TestLogin.Login boss = admin();
        context.getBean(RoleService.class).setPersonal(boss.userId(), user.userId(), null, Map.of("plugin.example.max_notes", 1L));
        HttpResponse<String> full = call("POST", "/api/plugins/example/notes", auth, "{\"text\":\"second\"}");
        assertEquals(409, full.statusCode());
        assertTrue(full.body().contains("LIMIT_REACHED"), full.body());

        // Deleting needs the own note id
        String id = notes.body().replaceAll("(?s).*\"notes\":\\{\"(\\d+)\".*", "$1");
        assertEquals(404, call("DELETE", "/api/plugins/example/notes/" + id, boss.header(), null).statusCode(), "not the admin's note");
        assertEquals(204, call("DELETE", "/api/plugins/example/notes/" + id, auth, null).statusCode());

        // Right stats is not granted by default: only the admin gets the statistics
        assertEquals(403, call("GET", "/api/plugins/example/stats", auth, null).statusCode());
        HttpResponse<String> stats = call("GET", "/api/plugins/example/stats", boss.header(), null);
        assertEquals(200, stats.statusCode());
        assertTrue(stats.body().contains("\"notesCreated\":1"), stats.body());

        // The SettingValidator of the plugin runs before a setting is saved
        String key = URLEncoder.encode("plugin.example.greeting", StandardCharsets.UTF_8);
        HttpResponse<String> rejected = call("POST", "/api/settings/set?key=" + key + "&value=", boss.header(), null);
        assertEquals(400, rejected.statusCode());
        assertTrue(rejected.body().contains("must not be empty"), rejected.body());
        assertEquals(200, call("POST", "/api/settings/set?key=" + key + "&value=Hi", boss.header(), null).statusCode());
        assertTrue(call("GET", "/api/plugins/example/hello", auth, null).body().contains("\"Hi\""));

        // Client part and configuration page are served from the jar
        HttpResponse<String> bundle = call("GET", "/api/plugins/example/client/plugin.json", auth, null);
        assertEquals(200, bundle.statusCode());
        assertTrue(bundle.body().contains("\"sandbox\""), bundle.body());
        HttpResponse<String> config = call("GET", "/api/plugins/example/admin/index.html", boss.header(), null);
        assertEquals(200, config.statusCode());
        assertTrue(config.body().contains("fream:init"), "the configuration page");
    }
}
