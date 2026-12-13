package org.fream.plugin.client;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.permission.CurrentUser;
import org.fream.plugin.PluginDescriptor;
import org.fream.plugin.PluginInfo;
import org.fream.plugin.PluginRegistry;
import org.fream.plugin.launch.LaunchRecord;
import org.fream.plugin.launch.PluginLaunchService;
import org.fream.settings.SettingsServiceInterface;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * What clients need for the client parts of plugins: the list, only plugins the user may use, the client files as
 * a zip, the user's consents per version and his settings per plugin
 */
@RestController
public class ClientPluginController {

    public static final int MAX_SETTINGS_CHARS = 64 * 1024;

    private final PluginRegistry registry;
    private final PluginLaunchService launch;
    private final ClientPluginConsentRepository consents;
    private final ClientPluginSettingsRepository settings;
    private final JwtAuthenticationFilter auth;
    private final SettingsServiceInterface settingsService;
    private final ObjectMapper mapper = new ObjectMapper();

    public ClientPluginController(PluginRegistry registry, PluginLaunchService launch,
                                  ClientPluginConsentRepository consents, ClientPluginSettingsRepository settings,
                                  JwtAuthenticationFilter auth, SettingsServiceInterface settingsService) {
        this.registry = registry;
        this.launch = launch;
        this.consents = consents;
        this.settings = settings;
        this.auth = auth;
        this.settingsService = settingsService;
    }

    /**
     * Identifies exactly this version of the plugin: the jar's checksum, version for built-in ones
     */
    public String versionKey(PluginDescriptor d) {
        LaunchRecord record = launch.state().plugins().get(d.id());
        return record != null && record.sha256() != null && record.loaded() ? record.sha256() : "v" + d.version();
    }

    /**
     * Running plugins the user may use, with their client part, if any
     */
    @GetMapping("/api/plugins")
    @PreAuthorize("isAuthenticated()")
    public List<Map<String, Object>> runningPlugins() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (PluginInfo info : registry.findAll()) {
            if (!info.enabled() || !CurrentUser.has(PluginRegistry.usePermission(info.id()))) continue;
            PluginDescriptor d = info.descriptor();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", d.id());
            m.put("name", d.name());
            m.put("version", d.version());
            m.put("versionKey", versionKey(d));
            m.put("requiredClient", d.requiredClient() == null ? "" : d.requiredClient());
            m.put("clientRequired", d.clientRequired());
            m.put("permissions", d.permissions().stream().filter(java.util.Objects::nonNull)
                    .map(p -> Map.of("key", p.key(), "name", p.name() == null ? p.key() : p.name(),
                            "description", p.description() == null ? "" : p.description())).toList());
            registry.clientManifest(d.id()).ifPresent(cm -> {
                Map<String, Object> client = new LinkedHashMap<>();
                client.put("level", cm.level());
                client.put("title", cm.title());
                client.put("pages", cm.pages());
                client.put("theme", cm.theme());
                client.put("script", cm.script());
                client.put("native", cm.nativePrograms());
                try {
                    client.put("nativeSha256", registry.pluginLocation(d.id()).isPresent()
                            ? cm.nativeChecksums(registry.pluginLocation(d.id()).get()) : Map.of());
                } catch (IOException e) {
                    client.put("nativeSha256", Map.of());
                }
                client.put("network", cm.network());
                client.put("zip", "/api/plugins/" + d.id() + "/client.zip");
                client.put("maxBytes", ClientManifest.Limits.of(settingsService).clientBytes());
                m.put("client", client);
            });
            result.add(m);
        }
        return result;
    }

    /**
     * The whole client part as a zip, the client caches it per version
     */
    @GetMapping("/api/plugins/{id}/client.zip")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<byte[]> clientZip(@PathVariable String id) throws IOException {
        if (!CurrentUser.has(PluginRegistry.usePermission(id)) || registry.clientManifest(id).isEmpty()
                || registry.pluginLocation(id).isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, byte[]> f : ClientManifest.clientFiles(registry.pluginLocation(id).get(),
                ClientManifest.Limits.of(settingsService).clientBytes()).entrySet()) {
                ZipEntry e = new ZipEntry(f.getKey());
                // same bytes for the same files
                e.setTime(0);
                zip.putNextEntry(e);
                zip.write(f.getValue());
                zip.closeEntry();
            }
        }
        byte[] body = bytes.toByteArray();
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip"))
                .header(HttpHeaders.CONTENT_LENGTH, String.valueOf(body.length))
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(body);
    }

    /**
     * Body of a consent
     * @param versionKey: String version consented to
     * @param accepted: Boolean yes or no
     */
    public record ConsentForm(String versionKey, Boolean accepted) {
    }

    /**
     * The user's answers: plugin id -> {versionKey, accepted}.
     */
    @GetMapping("/api/user/plugin-consents")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> myConsents(HttpServletRequest request) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (ClientPluginConsentEntity c : consents.findByUserId(auth.getCurrentUserUUID(request))) {
            m.put(c.getPluginId(), Map.of("versionKey", c.getVersionKey(), "accepted", c.isAccepted()));
        }
        return m;
    }

    /**
     * Accepts or declines a version, a required plugin cannot be declined
     */
    @PutMapping("/api/user/plugin-consents/{id}")
    @PreAuthorize("isAuthenticated()")
    @Transactional
    public ResponseEntity<?> setConsent(@PathVariable String id, @RequestBody ConsentForm form, HttpServletRequest request) {
        PluginInfo info = registry.find(id).filter(PluginInfo::enabled).orElse(null);
        if (info == null || registry.clientManifest(id).isEmpty() || !CurrentUser.has(PluginRegistry.usePermission(id))) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "UNKNOWN_PLUGIN"));
        }
        if (form == null || form.accepted() == null || form.versionKey() == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "INVALID", "message", "versionKey and accepted are required"));
        }
        if (!form.versionKey().equals(versionKey(info.descriptor()))) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "OUTDATED_VERSION",
                    "message", "The plugin was updated meanwhile: please look at it again"));
        }
        // A required plugin cannot be declined, except one with an own program: nobody is forced to run that
        boolean nativeLevel = registry.clientManifest(id).map(m -> "native".equals(m.level())).orElse(false);
        if (!form.accepted() && info.descriptor().clientRequired() && !nativeLevel) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "PLUGIN_REQUIRED",
                    "message", "This plugin is required on this server"));
        }
        UUID user = auth.getCurrentUserUUID(request);
        ClientPluginConsentEntity c = consents.findByUserIdAndPluginId(user, id).orElseGet(ClientPluginConsentEntity::new);
        c.setUserId(user);
        c.setPluginId(id);
        c.setVersionKey(form.versionKey());
        c.setAccepted(form.accepted());
        c.setDecidedAt(LocalDateTime.now());
        consents.save(c);
        return ResponseEntity.ok(Map.of("versionKey", c.getVersionKey(), "accepted", c.isAccepted()));
    }

    /**
     * The user's settings of a client plugin, JSON object, {} if none
     */
    @GetMapping(value = "/api/user/plugin-settings/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<String> mySettings(@PathVariable String id, HttpServletRequest request) {
        if (!CurrentUser.has(PluginRegistry.usePermission(id))) return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        return ResponseEntity.ok(settings.findByUserIdAndPluginId(auth.getCurrentUserUUID(request), id)
                .map(ClientPluginSettingsEntity::getJson).orElse("{}"));
    }

    /**
     * Stores the own settings of a client plugin
     * @param id: String plugin
     * @param json: String settings JSON
     * @param request: HttpServletRequest of the user
     * @return ResponseEntity ok, 400 or 404
     */
    @PutMapping(value = "/api/user/plugin-settings/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("isAuthenticated()")
    @Transactional
    public ResponseEntity<?> setMySettings(@PathVariable String id, @RequestBody String json, HttpServletRequest request) {
        if (registry.find(id).isEmpty() || !CurrentUser.has(PluginRegistry.usePermission(id))) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "UNKNOWN_PLUGIN"));
        }
        if (json == null || json.length() > MAX_SETTINGS_CHARS) {
            return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE).body(Map.of("error", "TOO_LARGE",
                    "message", "Settings may have up to " + MAX_SETTINGS_CHARS + " characters"));
        }
        boolean object;
        try {
            object = mapper.readTree(json).isObject();
        } catch (JacksonException e) {
            object = false;
        }
        if (!object) {
            return ResponseEntity.badRequest().body(Map.of("error", "INVALID_JSON", "message", "Settings must be a JSON object"));
        }
        UUID user = auth.getCurrentUserUUID(request);
        ClientPluginSettingsEntity s = settings.findByUserIdAndPluginId(user, id).orElseGet(ClientPluginSettingsEntity::new);
        s.setUserId(user);
        s.setPluginId(id);
        s.setJson(json);
        settings.save(s);
        return ResponseEntity.ok(Map.of("saved", true));
    }
}
