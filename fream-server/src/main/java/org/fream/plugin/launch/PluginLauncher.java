package org.fream.plugin.launch;

import org.fream.plugin.PluginChecks;
import org.fream.plugin.PluginManifest;
import org.fream.plugin.PluginSignature;
import org.fream.plugin.SemVer;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.time.Instant;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Decides BEFORE Spring starts which plugin jars are put on the classpath: takes over jars from staging, checks
 * signatures against the trusted keys and confirmations of the admin, checks the manifests, versions, dependencies
 * and writes the result to state.json, plugin code is never run here
 */
public final class PluginLauncher {

    /**
     * @param jars: List<Path> jars to load, dependencies first
     * @param state: LaunchState the decision, also written to state.json unless it was a dry run
     */
    public record Result(List<Path> jars, LaunchState state) {
    }

    /**
     * Jar found by the launcher
     * @param installedNow: boolean taken over from staging in this start
     */
    private record Found(String id, Path jar, PluginManifest manifest, List<String> problems, boolean installedNow) {
    }

    private PluginLauncher() {
    }

    /**
     * @param dryRun: boolean only look: nothing is moved or written, the plugin menu's check before a restart
     */
    public static Result prepare(PluginDirectory dir, SemVer apiVersion, Optional<SemVer> backendVersion, boolean dryRun)
            throws IOException {
        if (!dryRun) {
            dir.create();
        }
        LaunchState previous = LaunchState.read(dir.stateFile());
        List<String> warnings = new ArrayList<>(previous.warnings().stream().filter(w -> w.startsWith("state.json was unreadable")).toList());
        Map<String, PublicKey> trusted = trustedKeys(dir, warnings);

        // Uninstalled by an admin: removed before anything is loaded, a dry run only leaves them out
        java.util.Set<String> removed = new java.util.HashSet<>(previous.pendingRemoval());
        if (!dryRun) {
            for (String id : removed) {
                if (PluginChecks.ID.matcher(id).matches()) {
                    deleteRecursively(dir.installed().resolve(id));
                }
            }
        }
        Map<String, List<String>> stagingProblems = new LinkedHashMap<>();
        Map<String, Found> found = new LinkedHashMap<>();
        java.util.Set<String> takenOver = new java.util.HashSet<>();
        List<Found> staged = takeOverStaging(dir, stagingProblems, dryRun, takenOver);
        for (Found f : installed(dir, warnings, takenOver)) {
            if (!(dryRun && removed.contains(f.id()))) {
                found.put(f.id(), f);
            }
        }
        for (Found f : staged) {
            // dry run, a staged jar replaces the installed one of the same id
            found.put(f.id(), f);
        }

        Map<String, LaunchRecord> records = new LinkedHashMap<>();
        List<PluginChecks.Candidate> candidates = new ArrayList<>();
        for (Found f : found.values()) {
            LaunchRecord before = previous.plugins().get(f.id());
            String sha = PluginSignature.sha256Hex(f.jar());
            List<String> problems = new ArrayList<>(f.problems());
            List<String> recordWarnings = new ArrayList<>();
            String signedBy = null;
            String trustedKeyName = null;
            SignatureStatus status;
            Path sigFile = f.jar().resolveSibling(f.jar().getFileName() + PluginSignature.SUFFIX);
            if (!Files.exists(sigFile)) {
                status = SignatureStatus.UNSIGNED;
            } else {
                try {
                    PluginSignature.SignatureFile sig = PluginSignature.read(sigFile);
                    signedBy = sig.keyFingerprint();
                    Map.Entry<String, PublicKey> key = trusted.entrySet().stream()
                            .filter(e -> PluginSignature.fingerprint(e.getValue()).equals(sig.keyFingerprint()))
                            .findFirst().orElse(null);
                    if (key == null) {
                        status = SignatureStatus.SIGNED_UNKNOWN_KEY;
                    } else if (PluginSignature.verify(sha, sig.signature(), key.getValue())) {
                        status = SignatureStatus.SIGNED_TRUSTED;
                        trustedKeyName = key.getKey();
                    } else {
                        status = SignatureStatus.SIGNATURE_INVALID;
                    }
                } catch (IOException e) {
                    status = SignatureStatus.SIGNATURE_INVALID;
                    recordWarnings.add("Signature file unreadable: " + e.getMessage());
                }
            }
            String lastTrustedKey = before == null ? null : before.lastTrustedKey();
            if (status != SignatureStatus.SIGNED_TRUSTED && lastTrustedKey != null) {
                recordWarnings.add("Was signed by a trusted key before (" + shortKey(lastTrustedKey) + "), now: " + status);
                status = SignatureStatus.SIGNATURE_LOST;
            }
            if (status == SignatureStatus.SIGNED_TRUSTED) {
                if (lastTrustedKey != null && !lastTrustedKey.equals(signedBy)) {
                    recordWarnings.add("Now signed by another trusted key (" + trustedKeyName + ")");
                }
                lastTrustedKey = signedBy;
            }
            String accepted = previous.confirmations().get(f.id());
            boolean trustOk = status == SignatureStatus.SIGNED_TRUSTED || sha.equals(accepted);
            if (!trustOk) {
                problems.add(switch (status) {
                    case UNSIGNED -> "Not signed: confirm it in the plugin menu to load it";
                    case SIGNED_UNKNOWN_KEY -> "Signed by an unknown key (" + shortKey(signedBy)
                            + "): add the key to the trusted keys or confirm the plugin in the plugin menu";
                    case SIGNATURE_INVALID -> "WARNING: the signature does not match the jar (changed after signing?)."
                            + " Only load it if you know why";
                    case SIGNATURE_LOST -> "WARNING: this plugin was signed by a trusted key and is not any more."
                            + " Only load it if you know why";
                    case SIGNED_TRUSTED -> throw new IllegalStateException();
                });
            } else if (status != SignatureStatus.SIGNED_TRUSTED) {
                recordWarnings.add("Loaded without trusted signature (" + status + ", confirmed by an admin)");
            }
            records.put(f.id(), new LaunchRecord(f.id(), f.manifest() == null ? null : f.manifest().name(),
                    f.manifest() == null ? null : f.manifest().version(), dir.root().relativize(f.jar()).toString(),
                    sha, status, signedBy, trustedKeyName, lastTrustedKey, accepted, false, problems, recordWarnings,
                    f.installedNow()));
            if (problems.isEmpty() && f.manifest() != null) {
                // Code rules, classes / entities: checked by reflection without running anything
                List<String> codeProblems = checkCode(f, found);
                if (!codeProblems.isEmpty()) {
                    records.put(f.id(), records.get(f.id()).loaded(false, codeProblems));
                    continue;
                }
                candidates.add(new PluginChecks.Candidate(f.manifest().toDescriptor(),
                        PluginChecks.packageOf(f.id()) + ".PluginManifest", List.of(), List.of()));
            }
        }

        // Manifest checks, ids, versions, dependencies among the plugins that may be loaded
        PluginChecks.Result checks = PluginChecks.check(candidates, apiVersion, backendVersion);
        List<Path> jars = new ArrayList<>();
        for (String id : checks.order()) {
            LaunchRecord r = records.get(id);
            records.put(id, r.loaded(true, r.problems()));
            jars.add(found.get(id).jar());
        }
        checks.problems().forEach((id, problems) -> {
            LaunchRecord r = records.get(id);
            if (r == null) return;
            List<String> all = new ArrayList<>(r.problems());
            for (String p : problems) {
                all.add(explainMissing(p, records));
            }
            records.put(id, r.loaded(false, all));
        });

        // Confirmations stay as long as the plugin is there, one of a removed plugin goes with it
        Map<String, String> confirmations = new LinkedHashMap<>(previous.confirmations());
        if (!dryRun) {
            confirmations.keySet().removeIf(id -> !records.containsKey(id));
        }
        LaunchState state = new LaunchState(records, stagingProblems, warnings, Instant.now().toString(),
                dryRun ? previous.pendingRemoval() : List.of(), confirmations);
        if (!dryRun) {
            state.write(dir.stateFile());
        }
        return new Result(jars, state);
    }

    /**
     * Class names and entities of a jar, {@link org.fream.plugin.PluginCodeRules}, classes are loaded without
     * initialisation in a throw-away class loader that also sees the other plugin jars, superclasses of dependencies
     */
    private static List<String> checkCode(Found f, Map<String, Found> all) {
        List<String> problems = new ArrayList<>();
        List<String> classNames = new ArrayList<>();
        try (ZipFile zip = new ZipFile(f.jar().toFile())) {
            for (ZipEntry e : java.util.Collections.list(zip.entries())) {
                if (!e.isDirectory() && e.getName().endsWith(".class") && !e.getName().endsWith("module-info.class")
                        && !e.getName().startsWith("META-INF/")) {
                    classNames.add(e.getName().substring(0, e.getName().length() - 6).replace('/', '.'));
                }
            }
        } catch (IOException e) {
            return List.of("Not a readable jar: " + e.getMessage());
        }
        problems.addAll(org.fream.plugin.PluginCodeRules.checkClassNames(classNames, f.id()));
        if (!problems.isEmpty()) {
            return problems;
        }
        List<java.net.URL> urls = new ArrayList<>();
        try {
            urls.add(f.jar().toUri().toURL());
            for (Found other : all.values()) {
                if (other != f) urls.add(other.jar().toUri().toURL());
            }
        } catch (java.net.MalformedURLException e) {
            return List.of(e.toString());
        }
        String own = org.fream.plugin.PluginChecks.packageOf(f.id()) + ".";
        try (java.net.URLClassLoader loader = new java.net.URLClassLoader("plugin-check", urls.toArray(java.net.URL[]::new),
                PluginLauncher.class.getClassLoader())) {
            for (String name : classNames) {
                if (!name.startsWith(own)) continue;
                try {
                    Class<?> type = Class.forName(name, false, loader);
                    problems.addAll(org.fream.plugin.PluginCodeRules.checkEntity(type, f.id()));
                } catch (Throwable e) {
                    problems.add("Class " + name + " cannot be loaded: " + e);
                }
            }
        } catch (IOException e) {
            problems.add(e.toString());
        }
        return problems;
    }

    /**
     * "not installed" is misleading for a plugin that is installed but not loaded, e.g. unsigned
     */
    private static String explainMissing(String problem, Map<String, LaunchRecord> records) {
        for (LaunchRecord r : records.values()) {
            if (problem.equals("Needs plugin " + r.id() + ", which is not installed")) {
                return "Needs plugin " + r.id() + ", which is not loaded (see there)";
            }
        }
        return problem;
    }

    /**
     * Admin's confirmation to load a plugin that is not, trusted signed: for exactly the jar the next start would
     * take, also a jar still in staging, accept=false withdraws it
     * @throws IllegalArgumentException if the next start would find no such plugin
     */
    public static LaunchRecord accept(PluginDirectory dir, String pluginId, boolean accept, SemVer apiVersion,
                                      Optional<SemVer> backendVersion) throws IOException {
        LaunchRecord next = prepare(dir, apiVersion, backendVersion, true).state().plugins().get(pluginId);
        if (next == null) {
            throw new IllegalArgumentException("Unknown plugin: " + pluginId);
        }
        LaunchState state = LaunchState.read(dir.stateFile());
        Map<String, String> confirmations = new LinkedHashMap<>(state.confirmations());
        if (accept) confirmations.put(pluginId, next.sha256()); else confirmations.remove(pluginId);
        new LaunchState(state.plugins(), state.stagingProblems(), state.warnings(), state.decidedAt(),
                state.pendingRemoval(), confirmations).write(dir.stateFile());
        return next.withAccepted(accept ? next.sha256() : null);
    }

    /**
     * Uninstalls a plugin at the next start, its jar may still be in use now, its data stays, see "delete data".
     * @param uninstall: boolean false withdraws it
     */
    public static LaunchState markForRemoval(PluginDirectory dir, String pluginId, boolean uninstall) throws IOException {
        if (pluginId == null || !PluginChecks.ID.matcher(pluginId).matches()) {
            throw new IllegalArgumentException("Invalid plugin id: " + pluginId);
        }
        LaunchState state = LaunchState.read(dir.stateFile());
        if (uninstall && !Files.isDirectory(dir.installed().resolve(pluginId))) {
            throw new IllegalArgumentException("Plugin not installed: " + pluginId);
        }
        java.util.LinkedHashSet<String> pending = new java.util.LinkedHashSet<>(state.pendingRemoval());
        if (uninstall) pending.add(pluginId); else pending.remove(pluginId);
        LaunchState updated = new LaunchState(state.plugins(), state.stagingProblems(), state.warnings(), state.decidedAt(),
                new ArrayList<>(pending), state.confirmations());
        updated.write(dir.stateFile());
        return updated;
    }

    /**
     * Reads the manifest of a jar, for uploads, the problems list gets the reason if it is unusable
     */
    public static Optional<PluginManifest> manifestOf(Path jar, List<String> problems) {
        return readManifest(jar, problems);
    }

    /**
     * Helper Method: Deletes a folder tree
     * @param path: Path
     */
    private static void deleteRecursively(Path path) throws IOException {
        if (!Files.exists(path)) return;
        try (java.util.stream.Stream<Path> walk = Files.walk(path)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }

    /**
     * Helper Method: First 16 characters of a fingerprint
     * @param fingerprint: String
     * @return String short key
     */
    private static String shortKey(String fingerprint) {
        return fingerprint == null ? "?" : fingerprint.substring(0, Math.min(16, fingerprint.length()));
    }

    /**
     * Helper Method: Trusted keys from the key folder
     * @param dir: PluginDirectory
     * @param warnings: List for invalid keys
     * @return Map fingerprint to key
     */
    private static Map<String, PublicKey> trustedKeys(PluginDirectory dir, List<String> warnings) throws IOException {
        Map<String, PublicKey> keys = new LinkedHashMap<>();
        if (Files.isDirectory(dir.trustedKeys())) {
            try (DirectoryStream<Path> files = Files.newDirectoryStream(dir.trustedKeys(), "*.pub")) {
                for (Path file : files) {
                    String name = file.getFileName().toString().replaceAll("\\.pub$", "");
                    try {
                        keys.put(name, PluginSignature.decodePublicKey(Files.readString(file)));
                    } catch (GeneralSecurityException | IOException e) {
                        warnings.add("Trusted key " + file.getFileName() + " is invalid and ignored: " + e.getMessage());
                    }
                }
            }
        }
        return keys;
    }

    /**
     * Helper Method: fream-plugin.properties of a jar
     * @param jar: Path
     * @param problems: List for problems
     * @return Optional manifest
     */
    private static Optional<PluginManifest> readManifest(Path jar, List<String> problems) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry entry = zip.getEntry(PluginManifest.FILE_NAME);
            if (entry == null) {
                problems.add("No " + PluginManifest.FILE_NAME + " in the jar");
                return Optional.empty();
            }
            try (InputStream in = zip.getInputStream(entry)) {
                PluginManifest manifest = PluginManifest.read(in);
                if (manifest.id() == null || !PluginChecks.ID.matcher(manifest.id()).matches()) {
                    problems.add("Invalid id '" + manifest.id() + "' in " + PluginManifest.FILE_NAME);
                    return Optional.empty();
                }
                return Optional.of(manifest);
            }
        } catch (IOException | IllegalArgumentException e) {
            problems.add("Not a readable jar: " + e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Helper Method: Moves valid jars from staging to installed/&lt;id&gt;/, old version replaced
     * In a dry run only returns them
     * @param dir: PluginDirectory
     * @param problems: Map for problems per jar
     * @param dryRun: boolean move nothing
     * @param takenOver: Set filled with the ids taken over
     * @return List of jars taken over
     * @throws IOException moving failed
     */
    private static List<Found> takeOverStaging(PluginDirectory dir, Map<String, List<String>> problems, boolean dryRun,
                                               java.util.Set<String> takenOver) throws IOException {
        List<Found> result = new ArrayList<>();
        if (!Files.isDirectory(dir.staging())) {
            return result;
        }
        List<Path> jars = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir.staging(), "*.jar")) {
            files.forEach(jars::add);
        }
        jars.sort(Comparator.comparing(p -> p.getFileName().toString()));
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Path jar : jars) {
            List<String> own = new ArrayList<>();
            Optional<PluginManifest> manifest = readManifest(jar, own);
            if (manifest.isEmpty()) {
                problems.put(jar.getFileName().toString(), own);
                continue;
            }
            String id = manifest.get().id();
            if (!seen.add(id)) {
                problems.put(jar.getFileName().toString(), List.of("Another jar in staging has the id " + id));
                continue;
            }
            Path sig = jar.resolveSibling(jar.getFileName() + PluginSignature.SUFFIX);
            takenOver.add(id);
            if (dryRun) {
                result.add(new Found(id, jar, manifest.get(), List.of(), true));
                continue;
            }
            Path target = dir.installed().resolve(id);
            Files.createDirectories(target);
            try (DirectoryStream<Path> old = Files.newDirectoryStream(target)) {
                for (Path p : old) {
                    Files.deleteIfExists(p);
                }
            }
            String safeVersion = manifest.get().version() == null ? "unknown"
                    : manifest.get().version().replaceAll("[^0-9A-Za-z.+-]", "_");
            Path targetJar = target.resolve(id + "-" + safeVersion + ".jar");
            Files.move(jar, targetJar, StandardCopyOption.REPLACE_EXISTING);
            if (Files.exists(sig)) {
                Files.move(sig, targetJar.resolveSibling(targetJar.getFileName() + PluginSignature.SUFFIX),
                        StandardCopyOption.REPLACE_EXISTING);
            }
        }
        return result;
    }

    /**
     * Helper Method: One jar per folder in installed/, newest if several
     * @param dir: PluginDirectory
     * @param warnings: List for warnings
     * @param takenOver: Set of ids replaced from staging
     * @return List of jars
     * @throws IOException reading failed
     */
    private static List<Found> installed(PluginDirectory dir, List<String> warnings, java.util.Set<String> takenOver) throws IOException {
        List<Found> result = new ArrayList<>();
        if (!Files.isDirectory(dir.installed())) {
            return result;
        }
        List<Path> folders = new ArrayList<>();
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(dir.installed(), Files::isDirectory)) {
            entries.forEach(folders::add);
        }
        folders.sort(Comparator.comparing(p -> p.getFileName().toString()));
        for (Path folder : folders) {
            List<Path> jars = new ArrayList<>();
            try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.jar")) {
                files.forEach(jars::add);
            }
            if (jars.isEmpty()) {
                continue;
            }
            List<Found> versions = new ArrayList<>();
            for (Path jar : jars) {
                List<String> problems = new ArrayList<>();
                Optional<PluginManifest> manifest = readManifest(jar, problems);
                String id = manifest.map(PluginManifest::id).orElse(folder.getFileName().toString());
                if (manifest.isPresent() && !id.equals(folder.getFileName().toString())) {
                    problems.add("Lies in installed/" + folder.getFileName() + " but its id is " + id);
                    id = folder.getFileName().toString();
                }
                versions.add(new Found(id, jar, manifest.orElse(null), problems, takenOver.contains(id)));
            }
            versions.sort(Comparator.comparing((Found f) -> parsedVersion(f).orElse(SemVer.of(0, 0, 0))).reversed());
            if (versions.size() > 1) {
                warnings.add("installed/" + folder.getFileName() + " holds " + versions.size()
                        + " jars; using " + versions.getFirst().jar().getFileName());
            }
            result.add(versions.getFirst());
        }
        return result;
    }

    /**
     * Helper Method: Version of a found jar
     * @param f: Found jar
     * @return Optional version
     */
    private static Optional<SemVer> parsedVersion(Found f) {
        try {
            return Optional.of(SemVer.parse(f.manifest().version()));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }
}
