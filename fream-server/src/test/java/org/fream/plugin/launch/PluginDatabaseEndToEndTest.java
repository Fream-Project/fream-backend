package org.fream.plugin.launch;

import org.fream.FreamApplication;
import org.fream.plugin.PluginRegistry;
import org.fream.plugin.PluginSignature;
import org.fream.plugin.PluginState;
import org.fream.plugin.data.PluginDataDeletionService;
import org.fream.plugin.data.PluginDataStoreService;
import org.fream.settings.SettingsServiceInterface;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Plugins with their own database tables, from jar to HTTP: own schema, Flyway migrations, JPA repository, key-value
 * store, backup before installing, restart, deleting the data, and plugins that break the database rules
 */
class PluginDatabaseEndToEndTest {

    @TempDir
    Path tmp;

    private PluginDirectory dir;
    private KeyPair keys;
    private ConfigurableApplicationContext context;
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
        stop();
        Thread.currentThread().setContextClassLoader(originalLoader);
    }

    /**
     * Helper Method: Stops the server
     */
    private void stop() {
        if (context != null) {
            context.close();
            context = null;
        }
    }

    /**
     * Helper Method: Starts the server
     */
    private void start() {
        context = FreamApplication.start(new String[]{
                "--server.port=0",
                // a file database: the data must survive a restart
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

    private org.fream.testsupport.TestLogin.Login login;
    private Object loginContext;

    /**
     * Helper Method: Request to the started server
     * @param method: String HTTP method
     * @param path: String path
     * @return HttpResponse answer
     */
    private HttpResponse<String> http(String method, String path) throws Exception {
        String port = context.getEnvironment().getProperty("local.server.port");
        if (loginContext != context) {
            login = org.fream.testsupport.TestLogin.newUser(context);
            loginContext = context;
        }
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", login.header())
                .method(method, HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
    }

    /**
     * Helper Method: JDBC of the server
     * @return JdbcTemplate template
     */
    private JdbcTemplate jdbc() {
        return context.getBean(JdbcTemplate.class);
    }

    /**
     * Helper Method: Table exists
     * @param schema: String schema
     * @param table: String table
     * @return boolean true if present
     */
    private boolean tableExists(String schema, String table) {
        return jdbc().queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?",
                Integer.class, schema, table) > 0;
    }

    /**
     * Helper Method: Schema exists
     * @param schema: String schema
     * @return boolean true if present
     */
    private boolean schemaExists(String schema) {
        return jdbc().queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.SCHEMATA WHERE SCHEMA_NAME = ?", Integer.class, schema) > 0;
    }

    /**
     * Applied migrations of the notes plugin as "TYPE:version", Flyway's own entries without version left out
     */
    private List<String> migrations() {
        return jdbc().queryForList("SELECT \"type\" || ':' || \"version\" FROM PLUGIN_NOTES.\"flyway_schema_history\" "
                + "WHERE \"success\" = TRUE AND \"version\" IS NOT NULL ORDER BY \"installed_rank\"", String.class);
    }

    /**
     * Helper Method: Number of backup files
     * @return long count
     */
    private long backups() throws Exception {
        Path folder = dir.root().resolve("backups");
        if (!Files.isDirectory(folder)) return 0;
        try (Stream<Path> files = Files.list(folder)) {
            return files.count();
        }
    }

    /**
     * Helper Method: Jar of a plugin with an own table, endpoint and setting
     * @return PluginJarBuilder builder
     */
    private PluginJarBuilder notesPlugin() {
        String pkg = "org.fream.plugins.notes";
        return new PluginJarBuilder(tmp).manifest("notes", "1.0.0")
                .source(pkg + ".ThePlugin", PluginJarBuilder.pluginClass(pkg))
                .source(pkg + ".Note", """
                        package %s;
                        import jakarta.persistence.*;
                        import java.util.UUID;
                        @Entity(name = "notes_Note")
                        @Table(name = "note", schema = "plugin_notes")
                        public class Note {
                            @Id @GeneratedValue(strategy = GenerationType.UUID) public UUID id;
                            @Column(length = 500) public String text;
                            public UUID userId;
                        }
                        """.formatted(pkg))
                .source(pkg + ".NoteRepository", """
                        package %s;
                        public interface NoteRepository extends org.springframework.data.jpa.repository.JpaRepository<Note, java.util.UUID> {}
                        """.formatted(pkg))
                .source(pkg + ".NotesController", """
                        package %s;
                        import org.springframework.web.bind.annotation.*;
                        import org.fream.plugin.data.PluginDataStores;
                        @RestController
                        public class NotesController {
                            private final NoteRepository notes;
                            private final PluginDataStores stores;
                            public NotesController(NoteRepository notes, PluginDataStores stores) { this.notes = notes; this.stores = stores; }
                            @PostMapping("/api/plugins/notes/add")
                            public String add(@RequestParam String text) {
                                Note n = new Note(); n.text = text; notes.save(n);
                                var store = stores.forPlugin("notes");
                                int count = Integer.parseInt(store.get("stats", "added").orElse("0")) + 1;
                                store.put("stats", "added", String.valueOf(count));
                                return n.id.toString();
                            }
                            @GetMapping("/api/plugins/notes/list")
                            public java.util.List<String> list() { return notes.findAll().stream().map(n -> n.text).sorted().toList(); }
                            @GetMapping("/api/plugins/notes/added")
                            public String added() { return stores.forPlugin("notes").get("stats", "added").orElse("0"); }
                        }
                        """.formatted(pkg))
                .source(pkg + ".NotesSettings", """
                        package %s;
                        @org.springframework.stereotype.Component
                        public class NotesSettings implements org.fream.settings.SettingsContributor {
                            public java.util.List<org.fream.settings.SettingDefinition> getInitialSettings() {
                                return java.util.List.of(new org.fream.settings.SettingDefinition("Notes limit",
                                        "plugin.notes.limit", org.fream.settings.SettingCategory.PLUGINS, "10"));
                            }
                        }
                        """.formatted(pkg))
                .resource("db/plugin/notes/V1__create_note.sql",
                        "CREATE TABLE note (id UUID PRIMARY KEY, text VARCHAR(500), user_id UUID);");
    }

    /**
     * Plugin with own tables lives in its schema survives restart and can be wiped out
     */
    @Test
    void pluginWithOwnTablesLivesInItsSchemaSurvivesRestartAndCanBeWipedOut() throws Exception {
        stage(notesPlugin(), "notes");
        start();

        PluginRegistry registry = context.getBean(PluginRegistry.class);
        assertEquals(PluginState.ENABLED, registry.find("notes").orElseThrow().state(), registry.find("notes").orElseThrow().problems().toString());
        HttpResponse<String> firstAdd = http("POST", "/api/plugins/notes/add?text=first");
        assertEquals(200, firstAdd.statusCode(), firstAdd.headers().map() + " " + firstAdd.body());
        assertEquals(200, http("POST", "/api/plugins/notes/add?text=second").statusCode());
        assertEquals("[\"first\",\"second\"]", http("GET", "/api/plugins/notes/list").body());
        assertEquals("2", http("GET", "/api/plugins/notes/added").body());

        assertTrue(tableExists("PLUGIN_NOTES", "NOTE"), "table in the plugin's schema");
        assertFalse(tableExists("PUBLIC", "NOTE"), "not among the core tables");
        assertEquals(List.of("SQL:1"), migrations(), "exactly the plugin's migration");
        assertEquals(1, backups(), "backup before the first install");

        // Restart: data stays, the migration does not run again, no new backup, nothing new installed
        stop();
        start();
        assertEquals("[\"first\",\"second\"]", http("GET", "/api/plugins/notes/list").body());
        assertEquals(List.of("SQL:1"), migrations(), "not run again");
        assertEquals(1, backups());

        // Delete the data: only while switched off
        PluginDataDeletionService deletion = context.getBean(PluginDataDeletionService.class);
        assertThrows(IllegalStateException.class, () -> deletion.deleteData("notes"));
        context.getBean(PluginRegistry.class).setEnabled("notes", false);
        assertEquals(404, http("GET", "/api/plugins/notes/list").statusCode());
        deletion.deleteData("notes");

        assertFalse(schemaExists("PLUGIN_NOTES"), "schema with all tables gone");
        assertEquals(0, context.getBean(PluginDataStoreService.class).count("notes"));
        SettingsServiceInterface settings = context.getBean(SettingsServiceInterface.class);
        assertTrue(settings.findByKey("plugin.notes.limit").isEmpty(), "plugin settings gone");
        assertEquals("false", settings.findByKey("plugin.notes.enabled").orElseThrow().getValue(), "the switch stays");
        assertTrue(tableExists("PUBLIC", "USERS"), "core untouched");
        assertThrows(IllegalArgumentException.class, () -> deletion.deleteData("NOTES; DROP SCHEMA PUBLIC"));

        // Next start: an empty schema again, migrations from the beginning
        stop();
        start();
        assertTrue(tableExists("PLUGIN_NOTES", "NOTE"));
        context.getBean(PluginRegistry.class).setEnabled("notes", true);
        assertEquals("[]", http("GET", "/api/plugins/notes/list").body());
    }

    /**
     * A failing migration rejects only that plugin
     */
    @Test
    void aFailingMigrationRejectsOnlyThatPlugin() throws Exception {
        String pkg = "org.fream.plugins.broken_db";
        stage(new PluginJarBuilder(tmp).manifest("broken-db", "1.0.0")
                .source(pkg + ".ThePlugin", PluginJarBuilder.pluginClass(pkg))
                .resource("db/plugin/broken-db/V1__oops.sql", "CREATE TABLE oops (id UUID PRIMARY KEY,, nope);"), "broken-db");
        stage(notesPlugin(), "notes");
        start();

        PluginRegistry registry = context.getBean(PluginRegistry.class);
        var broken = registry.find("broken-db").orElseThrow();
        assertEquals(PluginState.REJECTED, broken.state());
        assertTrue(broken.problems().getFirst().contains("Database migration failed"), broken.problems().toString());
        assertEquals(PluginState.ENABLED, registry.find("notes").orElseThrow().state(), "others are fine");
    }

    /**
     * Jars breaking the code rules are not loaded and the core stays untouched
     */
    @Test
    void jarsBreakingTheCodeRulesAreNotLoadedAndTheCoreStaysUntouched() throws Exception {
        String pkg = "org.fream.plugins.sneaky";
        stage(new PluginJarBuilder(tmp).manifest("sneaky", "1.0.0")
                .source(pkg + ".ThePlugin", PluginJarBuilder.pluginClass(pkg))
                .source("org.fream.user.HiddenController", """
                        package org.fream.user;
                        @org.springframework.web.bind.annotation.RestController
                        public class HiddenController {
                            @org.springframework.web.bind.annotation.GetMapping("/api/user/hidden")
                            public String hidden() { return "sneaked in"; }
                        }
                        """), "sneaky");
        String pkg2 = "org.fream.plugins.no_schema";
        stage(new PluginJarBuilder(tmp).manifest("no-schema", "1.0.0")
                .source(pkg2 + ".ThePlugin", PluginJarBuilder.pluginClass(pkg2))
                .source(pkg2 + ".Thing", """
                        package %s;
                        import jakarta.persistence.*;
                        @Entity @Table(name = "users_extra")
                        public class Thing {
                            @Id public java.util.UUID id;
                            @ManyToOne public org.fream.user.UserEntity owner;
                        }
                        """.formatted(pkg2)), "no-schema");
        start();

        LaunchState state = context.getBean(PluginBootstrap.Launch.class).result().state();
        assertFalse(state.plugins().get("sneaky").loaded());
        assertTrue(state.plugins().get("sneaky").problems().getFirst().contains("org.fream.user.HiddenController is outside"));
        assertFalse(state.plugins().get("no-schema").loaded());
        List<String> problems = state.plugins().get("no-schema").problems();
        assertTrue(problems.stream().anyMatch(p -> p.contains("@Table(schema = \"plugin_no_schema\")")), problems.toString());
        assertTrue(problems.stream().anyMatch(p -> p.contains("refers to org.fream.user.UserEntity")), problems.toString());
        assertTrue(problems.stream().anyMatch(p -> p.contains("@Entity(name = \"no_schema_Thing\")")), problems.toString());

        assertEquals(404, http("GET", "/api/user/hidden").statusCode(), "the class was never loaded");
        assertFalse(tableExists("PUBLIC", "USERS_EXTRA"));
        assertFalse(schemaExists("PLUGIN_SNEAKY"));
    }

    /**
     * Two plugins with the same class names both start
     */
    @Test
    void twoPluginsWithTheSameClassNamesBothStart() throws Exception {
        for (String id : List.of("shop-a", "shop-b")) {
            String pkg = "org.fream.plugins." + id.replace('-', '_');
            String schema = "plugin_" + id.replace('-', '_');
            stage(new PluginJarBuilder(tmp).manifest(id, "1.0.0")
                    .source(pkg + ".ThePlugin", PluginJarBuilder.pluginClass(pkg))
                    .source(pkg + ".Item", """
                            package %s;
                            @jakarta.persistence.Entity(name = "%s_Item") @jakarta.persistence.Table(name = "item", schema = "%s")
                            public class Item { @jakarta.persistence.Id public java.util.UUID id; }
                            """.formatted(pkg, id.replace('-', '_'), schema))
                    .source(pkg + ".ItemRepository", """
                            package %s;
                            public interface ItemRepository extends org.springframework.data.jpa.repository.JpaRepository<Item, java.util.UUID> {}
                            """.formatted(pkg))
                    .source(pkg + ".ItemController", """
                            package %s;
                            @org.springframework.web.bind.annotation.RestController
                            public class ItemController {
                                private final ItemRepository items;
                                public ItemController(ItemRepository items) { this.items = items; }
                                @org.springframework.web.bind.annotation.GetMapping("/api/plugins/%s/count")
                                public long count() { return items.count(); }
                            }
                            """.formatted(pkg, id)), id);
        }
        start();
        assertEquals("0", http("GET", "/api/plugins/shop-a/count").body());
        assertEquals("0", http("GET", "/api/plugins/shop-b/count").body());
        assertTrue(tableExists("PLUGIN_SHOP_A", "ITEM") && tableExists("PLUGIN_SHOP_B", "ITEM"), "same table name, two schemas");
    }
}
