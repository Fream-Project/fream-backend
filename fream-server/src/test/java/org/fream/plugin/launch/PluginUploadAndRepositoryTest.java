package org.fream.plugin.launch;

import com.sun.net.httpserver.HttpServer;
import org.fream.mediamanagement.FileUpload;
import org.fream.plugin.PluginSignature;
import org.fream.settings.SettingsServiceInterface;
import org.fream.system.BackendVersion;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Uploads into staging and installing from repositories, a local HTTP server plays the repository
 */
class PluginUploadAndRepositoryTest {

    @TempDir
    Path tmp;

    private PluginDirectory dir;
    private SettingsServiceInterface settings;
    private PluginUploadService uploads;
    private PluginRepositoryService repositories;
    private HttpServer server;
    private String base;
    private final Map<String, byte[]> files = new HashMap<>();
    private int maxMb = 100;
    /**
     * Added repositories, in-memory stand-in for the table
     */
    private final List<org.fream.plugin.repository.PluginRepositoryEntity> repoRows = new java.util.ArrayList<>();
    private final Map<String, org.fream.plugin.repository.PluginOriginEntity> originRows = new java.util.LinkedHashMap<>();

    /**
     * Helper Method: Adds a repository
     * @param url: String catalog URL
     */
    private void addRepo(String url) {
        var e = new org.fream.plugin.repository.PluginRepositoryEntity();
        e.setUrl(url);
        repoRows.add(e);
    }

    /**
     * Writes state.json as if the plugin were installed in that version
     */
    private void installed(String id, String version) throws IOException {
        var state = LaunchState.read(dir.stateFile());
        var plugins = new java.util.LinkedHashMap<>(state.plugins());
        plugins.put(id, new LaunchRecord(id, id, version, id + ".jar", "0".repeat(64), SignatureStatus.SIGNED_TRUSTED,
                null, "k", null, null, true, List.of(), List.of(), false));
        new LaunchState(plugins, null, null, null, null, null).write(dir.stateFile());
    }

    /**
     * Setup before each test
     */
    @BeforeEach
    void setUp() throws Exception {
        dir = new PluginDirectory(tmp.resolve("plugins"));
        dir.create();
        settings = mock(SettingsServiceInterface.class);
        when(settings.getIntSetting(eq(PluginUploadService.MAX_MB), anyInt())).thenAnswer(_ -> maxMb);
        var repos = mock(org.fream.plugin.repository.PluginRepositoryRepository.class);
        when(repos.findAllByOrderByAddedAtAsc()).thenAnswer(_ -> List.copyOf(repoRows));
        when(repos.findByUrl(anyString())).thenAnswer(inv -> repoRows.stream().filter(r -> r.getUrl().equals(inv.getArgument(0))).findFirst());
        when(repos.save(org.mockito.ArgumentMatchers.any())).thenAnswer(inv -> { repoRows.add(inv.getArgument(0)); return inv.getArgument(0); });
        org.mockito.Mockito.doAnswer(inv -> repoRows.remove(inv.getArgument(0))).when(repos).delete(org.mockito.ArgumentMatchers.any());
        var origins = mock(org.fream.plugin.repository.PluginOriginRepository.class);
        when(origins.findById(anyString())).thenAnswer(inv -> java.util.Optional.ofNullable(originRows.get((String) inv.getArgument(0))));
        when(origins.existsById(anyString())).thenAnswer(inv -> originRows.containsKey((String) inv.getArgument(0)));
        when(origins.findAll()).thenAnswer(_ -> List.copyOf(originRows.values()));
        when(origins.findByRepositoryUrl(anyString())).thenAnswer(inv -> originRows.values().stream()
                .filter(o -> o.getRepositoryUrl().equals(inv.getArgument(0))).toList());
        when(origins.save(org.mockito.ArgumentMatchers.any())).thenAnswer(inv -> {
            org.fream.plugin.repository.PluginOriginEntity o = inv.getArgument(0);
            originRows.put(o.getPluginId(), o);
            return o;
        });
        org.mockito.Mockito.doAnswer(inv -> originRows.remove((String) inv.getArgument(0))).when(origins).deleteById(anyString());
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("pluginLaunch", new PluginBootstrap.Launch(dir, null, null, getClass().getClassLoader()));
        StaticListableBeanFactory none = new StaticListableBeanFactory();
        BackendVersion backend = new BackendVersion(none.getBeanProvider(org.springframework.boot.info.BuildProperties.class));
        PluginLaunchService launch = new PluginLaunchService(beans.getBeanProvider(PluginBootstrap.Launch.class), backend);
        uploads = new PluginUploadService(launch, settings);
        repositories = new PluginRepositoryService(settings, repos, origins, uploads, launch, backend);

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] body = files.get(exchange.getRequestURI().getPath());
            exchange.sendResponseHeaders(body == null ? 404 : 200, body == null ? -1 : body.length);
            if (body != null) try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
            exchange.close();
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    /**
     * Cleanup after each test
     */
    @AfterEach
    void stop() {
        server.stop(0);
    }

    /**
     * Helper Method: Jar with a manifest
     * @param manifest: String properties text, null for none
     * @return byte[] jar bytes
     */
    static byte[] jar(String manifest) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            if (manifest != null) {
                zip.putNextEntry(new ZipEntry("fream-plugin.properties"));
                zip.write(manifest.getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
            zip.putNextEntry(new ZipEntry("x.txt"));
            zip.write(manifest == null ? new byte[]{1} : manifest.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return bytes.toByteArray();
    }

    /**
     * Helper Method: Content of fream-plugin.properties
     * @param id: String plugin id
     * @param version: String version
     * @return String properties text
     */
    static String manifest(String id, String version) {
        return "id=" + id + "\nname=" + id + "\nversion=" + version + "\nrequiredApi=>=0.1.0\n";
    }

    /**
     * Helper Method: Files in staging
     * @return List of names
     */
    private List<String> stagingFiles() throws IOException {
        try (Stream<Path> s = Files.list(dir.staging())) {
            return s.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }


    /**
     * Upload is staged under its id and version and replaces an older upload
     */
    @Test
    void uploadIsStagedUnderItsIdAndVersionAndReplacesAnOlderUpload() throws Exception {
        KeyPair keys = PluginSignature.generateKeyPair();
        Path signed = tmp.resolve("a.jar");
        Files.write(signed, jar(manifest("shop", "1.0.0")));
        PluginSignature.sign(signed, keys.getPrivate(), keys.getPublic());

        var staged = uploads.stage(FileUpload.ofBytes("whatever-name.jar", null, Files.readAllBytes(signed)),
                FileUpload.ofBytes("x.sig", null, Files.readAllBytes(tmp.resolve("a.jar.sig"))));
        assertEquals("shop-1.0.0.jar", staged.fileName());
        assertTrue(staged.signed());

        uploads.stage(FileUpload.ofBytes("x.jar", null, jar(manifest("shop", "1.1.0"))), null);
        assertEquals(List.of("shop-1.1.0.jar"), stagingFiles(), "older upload and its signature replaced");
    }

    /**
     * Bad uploads leave nothing behind
     */
    @Test
    void badUploadsLeaveNothingBehind() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> uploads.stage(FileUpload.ofBytes("a.jar", null, "no zip".getBytes()), null));
        assertThrows(IllegalArgumentException.class, () -> uploads.stage(FileUpload.ofBytes("a.jar", null, jar(null)), null));
        assertThrows(IllegalArgumentException.class, () -> uploads.stage(FileUpload.ofBytes("a.jar", null, jar(manifest("../evil", "1.0.0"))), null));
        assertThrows(IllegalArgumentException.class, () -> uploads.stage(FileUpload.ofBytes("a.jar", null, jar(manifest("ok", "1.0.0"))),
                FileUpload.ofBytes("a.sig", null, "garbage".getBytes())));
        assertThrows(IllegalArgumentException.class, () -> uploads.stage(FileUpload.ofBytes("a.jar", null, new byte[0]), null));
        assertThrows(IllegalArgumentException.class, () -> uploads.stage((FileUpload) null, null));
        maxMb = 1;
        assertThrows(IllegalArgumentException.class, () -> uploads.stage(FileUpload.ofBytes("a.jar", null, new byte[1024 * 1024 + 1]), null));
        assertEquals(List.of(), stagingFiles(), "no temp files, no half uploads");
    }

    /**
     * Staged files can be listed and removed but only in staging
     */
    @Test
    void stagedFilesCanBeListedAndRemovedButOnlyInStaging() throws Exception {
        uploads.stage(FileUpload.ofBytes("a.jar", null, jar(manifest("shop", "1.0.0"))), null);
        assertEquals("shop", uploads.staged().getFirst().manifest().id());
        for (String bad : new String[]{"../state.json", "..", "a/b.jar", "x.txt", ".hidden.jar", ""}) {
            assertThrows(IllegalArgumentException.class, () -> uploads.removeStagedFile(bad), bad);
        }
        assertFalse(uploads.removeStagedFile("nothing-1.0.0.jar"));
        assertTrue(uploads.removeStagedFile("shop-1.0.0.jar"));
        assertEquals(List.of(), stagingFiles());
    }


    /**
     * Helper Method: Serves content on the test server
     * @param path: String path
     * @param content: byte[] bytes
     */
    private void publish(String path, byte[] content) {
        files.put(path, content);
    }

    /**
     * Helper Method: Version entry of a catalog
     * @param version: String version
     * @param api: String required API
     * @param url: String jar URL
     * @param jar: byte[] jar bytes
     * @param deps: String dependencies JSON
     * @return String JSON
     */
    private String version(String version, String api, String url, byte[] jar, String deps) {
        return """
                {"version":"%s","requiredApi":"%s","requiredBackend":"","url":"%s","sha256":"%s","dependencies":{%s}}
                """.formatted(version, api, url, PluginSignature.sha256Hex(jar), deps);
    }

    /**
     * Helper Method: Serves a catalog
     * @param path: String path
     * @param pluginsJson: String plugin entries
     */
    private void catalog(String path, String pluginsJson) {
        publish(path, ("{\"format\":\"fream-plugin-repository-v1\",\"name\":\"test\",\"plugins\":[" + pluginsJson + "]}")
                .getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Overview picks the newest compatible version and reports broken repositories
     */
    @Test
    void overviewPicksTheNewestCompatibleVersionAndReportsBrokenRepositories() throws Exception {
        byte[] v1 = jar(manifest("shop", "1.0.0"));
        byte[] v2 = jar(manifest("shop", "2.0.0"));
        catalog("/repo.json", "{\"id\":\"shop\",\"name\":\"Shop\",\"versions\":["
                + version("1.0.0", ">=0.1.0", "shop-1.jar", v1, "") + ","
                + version("2.0.0", ">=0.1.0", "shop-2.jar", v2, "") + ","
                + version("3.0.0", ">=9.0.0", "shop-3.jar", v2, "") + ","
                + version("not-semver", "", "x.jar", v2, "") + "]}");
        publish("/wrong.json", "{\"format\":\"something-else\"}".getBytes());
        publish("/broken.json", "{ nope".getBytes());
        for (String r : new String[]{"/repo.json", "/wrong.json", "/broken.json", "/missing.json"}) addRepo(base + r);

        var overview = repositories.overview();
        assertEquals(4, overview.repositories().size(), "each repository on its own, in the order added");
        var repo = overview.repositories().getFirst();
        assertEquals("test", repo.name());
        assertNull(repo.error());
        assertEquals(1, repo.plugins().size());
        var shop = repo.plugins().getFirst();
        assertEquals("server", shop.kind(), "missing kind: server");
        assertEquals("2.0.0", shop.latestCompatible(), "3.0.0 needs a newer plugin API");
        assertEquals(List.of("3.0.0", "2.0.0", "1.0.0"), shop.versions());
        assertNull(shop.installedVersion());
        assertTrue(overview.repositories().subList(1, 4).stream().allMatch(r -> r.error() != null && r.plugins().isEmpty()));
        assertTrue(overview.repositories().get(3).error().contains("404"));
    }

    /**
     * Install brings missing dependencies and checks the checksum
     */
    @Test
    void installBringsMissingDependenciesAndChecksTheChecksum() throws Exception {
        byte[] base1 = jar(manifest("base", "1.2.0"));
        byte[] app1 = jar(manifest("app", "1.0.0"));
        publish("/jars/base.jar", base1);
        publish("/jars/app.jar", app1);
        catalog("/repo.json", "{\"id\":\"base\",\"versions\":[" + version("1.2.0", ">=0.1.0", "jars/base.jar", base1, "") + "]},"
                + "{\"id\":\"app\",\"versions\":[" + version("1.0.0", ">=0.1.0", "jars/app.jar", app1, "\"base\":\">=1.0.0\"") + "]}");
        addRepo(base + "/repo.json");

        var staged = repositories.install(base + "/repo.json", "app", null);
        assertEquals(List.of("base", "app"), staged.stream().map(s -> s.manifest().id()).toList(), "dependency first");
        assertEquals(List.of("app-1.0.0.jar", "base-1.2.0.jar"), stagingFiles());
    }

    /**
     * Manipulated downloads and bad catalog entries are refused
     */
    @Test
    void manipulatedDownloadsAndBadCatalogEntriesAreRefused() throws Exception {
        byte[] real = jar(manifest("shop", "1.0.0"));
        byte[] liar = jar(manifest("other", "1.0.0"));
        publish("/shop.jar", jar(manifest("shop", "1.0.0") + "# changed on the server\n"));
        publish("/liar.jar", liar);
        catalog("/repo.json", "{\"id\":\"shop\",\"versions\":[" + version("1.0.0", ">=0.1.0", "shop.jar", real, "") + "]},"
                + "{\"id\":\"liar\",\"versions\":[" + version("1.0.0", ">=0.1.0", "liar.jar", liar, "") + "]},"
                + "{\"id\":\"loop-a\",\"versions\":[" + version("1.0.0", ">=0.1.0", "a.jar", real, "\"loop-b\":\"\"") + "]},"
                + "{\"id\":\"loop-b\",\"versions\":[" + version("1.0.0", ">=0.1.0", "b.jar", real, "\"loop-a\":\"\"") + "]},"
                + "{\"id\":\"local\",\"versions\":[" + version("1.0.0", ">=0.1.0", "file:///etc/passwd", real, "") + "]}");
        addRepo(base + "/repo.json");
        String repo = base + "/repo.json";

        IOException checksum = assertThrows(IOException.class, () -> repositories.install(repo, "shop", null));
        assertTrue(checksum.getMessage().contains("SHA-256"), checksum.getMessage());
        IOException wrongJar = assertThrows(IOException.class, () -> repositories.install(repo, "liar", null));
        assertTrue(wrongJar.getMessage().contains("promised"), wrongJar.getMessage());
        assertThrows(IllegalArgumentException.class, () -> repositories.install(repo, "loop-a", null));
        assertThrows(IllegalArgumentException.class, () -> repositories.install(repo, "local", null), "no file: URLs");
        assertThrows(IllegalArgumentException.class, () -> repositories.install(repo, "shop", "9.9.9"), "unknown version");
        assertThrows(IllegalArgumentException.class, () -> repositories.install(repo, "nothing", null));
        assertThrows(IllegalArgumentException.class, () -> repositories.install(base + "/not-configured.json", "shop", null));
        assertEquals(List.of(), stagingFiles(), "nothing staged by failed installs");
    }


    /**
     * Helper Method: Catalog with one plugin
     * @param pluginJson: String plugin entry
     * @return String JSON
     */
    private String catalogWith(String pluginJson) {
        return "{\"format\":\"fream-plugin-repository-v1\",\"name\":\"test\",\"plugins\":[" + pluginJson + "]}";
    }

    /**
     * Repositories are checked when added and only once
     */
    @Test
    void repositoriesAreCheckedWhenAddedAndOnlyOnce() throws Exception {
        catalog("/ok.json", "");
        publish("/nope.json", "{}".getBytes());
        assertEquals(base + "/ok.json", repositories.addRepository("  " + base + "/ok.json  ", null));
        assertEquals(List.of(base + "/ok.json"), repositories.repositories());
        assertThrows(IllegalArgumentException.class, () -> repositories.addRepository(base + "/ok.json", null), "twice");
        assertThrows(IllegalArgumentException.class, () -> repositories.addRepository(base + "/nope.json", null), "no catalog");
        assertThrows(IllegalArgumentException.class, () -> repositories.addRepository(base + "/missing.json", null), "404");
        for (String bad : new String[]{null, "", "ftp://x/y.json", "file:///etc/passwd", "not a url", "http://"}) {
            assertThrows(IllegalArgumentException.class, () -> repositories.addRepository(bad, null), String.valueOf(bad));
        }
        assertEquals(1, repositories.repositories().size(), "nothing else was added");
    }

    /**
     * Install remembers the origin and removal is refused while auto update is on
     */
    @Test
    void installRemembersTheOriginAndRemovalIsRefusedWhileAutoUpdateIsOn() throws Exception {
        byte[] v1 = jar(manifest("shop", "1.0.0"));
        publish("/shop-1.jar", v1);
        publish("/repo.json", catalogWith("{\"id\":\"shop\",\"kind\":\"client-server\",\"versions\":["
                + version("1.0.0", ">=0.1.0", "shop-1.jar", v1, "").replace("}\n", ",\"permissions\":[{\"key\":\"plugin.shop.buy\",\"name\":\"Buy\"}]}") + "]}").getBytes());
        String repo = base + "/repo.json";
        addRepo(repo);

        repositories.install(repo, "shop", null);
        var origin = repositories.origin("shop").orElseThrow();
        assertEquals(repo, origin.repository());
        assertTrue(origin.autoUpdate(), "on by default");
        assertTrue(origin.repositoryPresent());

        installed("shop", "1.0.0");
        var offer = repositories.overview().repositories().getFirst().plugins().getFirst();
        assertEquals("client-server", offer.kind());
        assertTrue(offer.installedFromHere());
        assertEquals("plugin.shop.buy", offer.permissions().getFirst().key());

        IllegalStateException inUse = assertThrows(IllegalStateException.class, () -> repositories.removeRepository(repo));
        assertTrue(inUse.getMessage().contains("shop"), inUse.getMessage());
        repositories.setAutoUpdate("shop", false);
        repositories.removeRepository(repo);
        assertTrue(repositories.repositories().isEmpty());
        assertFalse(repositories.origin("shop").orElseThrow().repositoryPresent(), "the plugin stays, its repository is gone");
        assertThrows(IllegalStateException.class, () -> repositories.setAutoUpdate("shop", true), "repository gone");
        assertThrows(IllegalArgumentException.class, () -> repositories.setAutoUpdate("uploaded", true));
        assertThrows(IllegalArgumentException.class, () -> repositories.removeRepository(repo), "unknown now");
    }

    /**
     * A repository whose plugins are uninstalled can be removed despite auto update
     */
    @Test
    void aRepositoryWhosePluginsAreUninstalledCanBeRemovedDespiteAutoUpdate() throws Exception {
        byte[] v1 = jar(manifest("gone", "1.0.0"));
        publish("/gone.jar", v1);
        catalog("/repo.json", "{\"id\":\"gone\",\"versions\":[" + version("1.0.0", ">=0.1.0", "gone.jar", v1, "") + "]}");
        String repo = base + "/repo.json";
        addRepo(repo);
        repositories.install(repo, "gone", null);
        // staged but never installed, state.json does not know it: no blocker
        repositories.removeRepository(repo);
    }

    /**
     * Auto update stages newer versions only where allowed
     */
    @Test
    void autoUpdateStagesNewerVersionsOnlyWhereAllowed() throws Exception {
        byte[] a1 = jar(manifest("alpha", "1.0.0"));
        byte[] a2 = jar(manifest("alpha", "1.1.0"));
        byte[] b2 = jar(manifest("beta", "2.0.0"));
        publish("/a1.jar", a1);
        publish("/a2.jar", a2);
        publish("/b2.jar", b2);
        catalog("/repo.json", "{\"id\":\"alpha\",\"versions\":[" + version("1.0.0", ">=0.1.0", "a1.jar", a1, "") + ","
                + version("1.1.0", ">=0.1.0", "a2.jar", a2, "") + "," + version("9.0.0", ">=9.0.0", "a2.jar", a2, "") + "]},"
                + "{\"id\":\"beta\",\"versions\":[" + version("2.0.0", ">=0.1.0", "b2.jar", b2, "") + "]}");
        String repo = base + "/repo.json";
        addRepo(repo);
        installed("alpha", "1.0.0");
        installed("beta", "1.0.0");
        installed("manual", "1.0.0");
        for (String id : new String[]{"alpha", "beta"}) {
            var o = new org.fream.plugin.repository.PluginOriginEntity();
            o.setPluginId(id);
            o.setRepositoryUrl(repo);
            originRows.put(id, o);
        }
        originRows.get("beta").setAutoUpdate(false);

        assertEquals(List.of("alpha"), repositories.runAutoUpdates(), "beta has auto update off, manual has no origin");
        assertEquals(List.of("alpha-1.1.0.jar"), stagingFiles(), "newest COMPATIBLE version (not 9.0.0)");
        assertEquals(List.of(), repositories.runAutoUpdates(), "already staged: not again");

        installed("alpha", "1.1.0");
        Files.delete(dir.staging().resolve("alpha-1.1.0.jar"));
        assertEquals(List.of(), repositories.runAutoUpdates(), "up to date");

        // repository removed: nothing, and no exception
        installed("alpha", "1.0.0");
        repoRows.clear();
        assertEquals(List.of(), repositories.runAutoUpdates());
    }

    /**
     * An uploaded version forgets its repository
     */
    @Test
    void anUploadedVersionForgetsItsRepository() {
        var o = new org.fream.plugin.repository.PluginOriginEntity();
        o.setPluginId("shop");
        o.setRepositoryUrl("http://x/repo.json");
        originRows.put("shop", o);
        repositories.forgetOrigin("shop");
        assertTrue(repositories.origin("shop").isEmpty());
        repositories.forgetOrigin("never");
        repositories.forgetOrigin(null);
    }


    /**
     * Helper Method: Signature file of a jar
     * @param jar: byte[] jar bytes
     * @param keys: KeyPair signing keys
     * @param name: String key name
     * @return byte[] signature bytes
     */
    private byte[] signature(byte[] jar, java.security.KeyPair keys, String name) throws Exception {
        Path file = tmp.resolve(name + ".jar");
        Files.write(file, jar);
        return Files.readAllBytes(PluginSignature.sign(file, keys.getPrivate(), keys.getPublic()));
    }

    /**
     * Helper Method: Catalog signed with a key
     * @param key: KeyPair signing keys
     * @param pluginJson: String plugin entry
     * @return String JSON
     */
    private String signedCatalog(java.security.KeyPair key, String pluginJson) {
        return "{\"format\":\"fream-plugin-repository-v1\",\"name\":\"signed\""
                + (key == null ? "" : ",\"publicKey\":\"" + PluginSignature.encode(key.getPublic()) + "\"")
                + ",\"plugins\":[" + pluginJson + "]}";
    }

    /**
     * Helper Method: Version entry with signature URL
     * @param version: String version
     * @param url: String jar URL
     * @param jar: byte[] jar bytes
     * @param sigUrl: String signature URL
     * @return String JSON
     */
    private String signedVersion(String version, String url, byte[] jar, String sigUrl) {
        return version(version, ">=0.1.0", url, jar, "").replace("}\n", sigUrl == null ? "}" : ",\"signatureUrl\":\"" + sigUrl + "\"}");
    }

    /**
     * Helper Method: Trusted key file of a repository
     * @param repo: String repository URL
     * @return Path path
     */
    private Path keyFile(String repo) {
        return dir.trustedKeys().resolve(PluginRepositoryService.keyName(repo) + ".pub");
    }

    /**
     * The key of a repository is confirmed once and pinned
     */
    @Test
    void theKeyOfARepositoryIsConfirmedOnceAndPinned() throws Exception {
        var key = PluginSignature.generateKeyPair();
        var other = PluginSignature.generateKeyPair();
        String fp = PluginSignature.fingerprint(key.getPublic());
        byte[] v1 = jar(manifest("shop", "1.0.0"));
        publish("/shop-1.jar", v1);
        publish("/shop-1.jar.sig", signature(v1, key, "v1"));
        publish("/repo.json", signedCatalog(key, "{\"id\":\"shop\",\"versions\":[" + signedVersion("1.0.0", "shop-1.jar", v1, "shop-1.jar.sig") + "]}").getBytes());
        String repo = base + "/repo.json";

        var preview = repositories.preview(repo);
        assertEquals(fp, preview.fingerprint());
        assertEquals("signed", preview.name());
        assertEquals(1, preview.plugins());
        assertThrows(PluginRepositoryService.KeyMismatchException.class, () -> repositories.addRepository(repo, null), "key not confirmed");
        assertThrows(PluginRepositoryService.KeyMismatchException.class,
                () -> repositories.addRepository(repo, PluginSignature.fingerprint(other.getPublic())), "another key");
        assertTrue(repositories.repositories().isEmpty());

        repositories.addRepository(repo, fp.toUpperCase());
        assertEquals(PluginSignature.encode(key.getPublic()), Files.readString(keyFile(repo)).trim(), "pinned in trusted-keys");
        var view = repositories.overview().repositories().getFirst();
        assertEquals(fp, view.fingerprint());
        assertNull(view.keyChange());
        assertEquals(1, repositories.install(repo, "shop", null).size(), "signed by the pinned key");
    }

    /**
     * Downloads must be signed by the pinned key
     */
    @Test
    void downloadsMustBeSignedByThePinnedKey() throws Exception {
        var key = PluginSignature.generateKeyPair();
        var other = PluginSignature.generateKeyPair();
        byte[] foreign = jar(manifest("foreign", "1.0.0"));
        byte[] unsigned = jar(manifest("bare", "1.0.0"));
        publish("/foreign.jar", foreign);
        publish("/foreign.jar.sig", signature(foreign, other, "foreign"));
        publish("/bare.jar", unsigned);
        publish("/repo.json", signedCatalog(key, "{\"id\":\"foreign\",\"versions\":[" + signedVersion("1.0.0", "foreign.jar", foreign, "foreign.jar.sig") + "]},"
                + "{\"id\":\"bare\",\"versions\":[" + signedVersion("1.0.0", "bare.jar", unsigned, null) + "]}").getBytes());
        String repo = base + "/repo.json";
        repositories.addRepository(repo, PluginSignature.fingerprint(key.getPublic()));

        var e1 = assertThrows(IOException.class, () -> repositories.install(repo, "foreign", null));
        assertTrue(e1.getMessage().contains("not signed by the key of the repository"), e1.getMessage());
        var e2 = assertThrows(IOException.class, () -> repositories.install(repo, "bare", null));
        assertTrue(e2.getMessage().contains("not signed"), e2.getMessage());
        assertTrue(stagingFiles().isEmpty(), "nothing staged");
    }

    /**
     * A changed key blocks the repository until the admin confirms it
     */
    @Test
    void aChangedKeyBlocksTheRepositoryUntilTheAdminConfirmsIt() throws Exception {
        var key = PluginSignature.generateKeyPair();
        var next = PluginSignature.generateKeyPair();
        byte[] v1 = jar(manifest("shop", "1.0.0"));
        publish("/shop-1.jar", v1);
        publish("/repo.json", signedCatalog(key, "").getBytes());
        String repo = base + "/repo.json";
        repositories.addRepository(repo, PluginSignature.fingerprint(key.getPublic()));

        // the catalog now names another key
        publish("/shop-1.jar.sig", signature(v1, next, "next"));
        publish("/repo.json", signedCatalog(next, "{\"id\":\"shop\",\"versions\":[" + signedVersion("1.0.0", "shop-1.jar", v1, "shop-1.jar.sig") + "]}").getBytes());
        String nextFp = PluginSignature.fingerprint(next.getPublic());
        var view = repositories.overview().repositories().getFirst();
        assertEquals("CHANGED", view.keyChange().state());
        assertEquals(nextFp, view.keyChange().fingerprint());
        assertTrue(view.plugins().isEmpty(), "nothing offered");
        assertNotNull(view.error());
        var e = assertThrows(IOException.class, () -> repositories.install(repo, "shop", null));
        assertTrue(e.getMessage().contains("changed"), e.getMessage());

        assertThrows(PluginRepositoryService.KeyMismatchException.class,
                () -> repositories.confirmKey(repo, PluginSignature.fingerprint(key.getPublic())), "the old key");
        assertEquals("CHANGED", repositories.confirmKey(repo, nextFp).state());
        assertEquals(PluginSignature.encode(next.getPublic()), Files.readString(keyFile(repo)).trim());
        assertNull(repositories.overview().repositories().getFirst().keyChange());
        assertEquals(1, repositories.install(repo, "shop", null).size());

        // the catalog names no key any more: a downgrade to unsigned needs a confirmation too
        publish("/repo.json", signedCatalog(null, "").getBytes());
        assertEquals("REMOVED", repositories.overview().repositories().getFirst().keyChange().state());
        assertEquals("REMOVED", repositories.confirmKey(repo, "").state());
        assertFalse(Files.exists(keyFile(repo)), "the old key is no longer trusted");
        assertNull(repositories.overview().repositories().getFirst().fingerprint());
    }

    /**
     * Removing a repository removes its key
     */
    @Test
    void removingARepositoryRemovesItsKey() throws Exception {
        var key = PluginSignature.generateKeyPair();
        publish("/repo.json", signedCatalog(key, "").getBytes());
        String repo = base + "/repo.json";
        repositories.addRepository(repo, PluginSignature.fingerprint(key.getPublic()));
        assertTrue(Files.exists(keyFile(repo)));
        repositories.removeRepository(repo);
        assertFalse(Files.exists(keyFile(repo)));
    }

    /**
     * An invalid key in the catalog is refused
     */
    @Test
    void anInvalidKeyInTheCatalogIsRefused() {
        publish("/repo.json", "{\"format\":\"fream-plugin-repository-v1\",\"publicKey\":\"bm90IGEga2V5\",\"plugins\":[]}".getBytes());
        assertThrows(IllegalArgumentException.class, () -> repositories.preview(base + "/repo.json"));
    }
}
