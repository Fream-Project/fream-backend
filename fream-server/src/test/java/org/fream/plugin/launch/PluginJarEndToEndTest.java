package org.fream.plugin.launch;

import org.fream.FreamApplication;
import org.fream.plugin.PluginRegistry;
import org.fream.plugin.PluginSignature;
import org.fream.plugin.PluginState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ConfigurableApplicationContext;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A real plugin jar from source to HTTP: compiled at test time, so it is NOT on the test classpath, packed, signed,
 * put into staging and loaded by the same start code as main
 */
class PluginJarEndToEndTest {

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
        if (context != null) {
            context.close();
        }
        Thread.currentThread().setContextClassLoader(originalLoader);
    }

    /**
     * Helper Method: Classpath of the tests for the compiler
     * @return String classpath
     */
    private static String testClasspath() {
        String surefire = System.getProperty("surefire.test.class.path");
        return surefire != null && !surefire.isBlank() ? surefire : System.getProperty("java.class.path");
    }

    /**
     * Compiles a plugin with the given id and greeting into a jar, with directory entries, as Maven builds them
     */
    private Path buildPlugin(String id, String version, String greeting) throws IOException {
        String pkg = "org.fream.plugins." + id.replace('-', '_');
        Path src = tmp.resolve("src-" + id);
        Path classes = tmp.resolve("classes-" + id);
        Path pkgDir = src.resolve(pkg.replace('.', '/'));
        Files.createDirectories(pkgDir);
        Files.createDirectories(classes);
        Files.writeString(pkgDir.resolve("JarPlugin.java"), """
                package %s;
                import org.fream.plugin.FreamPlugin;
                import org.fream.plugin.PluginDescriptor;
                @org.springframework.stereotype.Component
                public class JarPlugin implements FreamPlugin {
                    public PluginDescriptor descriptor() {
                        return PluginDescriptor.builder("%s", "Jar plugin", "%s").requiredApi(">=0.1.0").build();
                    }
                }
                """.formatted(pkg, id, version));
        Files.writeString(pkgDir.resolve("JarController.java"), """
                package %s;
                @org.springframework.web.bind.annotation.RestController
                public class JarController {
                    @org.springframework.web.bind.annotation.GetMapping("/api/plugins/%s/hello")
                    public String hello() { return "%s"; }
                }
                """.formatted(pkg, id, greeting));
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        List<String> args = new ArrayList<>(List.of("-proc:none", "-classpath", testClasspath(), "-d", classes.toString()));
        try (Stream<Path> files = Files.walk(src)) {
            files.filter(p -> p.toString().endsWith(".java")).forEach(p -> args.add(p.toString()));
        }
        assertEquals(0, compiler.run(null, null, null, args.toArray(String[]::new)), "plugin source must compile");

        Path jar = dir.staging().resolve(id + ".jar");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(jar)); Stream<Path> files = Files.walk(classes)) {
            zip.putNextEntry(new ZipEntry("fream-plugin.properties"));
            zip.write(("id=" + id + "\nname=Jar plugin\nversion=" + version + "\nrequiredApi=>=0.1.0\n").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (Path p : files.sorted().toList()) {
                if (p.equals(classes)) continue;
                String name = classes.relativize(p).toString().replace(File.separatorChar, '/');
                if (Files.isDirectory(p)) {
                    zip.putNextEntry(new ZipEntry(name + "/"));
                } else {
                    zip.putNextEntry(new ZipEntry(name));
                    zip.write(Files.readAllBytes(p));
                }
                zip.closeEntry();
            }
        }
        return jar;
    }

    /**
     * Helper Method: Starts the server
     */
    private void start() {
        context = FreamApplication.start(new String[]{
                "--server.port=0",
                "--spring.datasource.url=jdbc:h2:mem:e2e-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1",
                "--app.jwt.secret-file=" + tmp.resolve("jwt.secret"),
                "--spring.main.banner-mode=off",
        }, dir);
    }

    private org.fream.testsupport.TestLogin.Login login;

    /**
     * Helper Method: GET on the started server
     * @param path: String path
     * @return HttpResponse answer
     */
    private HttpResponse<String> get(String path) throws Exception {
        String port = context.getEnvironment().getProperty("local.server.port");
        if (login == null) login = org.fream.testsupport.TestLogin.newUser(context);
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                        .header("Authorization", login.header()).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    /**
     * Signed plugin jar is loaded and answers
     */
    @Test
    void signedPluginJarIsLoadedAndAnswers() throws Exception {
        Path jar = buildPlugin("jar-demo", "1.0.0", "hello from a jar");
        PluginSignature.sign(jar, keys.getPrivate(), keys.getPublic());
        assertFalse(isOnTestClasspath("org.fream.plugins.jar_demo.JarPlugin"), "really only in the jar");

        start();

        PluginRegistry registry = context.getBean(PluginRegistry.class);
        assertEquals(PluginState.ENABLED, registry.find("jar-demo").orElseThrow().state());
        HttpResponse<String> response = get("/api/plugins/jar-demo/hello");
        assertEquals(200, response.statusCode());
        assertEquals("hello from a jar", response.body());
        assertTrue(Files.exists(dir.installed().resolve("jar-demo/jar-demo-1.0.0.jar")));
        PluginBootstrap.Launch launch = context.getBean(PluginBootstrap.Launch.class);
        assertTrue(launch.result().state().plugins().get("jar-demo").loaded());
    }

    /**
     * Unsigned plugin jar is not loaded at all
     */
    @Test
    void unsignedPluginJarIsNotLoadedAtAll() throws Exception {
        buildPlugin("jar-unsigned", "1.0.0", "should not answer");
        start();

        PluginRegistry registry = context.getBean(PluginRegistry.class);
        assertTrue(registry.find("jar-unsigned").isEmpty(), "its code was never loaded");
        assertEquals(404, get("/api/plugins/jar-unsigned/hello").statusCode());
        LaunchRecord record = context.getBean(PluginBootstrap.Launch.class).result().state().plugins().get("jar-unsigned");
        assertNotNull(record);
        assertEquals(SignatureStatus.UNSIGNED, record.signature());
    }

    /**
     * Descriptor that contradicts the manifest is rejected
     */
    @Test
    void descriptorThatContradictsTheManifestIsRejected() throws Exception {
        // Code says 1.0.0, the manifest says 2.0.0
        Path jar = buildPlugin("jar-liar", "1.0.0", "x");
        Path fixed = tmp.resolve("liar.jar");
        try (var in = new java.util.zip.ZipFile(jar.toFile()); var out = new ZipOutputStream(Files.newOutputStream(fixed))) {
            for (var e : java.util.Collections.list(in.entries())) {
                out.putNextEntry(new ZipEntry(e.getName()));
                if (e.getName().equals("fream-plugin.properties")) {
                    out.write("id=jar-liar\nname=x\nversion=2.0.0\nrequiredApi=>=0.1.0\n".getBytes(StandardCharsets.UTF_8));
                } else if (!e.isDirectory()) {
                    out.write(in.getInputStream(e).readAllBytes());
                }
                out.closeEntry();
            }
        }
        Files.move(fixed, jar, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        PluginSignature.sign(jar, keys.getPrivate(), keys.getPublic());
        start();

        var info = context.getBean(PluginRegistry.class).find("jar-liar").orElseThrow();
        assertEquals(PluginState.REJECTED, info.state());
        assertTrue(info.problems().getFirst().contains("differs from the fream-plugin.properties"), info.problems().toString());
        assertEquals(404, get("/api/plugins/jar-liar/hello").statusCode());
    }

    /**
     * Helper Method: Class loadable from the test classpath
     * @param className: String class name
     * @return boolean true if found
     */
    private static boolean isOnTestClasspath(String className) {
        try {
            Class.forName(className);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }
}
