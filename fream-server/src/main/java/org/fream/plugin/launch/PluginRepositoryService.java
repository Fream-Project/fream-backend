package org.fream.plugin.launch;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.databind.ObjectMapper;
import org.fream.plugin.*;
import org.fream.settings.SettingsServiceInterface;
import org.fream.system.BackendVersion;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;

/**
 * Plugin repositories, JSON catalogs added in the plugin menu
 * Install, dependencies, origin and auto update of plugins
 * Signing key of a catalog pinned on first contact, changes need the admin
 */
@Slf4j
@Service
public class PluginRepositoryService {

    public static final String FORMAT = "fream-plugin-repository-v1";
    /**
     * Setting: largest catalog of a repository, MB
     */
    public static final String CATALOG_MAX_MB = "plugin_catalog_max_mb";
    public static final int DEFAULT_CATALOG_MB = 5;

    /**
     * Catalog JSON of a repository
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Catalog(String format, String name, String publicKey, List<CatalogPlugin> plugins) {
    }

    /**
     * Plugin entry of a catalog
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CatalogPlugin(String id, String name, String description, String author, String kind,
                                List<CatalogVersion> versions) {
    }

    /**
     * Right a plugin version declares, shown before install
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CatalogPermission(String key, String name, String description) {
    }

    /**
     * One version of a catalog plugin
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CatalogVersion(String version, String requiredApi, String requiredBackend, String requiredClient,
                                 Map<String, String> dependencies, String url, String sha256, String signatureUrl,
                                 List<CatalogPermission> permissions) {
    }

    /**
     * Plugin offered by a repository compared with the installed one
     * @param repository: String URL of the catalog
     * @param kind: String server, client or client-server
     * @param latestCompatible: String newest version fitting this server, null if none
     * @param permissions: List of rights of the newest compatible version
     * @param installedVersion: String installed version, null if not installed
     * @param updateAvailable: boolean newer compatible version than the installed one
     * @param installedFromHere: boolean installed plugin came from this repository
     */
    public record Offer(String repository, String id, String name, String description, String author, String kind,
                        String latestCompatible, List<String> versions, List<CatalogPermission> permissions,
                        String installedVersion, boolean updateAvailable, boolean installedFromHere) {
    }

    /**
     * Catalog key differs from the pinned one
     * @param state: String ADDED, CHANGED or REMOVED
     * @param fingerprint: String key the catalog names now, null for REMOVED
     */
    public record KeyChange(String state, String fingerprint) {
    }

    /**
     * One repository with name and plugins or its read error
     * @param url: String URL of the catalog
     * @param fingerprint: String pinned key, null without key
     * @param keyChange: KeyChange set on another key, no installs until confirmed
     * @param error: String why the catalog could not be read, null if fine
     * @param plugins: List of offers of the catalog
     */
    public record RepositoryView(String url, String name, String fingerprint, KeyChange keyChange, String error,
                                 List<Offer> plugins) {
    }

    /**
     * Catalog info the admin confirms before adding
     * @param fingerprint: String key of the catalog, null without key
     * @param plugins: int number of plugin entries
     */
    public record Preview(String url, String name, String fingerprint, int plugins) {
    }

    /**
     * Catalog names another key than the confirmed one
     */
    public static class KeyMismatchException extends RuntimeException {
        public KeyMismatchException(String message) {
            super(message);
        }
    }

    /**
     * All repositories for the plugin menu
     */
    public record Overview(List<RepositoryView> repositories) {
    }

    /**
     * Repository an installed plugin came from
     * @param autoUpdate: boolean newer versions get staged automatically
     * @param repositoryPresent: boolean repository still added
     */
    public record Origin(String repository, boolean autoUpdate, boolean repositoryPresent) {
    }

    private final SettingsServiceInterface settings;
    private final org.fream.plugin.repository.PluginRepositoryRepository repos;
    private final org.fream.plugin.repository.PluginOriginRepository origins;
    private final PluginUploadService uploads;
    private final PluginLaunchService launch;
    private final BackendVersion backendVersion;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    public PluginRepositoryService(SettingsServiceInterface settings,
                                   org.fream.plugin.repository.PluginRepositoryRepository repos,
                                   org.fream.plugin.repository.PluginOriginRepository origins,
                                   PluginUploadService uploads,
                                   PluginLaunchService launch, BackendVersion backendVersion) {
        this.settings = settings;
        this.repos = repos;
        this.origins = origins;
        this.uploads = uploads;
        this.launch = launch;
        this.backendVersion = backendVersion;
    }

    /**
     * URLs of all added repositories
     * @return List of URLs, oldest first
     */
    public List<String> repositories() {
        return repos.findAllByOrderByAddedAtAsc().stream().map(org.fream.plugin.repository.PluginRepositoryEntity::getUrl).toList();
    }

    /**
     * Helper Method: Checks a repository URL
     * @param url: String URL as entered
     * @return String trimmed http or https URL
     * @throws IllegalArgumentException invalid URL or other scheme
     */
    private String checkedUrl(String url) {
        String clean = url == null ? "" : url.trim();
        URI uri;
        try {
            uri = URI.create(clean);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid URL: " + clean);
        }
        if (uri.getScheme() == null || !(uri.getScheme().equals("https") || uri.getScheme().equals("http")) || uri.getHost() == null) {
            throw new IllegalArgumentException("Only http(s) URLs: " + clean);
        }
        return clean;
    }

    /**
     * Helper Method: Catalog of a URL, read errors as IllegalArgumentException
     * @param url: String checked URL
     * @return Catalog of the repository
     * @throws IllegalArgumentException no Fream catalog there
     */
    private Catalog readOrRefuse(String url) throws InterruptedException {
        try {
            return fetchCatalog(url);
        } catch (IOException e) {
            throw new IllegalArgumentException("No Fream plugin repository at " + url + ": " + e.getMessage());
        }
    }

    /**
     * Reads a catalog so the admin can confirm its key
     * @param url: String URL of the catalog
     * @return Preview with name, fingerprint and number of plugins
     * @throws IllegalArgumentException invalid URL, duplicate, no catalog or invalid key
     */
    public Preview preview(String url) throws InterruptedException {
        String clean = checkedUrl(url);
        if (repos.findByUrl(clean).isPresent()) {
            throw new IllegalArgumentException("The repository is added already");
        }
        Catalog catalog = readOrRefuse(clean);
        // count only real plugin entries
        return new Preview(clean, catalog.name(), fingerprintOf(catalog),
                catalog.plugins() == null ? 0 : (int) catalog.plugins().stream().filter(java.util.Objects::nonNull).count());
    }

    /**
     * Adds a repository and pins the key of its catalog
     * @param url: String URL of the catalog
     * @param fingerprint: String fingerprint the admin confirmed, empty for a catalog without key
     * @return String added URL
     * @throws IllegalArgumentException invalid URL, duplicate, no catalog or invalid key
     * @throws KeyMismatchException catalog names another key than the confirmed one
     */
    public synchronized String addRepository(String url, String fingerprint) throws InterruptedException {
        String clean = checkedUrl(url);
        if (repos.findByUrl(clean).isPresent()) {
            throw new IllegalArgumentException("The repository is added already");
        }
        // read again, the catalog may have changed since the preview
        Catalog catalog = readOrRefuse(clean);
        String actual = fingerprintOf(catalog);
        if (!java.util.Objects.equals(actual, blankToNull(fingerprint))) {
            throw new KeyMismatchException(actual == null ? "The catalog names no key (any more)"
                    : "The catalog names the key " + actual + ", not the confirmed one");
        }
        org.fream.plugin.repository.PluginRepositoryEntity entity = new org.fream.plugin.repository.PluginRepositoryEntity();
        entity.setUrl(clean);
        pin(entity, catalog);
        repos.save(entity);
        return clean;
    }

    /**
     * Trusts the key a catalog names now, old key no longer trusted
     * @param url: String URL of the repository
     * @param fingerprint: String new fingerprint the admin confirmed, empty when the catalog has no key any more
     * @return KeyChange that was confirmed, null when the key was the same
     * @throws IllegalArgumentException unknown repository or no catalog
     * @throws KeyMismatchException catalog names another key than the confirmed one
     */
    public synchronized KeyChange confirmKey(String url, String fingerprint) throws InterruptedException {
        org.fream.plugin.repository.PluginRepositoryEntity entity = repos.findByUrl(url == null ? "" : url.trim())
                .orElseThrow(() -> new IllegalArgumentException("Unknown repository: " + url));
        Catalog catalog = readOrRefuse(entity.getUrl());
        String actual = fingerprintOf(catalog);
        if (!java.util.Objects.equals(actual, blankToNull(fingerprint))) {
            throw new KeyMismatchException(actual == null ? "The catalog names no key"
                    : "The catalog names the key " + actual + ", not the confirmed one");
        }
        KeyChange change = keyChange(entity, catalog);
        if (change != null) {
            // swap the key file in trusted-keys
            deleteKeyFile(entity);
            pin(entity, catalog);
            repos.save(entity);
        }
        return change;
    }

    /**
     * Removes a repository, its plugins stay installed without updates
     * @param url: String URL of the repository
     * @throws IllegalArgumentException unknown repository
     * @throws IllegalStateException plugins from it still update automatically
     */
    public synchronized void removeRepository(String url) {
        org.fream.plugin.repository.PluginRepositoryEntity entity = repos.findByUrl(url == null ? "" : url.trim())
                .orElseThrow(() -> new IllegalArgumentException("Unknown repository: " + url));
        // installed plugins with auto update block removing
        Set<String> installed = launch.state().plugins().keySet();
        List<String> blocking = origins.findByRepositoryUrl(entity.getUrl()).stream()
                .filter(o -> o.isAutoUpdate() && installed.contains(o.getPluginId()))
                .map(org.fream.plugin.repository.PluginOriginEntity::getPluginId).sorted().toList();
        if (!blocking.isEmpty()) {
            throw new IllegalStateException("Plugins from this repository still update automatically: "
                    + String.join(", ", blocking) + ". Switch auto update off first.");
        }
        repos.delete(entity);
        // keep the key while an installed plugin is trusted through it
        String keyName = keyName(entity.getUrl());
        boolean stillTrusting = launch.state().plugins().values().stream().anyMatch(r -> keyName.equals(r.trustedKeyName()));
        if (!stillTrusting) {
            deleteKeyFile(entity);
        }
    }

    /**
     * Repository the plugin came from
     * @param pluginId: String id of the installed plugin
     * @return Optional origin, empty for uploads
     */
    public Optional<Origin> origin(String pluginId) {
        Set<String> present = Set.copyOf(repositories());
        return origins.findById(pluginId).map(o -> new Origin(o.getRepositoryUrl(), o.isAutoUpdate(), present.contains(o.getRepositoryUrl())));
    }

    /**
     * Switches auto update of a plugin
     * @param pluginId: String id of the installed plugin
     * @param value: boolean on or off
     * @return Origin after the change
     * @throws IllegalArgumentException plugin not installed from a repository
     * @throws IllegalStateException switching on while its repository is gone
     */
    public synchronized Origin setAutoUpdate(String pluginId, boolean value) {
        org.fream.plugin.repository.PluginOriginEntity o = origins.findById(pluginId == null ? "" : pluginId)
                .orElseThrow(() -> new IllegalArgumentException(pluginId + " was not installed from a repository"));
        if (value && !repositories().contains(o.getRepositoryUrl())) {
            throw new IllegalStateException("Its repository " + o.getRepositoryUrl() + " was removed: add it again first");
        }
        o.setAutoUpdate(value);
        origins.save(o);
        return origin(pluginId).orElseThrow();
    }

    /**
     * Forgets the origin after a manual upload, no auto update over it
     * @param pluginId: String id of the uploaded plugin
     */
    public void forgetOrigin(String pluginId) {
        if (pluginId != null && origins.existsById(pluginId)) {
            origins.deleteById(pluginId);
        }
    }

    /**
     * Every repository with its plugins for the plugin menu
     * @return Overview, a broken repository shows its error
     */
    public Overview overview() {
        Map<String, LaunchRecord> installed = launch.state().plugins();
        List<RepositoryView> views = new ArrayList<>();
        for (org.fream.plugin.repository.PluginRepositoryEntity entity : repos.findAllByOrderByAddedAtAsc()) {
            String repository = entity.getUrl();
            try {
                Catalog catalog = fetchCatalog(repository);
                // other key: offer nothing until confirmed
                KeyChange change = keyChange(entity, catalog);
                if (change != null) {
                    views.add(new RepositoryView(repository, catalog.name(), entity.getKeyFingerprint(), change,
                            "The signing key of the repository changed: confirm the new key to install from it again", List.of()));
                    continue;
                }
                List<Offer> offers = new ArrayList<>();
                for (CatalogPlugin p : catalog.plugins() == null ? List.<CatalogPlugin>of() : catalog.plugins()) {
                    if (p == null || p.id() == null || !PluginChecks.ID.matcher(p.id()).matches() || p.versions() == null) {
                        continue;
                    }
                    // newest compatible version against the installed one
                    List<CatalogVersion> sorted = validVersions(p);
                    Optional<CatalogVersion> best = sorted.stream().filter(this::compatible).findFirst();
                    LaunchRecord record = installed.get(p.id());
                    String installedVersion = record == null ? null : record.version();
                    boolean update = best.isPresent() && installedVersion != null && newer(best.get().version(), installedVersion);
                    boolean fromHere = record != null && origins.findById(p.id()).map(o -> o.getRepositoryUrl().equals(repository)).orElse(false);
                    // rights of the best version, else of the newest
                    List<CatalogPermission> rights = best.or(() -> sorted.stream().findFirst())
                            .map(v -> v.permissions() == null ? List.<CatalogPermission>of()
                                    : v.permissions().stream().filter(java.util.Objects::nonNull).toList())
                            .orElse(List.of());
                    offers.add(new Offer(repository, p.id(), p.name(), p.description(), p.author(), kind(p.kind()),
                            best.map(CatalogVersion::version).orElse(null),
                            sorted.stream().map(CatalogVersion::version).toList(), rights, installedVersion, update, fromHere));
                }
                views.add(new RepositoryView(repository, catalog.name(), entity.getKeyFingerprint(), null, null, offers));
            } catch (IOException | IllegalArgumentException e) {
                views.add(new RepositoryView(repository, null, entity.getKeyFingerprint(), null, e.getMessage(), List.of()));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                views.add(new RepositoryView(repository, null, entity.getKeyFingerprint(), null, "interrupted", List.of()));
            }
        }
        return new Overview(views);
    }

    /**
     * Helper Method: Known plugin kind
     * @param kind: String kind from the catalog
     * @return String server, client or client-server, default server
     */
    private static String kind(String kind) {
        return kind != null && Set.of("server", "client", "client-server").contains(kind) ? kind : "server";
    }

    /**
     * Stages newer compatible versions of plugins with auto update, active after restart
     * @return List of staged plugin ids
     */
    public synchronized List<String> runAutoUpdates() {
        List<String> updated = new ArrayList<>();
        Set<String> present = Set.copyOf(repositories());
        Map<String, LaunchRecord> installed = launch.state().plugins();
        // skip versions already waiting in staging
        Set<String> alreadyStaged = new java.util.HashSet<>();
        try {
            for (PluginUploadService.Staged st : uploads.staged()) {
                if (st.manifest() != null) alreadyStaged.add(st.manifest().id() + "@" + st.manifest().version());
            }
        } catch (IOException e) {
            log.warn("[Plugins] auto update: staging not readable: {}", e.getMessage());
            return updated;
        }
        for (org.fream.plugin.repository.PluginOriginEntity o : origins.findAll()) {
            LaunchRecord record = installed.get(o.getPluginId());
            if (!o.isAutoUpdate() || record == null || record.version() == null || !present.contains(o.getRepositoryUrl())) {
                continue;
            }
            try {
                Catalog catalog = pinnedCatalog(o.getRepositoryUrl());
                Optional<CatalogVersion> best = (catalog.plugins() == null ? List.<CatalogPlugin>of() : catalog.plugins()).stream()
                        .filter(p -> p != null && o.getPluginId().equals(p.id()) && p.versions() != null)
                        .flatMap(p -> validVersions(p).stream().filter(this::compatible).limit(1))
                        .findFirst();
                if (best.isEmpty() || !newer(best.get().version(), record.version())
                        || alreadyStaged.contains(o.getPluginId() + "@" + best.get().version())) {
                    continue;
                }
                install(o.getRepositoryUrl(), o.getPluginId(), best.get().version());
                updated.add(o.getPluginId());
                log.info("[Plugins] auto update: {} {} staged (restart to take it over)", o.getPluginId(), best.get().version());
            } catch (IOException | IllegalArgumentException e) {
                log.warn("[Plugins] auto update of {} failed: {}", o.getPluginId(), e.getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return updated;
    }

    private java.util.concurrent.ScheduledExecutorService autoUpdater;

    /**
     * Auto update 2 minutes after start, then every 6 hours
     */
    @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    public void startAutoUpdates() {
        autoUpdater = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "fream-plugin-auto-update");
            t.setDaemon(true);
            return t;
        });
        autoUpdater.scheduleWithFixedDelay(() -> {
            try {
                runAutoUpdates();
            } catch (RuntimeException e) {
                log.warn("[Plugins] auto update failed", e);
            }
        }, 2, 6 * 60, java.util.concurrent.TimeUnit.MINUTES);
    }

    /**
     * Stops the auto update thread
     */
    @jakarta.annotation.PreDestroy
    public void stopAutoUpdates() {
        if (autoUpdater != null) autoUpdater.shutdownNow();
    }

    /**
     * Downloads a plugin and missing dependencies into staging
     * @param repository: String URL of the repository
     * @param pluginId: String id of the plugin
     * @param version: String wanted version, null for the highest compatible one
     * @return List of staged jars, dependencies first
     */
    public List<PluginUploadService.Staged> install(String repository, String pluginId, String version)
            throws IOException, InterruptedException {
        if (!repositories().contains(repository)) {
            throw new IllegalArgumentException("Not a configured repository: " + repository);
        }
        // all readable catalogs, dependencies may come from others
        Map<String, Catalog> catalogs = new LinkedHashMap<>();
        for (String r : repositories()) {
            try {
                catalogs.put(r, pinnedCatalog(r));
            } catch (IOException | IllegalArgumentException e) {
                log.warn("[Plugins] repository {} not readable: {}", r, e.getMessage());
            }
        }
        if (!catalogs.containsKey(repository)) {
            // throws with the reason
            pinnedCatalog(repository);
            throw new IOException("Repository not readable: " + repository);
        }
        List<PluginUploadService.Staged> staged = new ArrayList<>();
        Map<String, String> from = new LinkedHashMap<>();
        installRecursive(repository, catalogs, pluginId, version == null ? null : VersionRange.parse("=" + version),
                new ArrayList<>(), staged, from);
        // remember origin, auto update on for a new origin
        from.forEach((id, repo) -> {
            org.fream.plugin.repository.PluginOriginEntity o = origins.findById(id)
                    .orElseGet(org.fream.plugin.repository.PluginOriginEntity::new);
            if (o.getPluginId() == null || !repo.equals(o.getRepositoryUrl())) {
                o.setPluginId(id);
                o.setRepositoryUrl(repo);
                o.setAutoUpdate(true);
                origins.save(o);
            }
        });
        return staged;
    }

    /**
     * Helper Method: Stages a plugin after its dependencies
     * @param repository: String repository asked first
     * @param catalogs: Map of all readable catalogs by URL
     * @param pluginId: String id of the plugin
     * @param wanted: VersionRange wanted versions, null for any
     * @param path: List of plugin ids on the way here, refuses cycles
     * @param staged: List of jars staged so far
     * @param from: Map plugin id to the repository it came from
     */
    private void installRecursive(String repository, Map<String, Catalog> catalogs, String pluginId, VersionRange wanted,
                                  List<String> path, List<PluginUploadService.Staged> staged, Map<String, String> from)
            throws IOException, InterruptedException {
        if (path.contains(pluginId)) {
            throw new IllegalArgumentException("Circular dependency: " + String.join(" -> ", path) + " -> " + pluginId);
        }
        if (staged.stream().anyMatch(s -> s.manifest().id().equals(pluginId))) {
            return;
        }
        // given repository first, then the others
        List<String> order = new ArrayList<>();
        order.add(repository);
        catalogs.keySet().stream().filter(r -> !r.equals(repository)).forEach(order::add);
        String fromRepository = null;
        CatalogVersion chosen = null;
        for (String r : order) {
            Catalog catalog = catalogs.get(r);
            if (catalog == null || catalog.plugins() == null) continue;
            for (CatalogPlugin p : catalog.plugins()) {
                if (p != null && pluginId.equals(p.id()) && p.versions() != null) {
                    Optional<CatalogVersion> v = validVersions(p).stream()
                            .filter(this::compatible)
                            .filter(cv -> wanted == null || wanted.matches(cv.version()))
                            .findFirst();
                    if (v.isPresent()) {
                        chosen = v.get();
                        fromRepository = r;
                        break;
                    }
                }
            }
            if (chosen != null) break;
        }
        if (chosen == null) {
            throw new IllegalArgumentException("No compatible version of " + pluginId + (wanted == null ? "" : " " + wanted)
                    + " in the repositories");
        }
        List<String> next = new ArrayList<>(path);
        next.add(pluginId);
        for (Map.Entry<String, String> dep : (chosen.dependencies() == null ? Map.<String, String>of() : chosen.dependencies()).entrySet()) {
            VersionRange range = VersionRange.parse(dep.getValue());
            LaunchRecord installed = launch.state().plugins().get(dep.getKey());
            if (installed != null && installed.version() != null && range.matches(installed.version())) {
                // already installed in a fitting version
                continue;
            }
            installRecursive(repository, catalogs, dep.getKey(), range, next, staged, from);
        }
        staged.add(download(fromRepository, pluginId, chosen));
        from.put(pluginId, fromRepository);
    }

    /**
     * Helper Method: Downloads, checks SHA-256 and pinned key, stages the jar
     * @param repository: String URL of the repository
     * @param pluginId: String id the jar must have
     * @param version: CatalogVersion entry to download
     * @return Staged jar
     */
    private PluginUploadService.Staged download(String repository, String pluginId, CatalogVersion version)
            throws IOException, InterruptedException {
        if (version.url() == null || version.sha256() == null || !version.sha256().matches("[0-9a-fA-F]{64}")) {
            throw new IllegalArgumentException(pluginId + " " + version.version() + ": url or sha256 missing in the catalog");
        }
        Path temp = Files.createTempFile("fream-plugin-", ".jar");
        try {
            fetchToFile(resolve(repository, version.url()), temp, uploads.maxBytes());
            // must match the catalog
            String sha = PluginSignature.sha256Hex(temp);
            if (!sha.equalsIgnoreCase(version.sha256())) {
                throw new IOException(pluginId + " " + version.version() + ": download does not match the catalog's SHA-256");
            }
            // repository with key: signature required and by that key
            byte[] signature = null;
            if (version.signatureUrl() != null && !version.signatureUrl().isBlank()) {
                Path sigTemp = Files.createTempFile("fream-plugin-", ".sig");
                try {
                    fetchToFile(resolve(repository, version.signatureUrl()), sigTemp, 64 * 1024);
                    signature = Files.readAllBytes(sigTemp);
                    checkSignedByPinnedKey(repository, pluginId + " " + version.version(), sha, PluginSignature.read(sigTemp));
                } finally {
                    Files.deleteIfExists(sigTemp);
                }
            } else if (pinnedKey(repository) != null) {
                throw new IOException(pluginId + " " + version.version() + ": not signed, but the repository has a signing key");
            }
            try (InputStream jar = Files.newInputStream(temp)) {
                PluginUploadService.Staged staged = uploads.stage(jar, signature == null ? null : new ByteArrayInputStream(signature));
                // jar must be what the catalog promised
                if (!pluginId.equals(staged.manifest().id()) || !version.version().equals(staged.manifest().version())) {
                    uploads.removeStagedFile(staged.fileName());
                    throw new IOException("Downloaded jar is " + staged.manifest().id() + " " + staged.manifest().version()
                            + ", the catalog promised " + pluginId + " " + version.version());
                }
                return staged;
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /**
     * Helper Method: Normalizes a fingerprint
     * @param s: String fingerprint as given
     * @return String lower case, null when empty
     */
    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Helper Method: Fingerprint of the catalog key
     * @param catalog: Catalog of the repository
     * @return String fingerprint, null without key
     * @throws IllegalArgumentException publicKey is no Ed25519 key
     */
    private static String fingerprintOf(Catalog catalog) {
        if (catalog.publicKey() == null || catalog.publicKey().isBlank()) return null;
        try {
            return PluginSignature.fingerprint(PluginSignature.decodePublicKey(catalog.publicKey()));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalArgumentException("The publicKey of the catalog is no Ed25519 key: " + e.getMessage());
        }
    }

    /**
     * Helper Method: Difference between catalog key and pinned key
     * @param entity: PluginRepositoryEntity with the pinned key
     * @param catalog: Catalog read now
     * @return KeyChange, null when equal
     */
    private static KeyChange keyChange(org.fream.plugin.repository.PluginRepositoryEntity entity, Catalog catalog) {
        String actual = fingerprintOf(catalog);
        String pinned = entity.getKeyFingerprint();
        if (java.util.Objects.equals(actual, pinned)) return null;
        return new KeyChange(pinned == null ? "ADDED" : actual == null ? "REMOVED" : "CHANGED", actual);
    }

    /**
     * Helper Method: Catalog of a repository with the pinned key
     * @param repository: String URL of the repository
     * @return Catalog of the repository
     * @throws IOException not readable or another key than the pinned one
     */
    private Catalog pinnedCatalog(String repository) throws IOException, InterruptedException {
        Catalog catalog = fetchCatalog(repository);
        org.fream.plugin.repository.PluginRepositoryEntity entity = repos.findByUrl(repository).orElse(null);
        if (entity != null && keyChange(entity, catalog) != null) {
            throw new IOException("The signing key of " + repository + " changed: confirm the new key in the plugin menu");
        }
        return catalog;
    }

    /**
     * Helper Method: Pinned key of a repository
     * @param repository: String URL of the repository
     * @return PublicKey, null without key
     */
    private java.security.PublicKey pinnedKey(String repository) throws IOException {
        org.fream.plugin.repository.PluginRepositoryEntity entity = repos.findByUrl(repository).orElse(null);
        if (entity == null || entity.getPublicKey() == null) return null;
        try {
            return PluginSignature.decodePublicKey(entity.getPublicKey());
        } catch (java.security.GeneralSecurityException e) {
            throw new IOException("The pinned key of " + repository + " is invalid: " + e.getMessage());
        }
    }

    /**
     * Helper Method: Signature must be by the pinned key, if there is one
     * @param repository: String URL of the repository
     * @param what: String plugin and version for the error message
     * @param sha: String SHA-256 of the jar
     * @param sig: SignatureFile of the jar
     * @throws IOException signed by another key or invalid
     */
    private void checkSignedByPinnedKey(String repository, String what, String sha, PluginSignature.SignatureFile sig)
            throws IOException {
        java.security.PublicKey key = pinnedKey(repository);
        if (key == null) return;
        if (!PluginSignature.fingerprint(key).equals(sig.keyFingerprint()) || !PluginSignature.verify(sha, sig.signature(), key)) {
            throw new IOException(what + ": not signed by the key of the repository");
        }
    }

    /**
     * Helper Method: Key file name in trusted-keys, also shown in launch records
     * @param url: String URL of the repository
     * @return String name without .pub
     */
    static String keyName(String url) {
        return "repository-" + PluginSignature.sha256Hex(url.getBytes(java.nio.charset.StandardCharsets.UTF_8)).substring(0, 16);
    }

    /**
     * Helper Method: Stores the catalog key in the entity and in trusted-keys
     * @param entity: PluginRepositoryEntity to update
     * @param catalog: Catalog with the key
     */
    private void pin(org.fream.plugin.repository.PluginRepositoryEntity entity, Catalog catalog) {
        String fingerprint = fingerprintOf(catalog);
        entity.setKeyFingerprint(fingerprint);
        entity.setPublicKey(fingerprint == null ? null : catalog.publicKey().trim());
        if (fingerprint == null) return;
        Path file = launch.directory().trustedKeys().resolve(keyName(entity.getUrl()) + ".pub");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, entity.getPublicKey() + "\n");
        } catch (IOException e) {
            throw new java.io.UncheckedIOException("Cannot write " + file + ": " + e.getMessage(), e);
        }
    }

    /**
     * Helper Method: Removes the key file of a repository
     * @param entity: PluginRepositoryEntity of the repository
     */
    private void deleteKeyFile(org.fream.plugin.repository.PluginRepositoryEntity entity) {
        try {
            Files.deleteIfExists(launch.directory().trustedKeys().resolve(keyName(entity.getUrl()) + ".pub"));
        } catch (IOException e) {
            log.warn("[Plugins] key file of {} not removed: {}", entity.getUrl(), e.getMessage());
        }
    }

    /**
     * Downloads and parses a catalog, checks its format
     * @param repository: String URL of the catalog
     * @return Catalog of the repository
     * @throws IOException not reachable, too large or no Fream catalog
     */
    Catalog fetchCatalog(String repository) throws IOException, InterruptedException {
        Path temp = Files.createTempFile("fream-catalog-", ".json");
        try {
            fetchToFile(URI.create(repository), temp,
                    Math.max(1, settings.getIntSetting(CATALOG_MAX_MB, DEFAULT_CATALOG_MB)) * 1024L * 1024L);
            Catalog catalog = mapper.readValue(temp.toFile(), Catalog.class);
            if (!FORMAT.equals(catalog.format())) {
                throw new IOException("Not a Fream plugin repository (format " + catalog.format() + ")");
            }
            return catalog;
        } catch (tools.jackson.core.JacksonException e) {
            throw new IOException("Invalid catalog: " + e.getOriginalMessage());
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /**
     * Helper Method: Downloads a URL into a file
     * @param uri: URI http or https
     * @param target: Path of the file
     * @param maxBytes: long limit, larger downloads are refused
     */
    private void fetchToFile(URI uri, Path target, long maxBytes) throws IOException, InterruptedException {
        if (uri.getScheme() == null || !(uri.getScheme().equals("https") || uri.getScheme().equals("http"))) {
            throw new IllegalArgumentException("Only http(s) URLs: " + uri);
        }
        HttpResponse<InputStream> response = http.send(HttpRequest.newBuilder(uri).timeout(Duration.ofMinutes(5)).GET().build(),
                HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream in = response.body()) {
            if (response.statusCode() != 200) {
                throw new IOException("HTTP " + response.statusCode() + " for " + uri);
            }
            long total = 0;
            byte[] buffer = new byte[64 * 1024];
            try (var out = Files.newOutputStream(target)) {
                int read;
                while ((read = in.read(buffer)) > 0) {
                    total += read;
                    if (total > maxBytes) {
                        throw new IOException("Larger than allowed: " + uri);
                    }
                    out.write(buffer, 0, read);
                }
            }
        }
    }

    /**
     * Helper Method: URL relative to the catalog
     * @param repository: String URL of the catalog
     * @param url: String absolute or relative URL
     * @return URI resolved
     */
    private static URI resolve(String repository, String url) {
        return URI.create(repository).resolve(url);
    }

    /**
     * Helper Method: Versions with valid SemVer
     * @param p: CatalogPlugin entry
     * @return List of versions, newest first
     */
    private static List<CatalogVersion> validVersions(CatalogPlugin p) {
        return p.versions().stream()
                .filter(v -> v != null && parses(v.version()))
                .sorted(Comparator.comparing((CatalogVersion v) -> SemVer.parse(v.version())).reversed())
                .toList();
    }

    /**
     * Helper Method: Version fits this server
     * @param v: CatalogVersion entry
     * @return true if plugin API and backend version match
     */
    private boolean compatible(CatalogVersion v) {
        try {
            if (!VersionRange.parse(v.requiredApi()).matches(SemVer.parse(PluginApi.VERSION))) return false;
            Optional<SemVer> backend = backendVersion.semVer();
            return backend.isEmpty() || VersionRange.parse(v.requiredBackend()).matches(backend.get());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * Helper Method: Valid SemVer
     * @param version: String version
     * @return true if it parses
     */
    private static boolean parses(String version) {
        try {
            SemVer.parse(version);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * Helper Method: Candidate newer than installed
     * @param candidate: String version from the catalog
     * @param installed: String version of the installed plugin
     * @return true if candidate is newer than installed, false if equal or older or invalid SemVer
     */
    private static boolean newer(String candidate, String installed) {
        try {
            return SemVer.parse(candidate).compareTo(SemVer.parse(installed)) > 0;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
