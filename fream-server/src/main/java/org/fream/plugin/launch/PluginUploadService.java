package org.fream.plugin.launch;

import org.fream.mediamanagement.FileUpload;
import org.fream.plugin.PluginManifest;
import org.fream.plugin.PluginSignature;
import org.fream.settings.SettingsServiceInterface;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Puts plugin jars, uploaded or downloaded from a repository into staging/: taken over by the next start, a jar
 * replaces an older staged jar of the same plugin, only jars with a readable fream-plugin.properties are accepted
 */
@Service
public class PluginUploadService {

    /**
     * Setting: largest plugin jar, MB
     */
    public static final String MAX_MB = "plugin_upload_max_mb";
    static final java.util.regex.Pattern STAGED_NAME = java.util.regex.Pattern.compile("[A-Za-z0-9][A-Za-z0-9._+-]{0,120}\\.jar(\\.sig)?");

    private final PluginLaunchService launchService;
    private final SettingsServiceInterface settings;

    public PluginUploadService(PluginLaunchService launchService, SettingsServiceInterface settings) {
        this.launchService = launchService;
        this.settings = settings;
    }

    /**
     * The staged jar
     */
    public record Staged(String fileName, PluginManifest manifest, boolean signed) {
    }

    /**
     * Upload limit
     * @return long bytes
     */
    public long maxBytes() {
        return Math.max(1, settings.getIntSetting(MAX_MB, 100)) * 1024L * 1024L;
    }

    /**
     * @param signature: FileUpload may be null
     * @throws IllegalArgumentException not a plugin jar, too large, broken signature file
     */
    public synchronized Staged stage(FileUpload jar, FileUpload signature) throws IOException {
        if (jar == null || jar.isEmpty()) {
            throw new IllegalArgumentException("No plugin jar");
        }
        try (InputStream in = jar.openStream()) {
            return stage(in, signature == null ? null : signature.openStream());
        }
    }

    /**
     * As {@link #stage(FileUpload, FileUpload)} from streams, repository downloads, closes the signature stream
     */
    public synchronized Staged stage(InputStream jar, InputStream signature) throws IOException {
        PluginDirectory dir = launchService.directory();
        dir.create();
        Path temp = dir.staging().resolve(".upload-" + UUID.randomUUID() + ".tmp");
        Path tempSig = null;
        try {
            copyLimited(jar, temp, maxBytes());
            List<String> problems = new ArrayList<>();
            Optional<PluginManifest> manifest = PluginLauncher.manifestOf(temp, problems);
            if (manifest.isEmpty()) {
                throw new IllegalArgumentException("Not a plugin jar: " + String.join("; ", problems));
            }
            if (signature != null) {
                tempSig = dir.staging().resolve(".upload-" + UUID.randomUUID() + ".sig.tmp");
                try (InputStream in = signature) {
                    copyLimited(in, tempSig, 64 * 1024);
                }
                try {
                    PluginSignature.read(tempSig);
                } catch (IOException e) {
                    throw new IllegalArgumentException("Broken signature file: " + e.getMessage());
                }
            }
            String id = manifest.get().id();
            removeStaged(dir, id);
            String version = manifest.get().version() == null ? "unknown" : manifest.get().version().replaceAll("[^0-9A-Za-z.+-]", "_");
            String fileName = id + "-" + version + ".jar";
            Files.move(temp, dir.staging().resolve(fileName), StandardCopyOption.REPLACE_EXISTING);
            if (tempSig != null) {
                Files.move(tempSig, dir.staging().resolve(fileName + PluginSignature.SUFFIX), StandardCopyOption.REPLACE_EXISTING);
            }
            return new Staged(fileName, manifest.get(), tempSig != null);
        } finally {
            Files.deleteIfExists(temp);
            if (tempSig != null) Files.deleteIfExists(tempSig);
        }
    }

    /**
     * Removes a staged jar, and its signature by file name. @return false if there was none
     */
    public synchronized boolean removeStagedFile(String fileName) throws IOException {
        if (fileName == null || !STAGED_NAME.matcher(fileName).matches()) {
            throw new IllegalArgumentException("Invalid file name: " + fileName);
        }
        Path staging = launchService.directory().staging();
        String jarName = fileName.endsWith(PluginSignature.SUFFIX) ? fileName.substring(0, fileName.length() - 4) : fileName;
        boolean removed = Files.deleteIfExists(staging.resolve(jarName));
        Files.deleteIfExists(staging.resolve(jarName + PluginSignature.SUFFIX));
        return removed;
    }

    /**
     * Staged jars with their manifests, null if unreadable
     */
    public synchronized List<Staged> staged() throws IOException {
        Path staging = launchService.directory().staging();
        List<Staged> result = new ArrayList<>();
        if (!Files.isDirectory(staging)) return result;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(staging, "*.jar")) {
            for (Path jar : files) {
                PluginManifest manifest = PluginLauncher.manifestOf(jar, new ArrayList<>()).orElse(null);
                result.add(new Staged(jar.getFileName().toString(), manifest,
                        Files.exists(jar.resolveSibling(jar.getFileName() + PluginSignature.SUFFIX))));
            }
        }
        result.sort(java.util.Comparator.comparing(Staged::fileName));
        return result;
    }

    /**
     * Helper Method: Deletes staged jars of a plugin
     * @param dir: PluginDirectory
     * @param id: String plugin
     */
    private static void removeStaged(PluginDirectory dir, String id) throws IOException {
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir.staging(), "*.jar")) {
            for (Path jar : files) {
                Optional<PluginManifest> m = PluginLauncher.manifestOf(jar, new ArrayList<>());
                if (m.isPresent() && id.equals(m.get().id())) {
                    Files.deleteIfExists(jar);
                    Files.deleteIfExists(jar.resolveSibling(jar.getFileName() + PluginSignature.SUFFIX));
                }
            }
        }
    }

    /**
     * Helper Method: Copies a stream up to a size
     * @param in: InputStream
     * @param target: Path
     * @param max: long bytes
     * @throws IOException too large or write failed
     */
    private static void copyLimited(InputStream in, Path target, long max) throws IOException {
        long total = 0;
        byte[] buffer = new byte[64 * 1024];
        try (OutputStream out = Files.newOutputStream(target)) {
            int read;
            while ((read = in.read(buffer)) > 0) {
                total += read;
                if (total > max) {
                    throw new IllegalArgumentException("File larger than " + (max / 1024 / 1024 > 0 ? max / 1024 / 1024 + " MB" : max + " bytes"));
                }
                out.write(buffer, 0, read);
            }
        }
    }
}
