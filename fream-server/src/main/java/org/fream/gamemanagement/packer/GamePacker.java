package org.fream.gamemanagement.packer;

import org.fream.gamemanagement.GamePackerInterface;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * {@link GamePackerInterface} over fream-packer.sh, which the build copies from the repository root into
 * the jar, packer/fream-packer.sh, the script is written to a temporary file once and run with bash
 */
@Slf4j
@Service
public class GamePacker implements GamePackerInterface {

    static final String SCRIPT_RESOURCE = "/packer/fream-packer.sh";
    static final List<String> TOOLS = List.of("bash", "tar", "gzip", "split", "sha256sum", "find", "awk", "wc", "cat");
    private static final Pattern CHUNK_SIZE = Pattern.compile("[1-9][0-9]{0,11}[MG]?");
    private static final int KEPT_LINES = 20;

    private Path script;

    /**
     * Packs a folder with fream-packer.sh
     * @param source: Path folder with the game
     * @param target: Path empty or new folder for the chunks
     * @param chunkSize: String e.g. 50M, null for default
     * @param tmpDir: Path for temporary files, null for the system one
     * @param output: Consumer for the script lines, may be null
     */
    @Override
    public void pack(Path source, Path target, String chunkSize, Path tmpDir, Consumer<String> output)
            throws IOException, InterruptedException {
        String size = chunkSize == null || chunkSize.isBlank() ? DEFAULT_CHUNK_SIZE : chunkSize.trim();
        if (!CHUNK_SIZE.matcher(size).matches()) {
            throw new IllegalArgumentException("Invalid chunk size " + size + " (e.g. 50M, 1G or bytes)");
        }
        if (source == null || !Files.isDirectory(source)) {
            throw new IllegalArgumentException("Source folder not found: " + source);
        }
        if (target == null) throw new IllegalArgumentException("No target folder");
        if (Files.exists(target)) {
            if (!Files.isDirectory(target)) throw new IllegalArgumentException("Target is a file: " + target);
            try (Stream<Path> entries = Files.list(target)) {
                if (entries.findAny().isPresent()) throw new IllegalArgumentException("Target folder is not empty: " + target);
            }
        }
        Files.createDirectories(target);
        if (tmpDir != null) Files.createDirectories(tmpDir);
        run(List.of("pack", source.toAbsolutePath().toString(), target.toAbsolutePath().toString(), size), tmpDir, output);
    }

    /**
     * Checks a packed folder with fream-packer.sh
     * @param packed: Path packed folder
     * @param output: Consumer for the script lines, may be null
     */
    @Override
    public void verify(Path packed, Consumer<String> output) throws IOException, InterruptedException {
        if (packed == null || !Files.isDirectory(packed)) {
            throw new IllegalArgumentException("Folder not found: " + packed);
        }
        run(List.of("check", packed.toAbsolutePath().toString()), null, output);
    }

    /**
     * Programs of TOOLS not found in PATH
     * @return List of missing programs
     */
    @Override
    public List<String> missingTools() {
        List<String> missing = new ArrayList<>();
        String path = System.getenv().getOrDefault("PATH", "/usr/bin:/bin");
        for (String tool : TOOLS) {
            boolean found = Stream.of(path.split(java.io.File.pathSeparator))
                    .filter(dir -> !dir.isBlank())
                    .map(dir -> Path.of(dir, tool))
                    .anyMatch(Files::isExecutable);
            if (!found) missing.add(tool);
        }
        return missing;
    }

    /**
     * Helper Method: Runs the script and passes its lines on
     * @param arguments: List of script arguments
     * @param tmpDir: Path for temporary files, null for the system one
     * @param output: Consumer for the script lines, may be null
     */
    private void run(List<String> arguments, Path tmpDir, Consumer<String> output) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>();
        command.add("bash");
        command.add(script().toString());
        command.addAll(arguments);
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
        Map<String, String> env = builder.environment();
        if (tmpDir != null) env.put("FREAM_TMPDIR", tmpDir.toAbsolutePath().toString());
        Process process = builder.start();
        Deque<String> last = new ArrayDeque<>();
        // The output is read beside: waiting for the process can be interrupted, reading a line cannot
        Thread reader = Thread.ofVirtual().start(() -> {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = in.readLine()) != null) {
                    synchronized (last) {
                        if (last.size() == KEPT_LINES) last.removeFirst();
                        last.addLast(line);
                    }
                    if (output != null) {
                        try {
                            output.accept(line);
                        } catch (RuntimeException e) {
                            log.warn("Packer output consumer failed", e);
                        }
                    }
                }
            } catch (IOException e) {
                // the process ended or was stopped
            }
        });
        int code;
        try {
            code = process.waitFor();
            reader.join();
        } catch (InterruptedException e) {
            stop(process);
            throw e;
        }
        if (code != 0) {
            String tail;
            synchronized (last) {
                tail = String.join(" | ", last);
            }
            throw new PackerException("fream-packer.sh " + arguments.getFirst() + " failed (exit " + code + "): " + tail);
        }
    }

    /**
     * Ends the script and everything it started, tar, split
     */
    private static void stop(Process process) {
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
    }

    /**
     * Helper Method: Packer script copied out of the jar once
     * @return Path of the script
     */
    private synchronized Path script() throws IOException {
        if (script != null && Files.isRegularFile(script)) return script;
        try (InputStream in = GamePacker.class.getResourceAsStream(SCRIPT_RESOURCE)) {
            if (in == null) throw new IOException("fream-packer.sh is missing in the server (" + SCRIPT_RESOURCE + ")");
            Path dir = Files.createTempDirectory("fream-packer");
            Path file = dir.resolve("fream-packer.sh");
            Files.copy(in, file);
            file.toFile().deleteOnExit();
            dir.toFile().deleteOnExit();
            script = file;
            return file;
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }
}
