package org.fream.plugin.client;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * fream-client/plugin.json: what a client part may declare, and everything that gets it rejected
 */
class ClientManifestTest {

    @TempDir
    Path tmp;

    /**
     * Helper Method: Client folder with manifest and files
     * @param json: String manifest
     * @param files: String array file names
     * @return Path folder
     */
    private Path plugin(String json, String... files) throws IOException {
        Path root = Files.createTempDirectory(tmp, "p");
        Path client = root.resolve("fream-client");
        Files.createDirectories(client);
        if (json != null) Files.writeString(client.resolve("plugin.json"), json);
        for (String f : files) {
            Path file = client.resolve(f);
            Files.createDirectories(file.getParent());
            Files.writeString(file, "x");
        }
        return root;
    }

    /**
     * Helper Method: Problems of a client folder
     * @param json: String manifest
     * @param files: String array file names
     * @return List of problems
     */
    private List<String> problems(String json, String... files) throws IOException {
        List<String> problems = new ArrayList<>();
        ClientManifest.read(plugin(json, files), problems, ClientManifest.Limits.DEFAULT);
        return problems;
    }

    /**
     * Helper Method: Client folder is rejected with a problem
     * @param part: String expected text
     * @param json: String manifest
     * @param files: String array file names
     */
    private void rejected(String part, String json, String... files) throws IOException {
        List<String> p = problems(json, files);
        assertTrue(p.stream().anyMatch(x -> x.contains(part)), "expected '" + part + "' in " + p);
    }

    /**
     * A complete manifest is accepted
     */
    @Test
    void aCompleteManifestIsAccepted() throws IOException {
        List<String> problems = new ArrayList<>();
        ClientManifest m = ClientManifest.read(plugin("""
                {"level":"theme","title":{"en":"Shop"},"pages":{"page":"p.html","gamePanel":"sub/g.html","settings":"s.html",
                 "overlay":"o.html","background":"b.html"},"theme":"skin.css","network":["https://api.example.org","http://10.0.0.5:8096","*"],
                 "unknownField":1}""", "p.html", "sub/g.html", "s.html", "o.html", "b.html", "skin.css"), problems, ClientManifest.Limits.DEFAULT);
        assertEquals(List.of(), problems);
        assertNotNull(m);
        assertEquals(1, m.levelRank());
        assertEquals(5, m.pages().size());
        assertEquals(Map.of("en", "Shop"), m.title());
    }

    /**
     * A UI plugin needs only its script
     */
    @Test
    void aUiPluginNeedsOnlyItsScript() throws IOException {
        assertEquals(List.of(), problems("{\"level\":\"ui\",\"script\":\"ui.mjs\"}", "ui.mjs"));
        assertEquals(List.of(), problems("{\"level\":\"ui\",\"script\":\"js/ui.js\",\"theme\":\"t.css\"}", "js/ui.js", "t.css"));
    }

    /**
     * Native programs per platform
     */
    @Test
    void nativeProgramsPerPlatform() throws IOException {
        List<String> problems = new ArrayList<>();
        Path root = plugin("{\"level\":\"native\",\"script\":\"ui.js\",\"native\":{\"linux-x86_64\":\"bin/helper\",\"windows-x86_64\":\"bin/helper.exe\"}}",
                "ui.js", "bin/helper", "bin/helper.exe");
        ClientManifest m = ClientManifest.read(root, problems, ClientManifest.Limits.DEFAULT);
        assertEquals(List.of(), problems);
        assertEquals(2, m.nativePrograms().size());
        Map<String, String> sums = m.nativeChecksums(root);
        assertEquals(64, sums.get("linux-x86_64").length());
        assertEquals(sums.get("linux-x86_64"), sums.get("windows-x86_64"), "same content 'x', same checksum");

        rejected("needs at least one program", "{\"level\":\"native\",\"script\":\"ui.js\"}", "ui.js");
        rejected("unknown platform", "{\"level\":\"native\",\"script\":\"ui.js\",\"native\":{\"amiga-68k\":\"bin/h\"}}", "ui.js", "bin/h");
        rejected("is missing in", "{\"level\":\"native\",\"script\":\"ui.js\",\"native\":{\"linux-x86_64\":\"bin/none\"}}", "ui.js");
        rejected("is missing in", "{\"level\":\"native\",\"script\":\"ui.js\",\"native\":{\"linux-x86_64\":\"../../evil\"}}", "ui.js");
        rejected("need level native", "{\"level\":\"ui\",\"script\":\"ui.js\",\"native\":{\"linux-x86_64\":\"bin/h\"}}", "ui.js", "bin/h");
        Path big = plugin("{\"level\":\"native\",\"script\":\"ui.js\",\"native\":{\"linux-x86_64\":\"big\"}}", "ui.js");
        Files.write(big.resolve("fream-client/big"), new byte[(int) ClientManifest.Limits.DEFAULT.nativeBytes() + 1]);
        List<String> bigProblems = new ArrayList<>();
        ClientManifest.read(big, bigProblems, ClientManifest.Limits.DEFAULT);
        assertTrue(bigProblems.stream().anyMatch(x -> x.contains("larger than 40 MB")), bigProblems.toString());
        List<String> raised = new ArrayList<>();
        ClientManifest.read(big, raised, new ClientManifest.Limits(100L << 20, 41L << 20));
        assertEquals(List.of(), raised, "a higher setting accepts the program");
    }

    /**
     * Broken manifests are rejected
     */
    @Test
    void brokenManifestsAreRejected() throws IOException {
        rejected("is missing", null);
        rejected("not readable", "{ nope");
        rejected("level must be", "{\"pages\":{\"page\":\"p.html\"}}", "p.html");
        rejected("level must be", "{\"level\":\"god\",\"pages\":{\"page\":\"p.html\"}}", "p.html");
        rejected("needs a script", "{\"level\":\"ui\",\"pages\":{\"page\":\"p.html\"}}", "p.html");
        rejected("needs at least level ui", "{\"level\":\"theme\",\"script\":\"ui.js\"}", "ui.js");
        rejected("(a .js / .mjs file) is missing", "{\"level\":\"ui\",\"script\":\"ui.ts\"}", "ui.ts");
        rejected("(a .js / .mjs file) is missing", "{\"level\":\"ui\",\"script\":\"none.js\"}");
        rejected("(a .js / .mjs file) is missing", "{\"level\":\"ui\",\"script\":\"../ui.js\"}", "ui.js");
        rejected("needs at least one program", "{\"level\":\"native\",\"pages\":{\"page\":\"p.html\"}}", "p.html");
        rejected("nothing to show", "{\"level\":\"sandbox\"}");
        rejected("unknown page slot", "{\"level\":\"sandbox\",\"pages\":{\"sidebar\":\"p.html\"}}", "p.html");
        rejected("is missing in", "{\"level\":\"sandbox\",\"pages\":{\"page\":\"missing.html\"}}");
        for (String evil : new String[]{"../secret.html", "/etc/passwd", "a\\\\b.html", "c:x.html", "./p.html", "a//b.html"}) {
            rejected("is missing in", "{\"level\":\"sandbox\",\"pages\":{\"page\":\"" + evil + "\"}}", "p.html");
        }
        rejected("needs at least level theme", "{\"level\":\"sandbox\",\"theme\":\"t.css\"}", "t.css");
        rejected("a .css file", "{\"level\":\"theme\",\"theme\":\"t.js\"}", "t.js");
        rejected("a .css file", "{\"level\":\"theme\",\"theme\":\"none.css\"}");
        for (String bad : new String[]{"api.example.org", "https://api.example.org/path", "ftp://x.org", "https://user@x.org", "https://x.org?q=1", "**"}) {
            rejected("network entry", "{\"level\":\"sandbox\",\"pages\":{\"page\":\"p.html\"},\"network\":[\"" + bad + "\"]}", "p.html");
        }
    }

    /**
     * The client files are collected without anything outside the folder
     */
    @Test
    void theClientFilesAreCollectedWithoutAnythingOutsideTheFolder() throws IOException {
        Path root = plugin("{}", "a.html", "js/b.js");
        Files.writeString(root.resolve("secret.txt"), "no");
        Map<String, byte[]> files = ClientManifest.clientFiles(root, ClientManifest.Limits.DEFAULT.clientBytes());
        assertEquals(List.of("a.html", "js/b.js", "plugin.json"), List.copyOf(files.keySet()));
        assertTrue(ClientManifest.clientFiles(Files.createTempDirectory(tmp, "empty"), 1).isEmpty());
        Files.write(root.resolve("fream-client/huge.bin"), new byte[2048]);
        IOException e = assertThrows(IOException.class, () -> ClientManifest.clientFiles(root, 1024));
        assertTrue(e.getMessage().contains(ClientManifest.Limits.CLIENT_MAX_MB), e.getMessage());
        assertEquals(4, ClientManifest.clientFiles(root, 1L << 20).size(), "a higher limit sends all files");
    }
}
