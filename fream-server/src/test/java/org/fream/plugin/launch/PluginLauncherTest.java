package org.fream.plugin.launch;

import org.fream.plugin.PluginSignature;
import org.fream.plugin.SemVer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The launcher decides on files only: real jars, keys and signatures in a temporary plugin folder
 */
class PluginLauncherTest {

    private static final SemVer API = SemVer.parse("0.1.0");
    private static final Optional<SemVer> BACKEND = Optional.of(SemVer.parse("0.7.0"));

    @TempDir
    Path root;

    private PluginDirectory dir;
    private KeyPair trusted;

    /**
     * Setup before each test
     */
    @BeforeEach
    void setUp() throws Exception {
        dir = new PluginDirectory(root.resolve("plugins"));
        dir.create();
        trusted = PluginSignature.generateKeyPair();
        Files.writeString(dir.trustedKeys().resolve("me.pub"), PluginSignature.encode(trusted.getPublic()));
    }

    /**
     * Helper Method: Content of fream-plugin.properties
     * @param id: String plugin id
     * @param version: String version
     * @param extra: String array more lines
     * @return String properties text
     */
    private static String manifest(String id, String version, String... extra) {
        return "id=" + id + "\nname=" + id + "\nversion=" + version + "\nrequiredApi=>=0.1.0 <0.2.0\nrequiredBackend=>=0.7.0\n"
                + String.join("\n", extra) + "\n";
    }

    /**
     * A jar in staging with the given manifest, null: none and some class bytes
     */
    private Path stage(String fileName, String manifest) throws IOException {
        Path jar = dir.staging().resolve(fileName);
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(jar))) {
            if (manifest != null) {
                zip.putNextEntry(new ZipEntry("fream-plugin.properties"));
                zip.write(manifest.getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
            java.util.regex.Matcher id = java.util.regex.Pattern.compile("id=([a-z0-9-]+)\\n").matcher(manifest == null ? "" : manifest);
            String pkg = id.find() ? id.group(1).replace('-', '_') : "x";
            zip.putNextEntry(new ZipEntry("org/fream/plugins/" + pkg + "/Dummy.txt"));
            zip.write(new byte[]{(byte) 0xCA, (byte) 0xFE, (byte) fileName.hashCode()});
            zip.closeEntry();
        }
        return jar;
    }

    /**
     * Helper Method: Stages a signed jar
     * @param fileName: String jar name
     * @param manifest: String properties text
     * @param keys: KeyPair signing keys
     * @return Path jar
     */
    private Path stageSigned(String fileName, String manifest, KeyPair keys) throws Exception {
        Path jar = stage(fileName, manifest);
        PluginSignature.sign(jar, keys.getPrivate(), keys.getPublic());
        return jar;
    }

    /**
     * Helper Method: Runs the launcher
     * @return Result result
     */
    private PluginLauncher.Result launch() throws IOException {
        return PluginLauncher.prepare(dir, API, BACKEND, false);
    }

    /**
     * Helper Method: Record of a plugin
     * @param result: Result launch result
     * @param id: String plugin id
     * @return LaunchRecord record
     */
    private LaunchRecord record(PluginLauncher.Result result, String id) {
        LaunchRecord r = result.state().plugins().get(id);
        assertNotNull(r, id + " not in " + result.state().plugins().keySet());
        return r;
    }

    /**
     * Helper Method: A text contains a part
     * @param texts: List<String> texts
     * @param part: String expected part
     * @return boolean true if found
     */
    private static boolean has(List<String> texts, String part) {
        return texts.stream().anyMatch(t -> t.contains(part));
    }

    /**
     * Empty or missing folder starts without plugins
     */
    @Test
    void emptyOrMissingFolderStartsWithoutPlugins() throws IOException {
        PluginDirectory fresh = new PluginDirectory(root.resolve("does/not/exist"));
        PluginLauncher.Result result = PluginLauncher.prepare(fresh, API, BACKEND, false);
        assertEquals(List.of(), result.jars());
        assertTrue(Files.isDirectory(fresh.staging()) && Files.isDirectory(fresh.installed()) && Files.isDirectory(fresh.trustedKeys()));
        assertTrue(Files.exists(fresh.stateFile()));
    }

    /**
     * Signed jar is taken over and loaded
     */
    @Test
    void signedJarIsTakenOverAndLoaded() throws Exception {
        stageSigned("shop.jar", manifest("shop", "1.0.0"), trusted);
        PluginLauncher.Result result = launch();

        LaunchRecord r = record(result, "shop");
        assertEquals(SignatureStatus.SIGNED_TRUSTED, r.signature());
        assertEquals("me", r.trustedKeyName());
        assertTrue(r.loaded());
        Path installed = dir.installed().resolve("shop/shop-1.0.0.jar");
        assertEquals(List.of(installed), result.jars());
        assertTrue(Files.exists(installed.resolveSibling("shop-1.0.0.jar.sig")), "signature moved along");
        try (Stream<Path> staging = Files.list(dir.staging())) {
            assertEquals(0, staging.count(), "staging emptied");
        }
    }

    /**
     * Update replaces the old version
     */
    @Test
    void updateReplacesTheOldVersion() throws Exception {
        stageSigned("shop.jar", manifest("shop", "1.0.0"), trusted);
        launch();
        stageSigned("shop-new.jar", manifest("shop", "1.1.0"), trusted);
        PluginLauncher.Result result = launch();

        assertEquals("1.1.0", record(result, "shop").version());
        try (Stream<Path> files = Files.list(dir.installed().resolve("shop"))) {
            assertEquals(List.of("shop-1.1.0.jar", "shop-1.1.0.jar.sig"), files.map(p -> p.getFileName().toString()).sorted().toList());
        }
    }

    /**
     * Unsigned needs the admins confirmation for exactly this jar
     */
    @Test
    void unsignedNeedsTheAdminsConfirmationForExactlyThisJar() throws Exception {
        stage("free.jar", manifest("free", "1.0.0"));
        PluginLauncher.Result first = launch();
        assertEquals(SignatureStatus.UNSIGNED, record(first, "free").signature());
        assertFalse(record(first, "free").loaded());
        assertTrue(has(record(first, "free").problems(), "confirm it in the plugin menu"));

        PluginLauncher.accept(dir, "free", true, API, BACKEND);
        PluginLauncher.Result second = launch();
        assertTrue(record(second, "free").loaded());
        assertTrue(has(record(second, "free").warnings(), "confirmed by an admin"));

        // The jar is replaced by another unsigned one: the confirmation does not carry over
        stage("free2.jar", manifest("free", "1.0.1"));
        PluginLauncher.Result third = launch();
        assertFalse(record(third, "free").loaded());

        PluginLauncher.accept(dir, "free", true, API, BACKEND);
        PluginLauncher.accept(dir, "free", false, API, BACKEND);
        assertFalse(record(launch(), "free").loaded(), "withdrawn");
    }

    /**
     * Unknown key tampered jar and broken signature
     */
    @Test
    void unknownKeyTamperedJarAndBrokenSignature() throws Exception {
        stageSigned("stranger.jar", manifest("stranger", "1.0.0"), PluginSignature.generateKeyPair());
        Path tampered = stageSigned("tampered.jar", manifest("tampered", "1.0.0"), trusted);
        try (OutputStream out = Files.newOutputStream(tampered, java.nio.file.StandardOpenOption.APPEND)) {
            // one byte more after signing
            out.write(0);
        }
        Path broken = stage("broken.jar", manifest("broken", "1.0.0"));
        Files.writeString(broken.resolveSibling("broken.jar.sig"), "garbage");

        PluginLauncher.Result result = launch();
        assertEquals(SignatureStatus.SIGNED_UNKNOWN_KEY, record(result, "stranger").signature());
        assertTrue(has(record(result, "stranger").problems(), "unknown key"));
        assertEquals(SignatureStatus.SIGNATURE_INVALID, record(result, "tampered").signature());
        assertTrue(has(record(result, "tampered").problems(), "WARNING"));
        assertEquals(SignatureStatus.SIGNATURE_INVALID, record(result, "broken").signature());
        assertTrue(has(record(result, "broken").warnings(), "unreadable"));
        assertEquals(List.of(), result.jars());
    }

    /**
     * A lost signature is noticed and needs confirmation
     */
    @Test
    void aLostSignatureIsNoticedAndNeedsConfirmation() throws Exception {
        stageSigned("shop.jar", manifest("shop", "1.0.0"), trusted);
        launch();
        // Someone replaces the jar by hand with an unsigned one of the same plugin
        Path installed = dir.installed().resolve("shop/shop-1.0.0.jar");
        Files.delete(installed.resolveSibling("shop-1.0.0.jar.sig"));
        PluginLauncher.Result result = launch();
        LaunchRecord r = record(result, "shop");
        assertEquals(SignatureStatus.SIGNATURE_LOST, r.signature());
        assertFalse(r.loaded());
        assertTrue(has(r.problems(), "was signed by a trusted key and is not any more"));

        // The trusted key is removed: the signature is lost too
        stageSigned("other.jar", manifest("other", "1.0.0"), trusted);
        launch();
        Files.delete(dir.trustedKeys().resolve("me.pub"));
        assertEquals(SignatureStatus.SIGNATURE_LOST, record(launch(), "other").signature());
    }

    /**
     * Bad jars stay in staging with a reason
     */
    @Test
    void badJarsStayInStagingWithAReason() throws Exception {
        stage("nomanifest.jar", null);
        stage("badid.jar", manifest("../../evil", "1.0.0"));
        Files.writeString(dir.staging().resolve("notazip.jar"), "hello");
        stageSigned("a.jar", manifest("twice", "1.0.0"), trusted);
        stageSigned("b.jar", manifest("twice", "2.0.0"), trusted);

        PluginLauncher.Result result = launch();
        var problems = result.state().stagingProblems();
        assertTrue(has(problems.get("nomanifest.jar"), "No fream-plugin.properties"));
        assertTrue(has(problems.get("badid.jar"), "Invalid id"));
        assertTrue(has(problems.get("notazip.jar"), "Not a readable jar"));
        assertTrue(has(problems.get("b.jar"), "Another jar in staging has the id twice"));
        assertTrue(Files.exists(dir.staging().resolve("badid.jar")), "left in staging");
        assertFalse(Files.exists(root.resolve("evil")), "nothing written outside the plugin folder");
        assertTrue(record(result, "twice").loaded(), "the first one is taken");
    }

    /**
     * Incompatible or missing dependencies are not loaded
     */
    @Test
    void incompatibleOrMissingDependenciesAreNotLoaded() throws Exception {
        stageSigned("new.jar", "id=too-new\nname=x\nversion=1.0.0\nrequiredApi=>=9.0.0\n", trusted);
        stageSigned("needs.jar", manifest("needs", "1.0.0", "dependency.unsigned-dep="), trusted);
        stage("dep.jar", manifest("unsigned-dep", "1.0.0"));
        stageSigned("base.jar", manifest("base", "1.0.0"), trusted);
        stageSigned("app.jar", manifest("app", "1.0.0", "dependency.base=>=1.0.0"), trusted);

        PluginLauncher.Result result = launch();
        assertTrue(has(record(result, "too-new").problems(), "Needs plugin API >=9.0.0"));
        assertTrue(has(record(result, "needs").problems(), "Needs plugin unsigned-dep, which is not loaded (see there)"));
        assertEquals(List.of("base", "app"), result.jars().stream().map(p -> p.getParent().getFileName().toString()).toList(),
                "dependencies first");
    }

    /**
     * Broken state file is kept aside and the start goes on
     */
    @Test
    void brokenStateFileIsKeptAsideAndTheStartGoesOn() throws Exception {
        Files.writeString(dir.stateFile(), "{ not json");
        stageSigned("shop.jar", manifest("shop", "1.0.0"), trusted);
        PluginLauncher.Result result = launch();
        assertTrue(record(result, "shop").loaded());
        assertTrue(has(result.state().warnings(), "state.json was unreadable"));
        try (Stream<Path> files = Files.list(dir.root())) {
            assertTrue(files.anyMatch(p -> p.getFileName().toString().startsWith("state.json.broken-")));
        }
        assertTrue(LaunchState.read(dir.stateFile()).plugins().containsKey("shop"), "a valid state was written");
    }

    /**
     * Invalid trusted key files are ignored with a warning
     */
    @Test
    void invalidTrustedKeyFilesAreIgnoredWithAWarning() throws Exception {
        Files.writeString(dir.trustedKeys().resolve("broken.pub"), "nonsense");
        stageSigned("shop.jar", manifest("shop", "1.0.0"), trusted);
        PluginLauncher.Result result = launch();
        assertTrue(record(result, "shop").loaded());
        assertTrue(has(result.state().warnings(), "broken.pub is invalid"));
    }

    /**
     * Dry run changes nothing
     */
    @Test
    void dryRunChangesNothing() throws Exception {
        stageSigned("shop.jar", manifest("shop", "1.0.0"), trusted);
        Files.delete(dir.staging().resolve("shop.jar.sig"));
        Files.deleteIfExists(dir.stateFile());
        PluginLauncher.Result result = PluginLauncher.prepare(dir, API, BACKEND, true);
        assertEquals(SignatureStatus.UNSIGNED, record(result, "shop").signature(), "what a restart would find");
        assertTrue(Files.exists(dir.staging().resolve("shop.jar")), "not moved");
        assertFalse(Files.exists(dir.stateFile()), "not written");
    }

    /**
     * Several jars in one folder use the newest
     */
    @Test
    void severalJarsInOneFolderUseTheNewest() throws Exception {
        stageSigned("shop.jar", manifest("shop", "1.0.0"), trusted);
        launch();
        // A second version copied in by hand
        Path second = stageSigned("x.jar", manifest("shop", "1.2.0"), trusted);
        Files.move(second, dir.installed().resolve("shop/manual.jar"));
        Files.move(second.resolveSibling("x.jar.sig"), dir.installed().resolve("shop/manual.jar.sig"));
        PluginLauncher.Result result = launch();
        assertEquals("1.2.0", record(result, "shop").version());
        assertTrue(has(result.state().warnings(), "holds 2 jars"));
    }

    /**
     * Jar in the wrong folder is not loaded
     */
    @Test
    void jarInTheWrongFolderIsNotLoaded() throws Exception {
        Path jar = stageSigned("x.jar", manifest("shop", "1.0.0"), trusted);
        Files.createDirectories(dir.installed().resolve("other"));
        Files.move(jar, dir.installed().resolve("other/x.jar"));
        Files.move(jar.resolveSibling("x.jar.sig"), dir.installed().resolve("other/x.jar.sig"));
        PluginLauncher.Result result = launch();
        assertTrue(has(record(result, "other").problems(), "but its id is shop"));
        assertEquals(List.of(), result.jars());
    }

    /**
     * Accepting unknown plugins fails
     */
    @Test
    void acceptingUnknownPluginsFails() throws Exception {
        launch();
        assertThrows(IllegalArgumentException.class, () -> PluginLauncher.accept(dir, "nope", true, API, BACKEND));
        stageSigned("shop.jar", manifest("shop", "1.0.0"), trusted);
        launch();
        Files.delete(dir.installed().resolve("shop/shop-1.0.0.jar"));
        assertThrows(IllegalArgumentException.class, () -> PluginLauncher.accept(dir, "shop", true, API, BACKEND), "jar gone");
        assertTrue(LaunchState.read(dir.stateFile()).confirmations().isEmpty());
    }

    /**
     * An unsigned jar can be confirmed while it is still in staging
     */
    @Test
    void anUnsignedJarCanBeConfirmedWhileItIsStillInStaging() throws Exception {
        stage("new.jar", manifest("fresh", "1.0.0"));
        LaunchRecord confirmed = PluginLauncher.accept(dir, "fresh", true, API, BACKEND);
        assertEquals(confirmed.sha256(), LaunchState.read(dir.stateFile()).confirmations().get("fresh"));
        assertTrue(Files.exists(dir.staging().resolve("new.jar")), "the check moved nothing");
        assertTrue(record(launch(), "fresh").loaded(), "loaded at the next start");
    }
}
