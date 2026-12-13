package org.fream.plugin;

import org.fream.api.ExternalApiProvider;
import org.fream.settings.*;
import org.fream.system.BackendVersion;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationContext;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.util.ClassUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.*;

/**
 * The plugins of this server: finds all {@link FreamPlugin} beans, checks them, {@link PluginChecks}, enables them in
 * dependency order and switches them on / off for the admin, a plugin's on/off switch is the setting
 * plugin.<id>.enabled
 */
@Slf4j
@Service
public class PluginRegistry implements PluginRegistryInterface, SettingsContributor {

    /**
     * Interfaces plugins may implement although the core implements them too, they are collected as lists
     */
    static final Set<Class<?>> EXTENSION_POINTS = Set.of(FreamPlugin.class, ExternalApiProvider.class,
            SettingsContributor.class, SettingValidator.class, PermissionContributor.class);

    private final List<FreamPlugin> plugins;
    private final ObjectProvider<PermissionContributor> permissionContributors;
    private final SettingsServiceInterface settingsService;
    private final BackendVersion backendVersion;
    private final ApplicationContext context;
    private final ObjectProvider<org.fream.plugin.launch.PluginBootstrap.Launch> launch;
    private final ObjectProvider<org.fream.plugin.data.PluginSchemaInitializer> schemas;

    private final Map<String, FreamPlugin> byId = new LinkedHashMap<>();
    private final Map<String, PluginInfo> infos = new LinkedHashMap<>();
    private List<String> order = List.of();
    /**
     * Plugins whose onEnable threw, with the error, retried only when the admin switches them on again
     */
    private final Map<String, String> failedStarts = new HashMap<>();
    private boolean started;

    public PluginRegistry(List<FreamPlugin> plugins, ObjectProvider<PermissionContributor> permissionContributors,
                          SettingsServiceInterface settingsService, BackendVersion backendVersion,
                          ApplicationContext context,
                          ObjectProvider<org.fream.plugin.launch.PluginBootstrap.Launch> launch,
                          ObjectProvider<org.fream.plugin.data.PluginSchemaInitializer> schemas) {
        this.plugins = plugins;
        this.permissionContributors = permissionContributors;
        this.settingsService = settingsService;
        this.backendVersion = backendVersion;
        this.context = context;
        this.launch = launch;
        this.schemas = schemas;
    }

    /**
     * Client-only plugins, jars with type=client: created from the loaded jars once
     */
    private List<FreamPlugin> clientOnly;
    /**
     * Checked client manifests of the plugins with a client part
     */
    private final Map<String, org.fream.plugin.client.ClientManifest> clientManifests = new HashMap<>();

    /**
     * Bean plugins plus the client-only plugins of the loaded jars
     */
    synchronized List<FreamPlugin> allPlugins() {
        if (clientOnly == null) {
            clientOnly = new ArrayList<>();
            org.fream.plugin.launch.PluginBootstrap.Launch started = launch.getIfAvailable();
            if (started != null && started.result() != null) {
                for (org.fream.plugin.launch.LaunchRecord r : started.result().state().plugins().values()) {
                    if (!r.loaded() || r.jar() == null) continue;
                    java.nio.file.Path jar = started.directory().root().resolve(r.jar());
                    org.fream.plugin.launch.PluginLauncher.manifestOf(jar, new ArrayList<>())
                            .filter(PluginManifest::clientOnly)
                            .ifPresent(m -> clientOnly.add(new ClientOnlyPlugin(m, jar)));
                }
            }
        }
        List<FreamPlugin> all = new ArrayList<>(plugins);
        all.addAll(clientOnly);
        return all;
    }

    /**
     * Helper Method: Class name of a plugin, proxies unwrapped
     * @param plugin: FreamPlugin
     * @return String class name
     */
    private static String classNameOf(FreamPlugin plugin) {
        return plugin instanceof ClientOnlyPlugin c ? c.className() : ClassUtils.getUserClass(plugin).getName();
    }

    /**
     * Where a loaded plugin's files are, its jar, or the class folder of built-in / test plugins
     */
    public synchronized Optional<java.nio.file.Path> pluginLocation(String pluginId) {
        FreamPlugin plugin = byId.get(pluginId);
        if (plugin == null) return Optional.empty();
        if (plugin instanceof ClientOnlyPlugin c) return Optional.of(c.jar());
        try {
            return Optional.of(java.nio.file.Path.of(ClassUtils.getUserClass(plugin).getProtectionDomain().getCodeSource().getLocation().toURI()));
        } catch (java.net.URISyntaxException | RuntimeException e) {
            return Optional.empty();
        }
    }

    /**
     * Plugin has only a client part
     * @param pluginId: String plugin
     * @return true if client only
     */
    public synchronized boolean isClientOnly(String pluginId) {
        return byId.get(pluginId) instanceof ClientOnlyPlugin;
    }

    /**
     * The checked client manifest of a plugin with a client part
     */
    public synchronized Optional<org.fream.plugin.client.ClientManifest> clientManifest(String pluginId) {
        return Optional.ofNullable(clientManifests.get(pluginId));
    }

    /**
     * Setting key of the on switch
     * @param pluginId: String plugin
     * @return String key
     */
    public static String enabledSettingKey(String pluginId) {
        return "plugin." + pluginId + ".enabled";
    }

    /**
     * An on/off switch for every plugin with a usable id, also rejected ones: the admin's choice is kept
     */
    @Override
    public List<SettingDefinition> getInitialSettings() {
        List<SettingDefinition> settings = new ArrayList<>();
        for (FreamPlugin plugin : allPlugins()) {
            PluginDescriptor d = safeDescriptor(plugin);
            if (d != null && d.id() != null && PluginChecks.ID.matcher(d.id()).matches()
                    && settings.stream().noneMatch(s -> s.key().equals(enabledSettingKey(d.id())))) {
                settings.add(new SettingDefinition("Plugin " + (d.name() == null ? d.id() : d.name()) + " enabled",
                        enabledSettingKey(d.id()), SettingCategory.PLUGINS, "true"));
            }
        }
        return settings;
    }

    /**
     * Checks all plugins and enables those switched on, after the settings exist and the web layer is ready
     */
    @EventListener(ApplicationReadyEvent.class)
    public synchronized void start() {
        if (started) {
            return;
        }
        started = true;
        Map<String, List<String>> endpoints = endpointsByClass();
        List<PluginChecks.Candidate> candidates = new ArrayList<>();
        Map<String, FreamPlugin> byClass = new HashMap<>();
        for (FreamPlugin plugin : allPlugins()) {
            String className = classNameOf(plugin);
            byClass.put(className, plugin);
            PluginDescriptor d = safeDescriptor(plugin);
            String pkg = d != null && d.id() != null ? PluginChecks.packageOf(d.id()) : null;
            candidates.add(new PluginChecks.Candidate(d, className,
                    pkg == null ? List.of() : pathsIn(pkg, endpoints), pkg == null ? List.of() : replacedCoreInterfaces(pkg)));
        }
        PluginChecks.Result checked = PluginChecks.check(candidates,
                SemVer.parse(PluginApi.VERSION), backendVersion.semVer());
        PluginChecks.Result result = withClientCheck(withDatabaseCheck(withManifestCheck(checked, candidates, byClass)),
                candidates, byClass);
        order = result.order();

        for (PluginChecks.Candidate c : candidates) {
            PluginDescriptor d = c.descriptor();
            if (d == null || d.id() == null || !PluginChecks.ID.matcher(d.id()).matches()) {
                log.warn("[Plugins] {} rejected: {}", c.className(), result.problems().get(d == null || d.id() == null || d.id().isBlank() ? c.className() : d.id()));
                continue;
            }
            List<String> problems = result.problems().get(d.id());
            if (problems != null) {
                // Duplicate ids: the entry is shown once, rejected
                infos.put(d.id(), new PluginInfo(d, PluginState.REJECTED, problems));
                log.warn("[Plugins] {} {} rejected: {}", d.id(), d.version(), problems);
            } else {
                byId.put(d.id(), byClass.get(c.className()));
                infos.put(d.id(), new PluginInfo(d, PluginState.DISABLED, List.of()));
            }
        }
        refresh();
        log.info("[Plugins] {} found, enabled: {}", infos.size(),
                infos.values().stream().filter(PluginInfo::enabled).map(PluginInfo::id).toList());
    }

    /**
     * Server shutdown: every running plugin gets onDisable, users before what they need, so its threads end while
     * the database and the other services still work, the switches stay as they are
     */
    @jakarta.annotation.PreDestroy
    public synchronized void stopAll() {
        List<String> reversed = new ArrayList<>(order);
        java.util.Collections.reverse(reversed);
        for (String id : reversed) {
            PluginInfo info = infos.get(id);
            if (info == null || info.state() != PluginState.ENABLED) continue;
            try {
                byId.get(id).onDisable();
            } catch (RuntimeException e) {
                log.warn("[Plugins] {} onDisable failed", id, e);
            }
            infos.put(id, new PluginInfo(info.descriptor(), PluginState.DISABLED, List.of()));
        }
    }

    /**
     * Switches a plugin on or off, setting + state, plugins that need it follow: switched off, they wait, switched
     * on again, they run again, if they are switched on themselves
     * @return the plugin afterwards
     * @throws IllegalArgumentException unknown plugin
     * @throws IllegalStateException    a rejected plugin cannot be switched on
     */
    public synchronized PluginInfo setEnabled(String pluginId, boolean enabled) {
        PluginInfo info = infos.get(pluginId);
        if (info == null) {
            throw new IllegalArgumentException("Unknown plugin: " + pluginId);
        }
        if (enabled && info.state() == PluginState.REJECTED) {
            throw new IllegalStateException("Plugin " + pluginId + " is rejected: " + String.join("; ", info.problems()));
        }
        settingsService.updateSettingValue(enabledSettingKey(pluginId), String.valueOf(enabled));
        if (enabled) {
            // switching on again retries a failed start
            failedStarts.remove(pluginId);
        }
        refresh();
        return infos.get(pluginId);
    }

    /**
     * Recomputes all states from the switches, calls onEnable / onDisable where the state changes
     * 1. which plugins may run, switched on, start did not fail, everything they need may run,
     * 2. stop those that may not run any more, users before what they need,
     * 3. start the others, dependencies first, a plugin only starts when what it needs is really running
     */
    private void refresh() {
        Map<String, Boolean> mayRun = new HashMap<>();
        for (String id : order) {
            boolean ok = settingsService.getBooleanSetting(enabledSettingKey(id), true) && !failedStarts.containsKey(id)
                    && requiredDependencies(id).stream().allMatch(dep -> mayRun.getOrDefault(dep, false));
            mayRun.put(id, ok);
        }
        List<String> reversed = new ArrayList<>(order);
        java.util.Collections.reverse(reversed);
        for (String id : reversed) {
            PluginInfo info = infos.get(id);
            if (info.state() == PluginState.ENABLED && !mayRun.get(id)) {
                try {
                    byId.get(id).onDisable();
                } catch (RuntimeException e) {
                    log.warn("[Plugins] {} onDisable failed", id, e);
                }
                infos.put(id, new PluginInfo(info.descriptor(), PluginState.DISABLED, List.of()));
            }
        }
        for (String id : order) {
            PluginInfo info = infos.get(id);
            boolean switchedOn = settingsService.getBooleanSetting(enabledSettingKey(id), true);
            List<String> notRunning = requiredDependencies(id).stream()
                    .filter(dep -> infos.get(dep).state() != PluginState.ENABLED).toList();
            if (info.state() == PluginState.ENABLED) {
                continue;
            }
            if (!switchedOn) {
                infos.put(id, new PluginInfo(info.descriptor(), PluginState.DISABLED, List.of()));
            } else if (failedStarts.containsKey(id)) {
                infos.put(id, new PluginInfo(info.descriptor(), PluginState.DISABLED,
                        List.of("Start failed: " + failedStarts.get(id) + " (switch it on again to retry)")));
            } else if (!notRunning.isEmpty()) {
                infos.put(id, new PluginInfo(info.descriptor(), PluginState.WAITING_FOR_DEPENDENCY,
                        notRunning.stream().map(dep -> "Waits for plugin " + dep + ", which is not running").toList()));
            } else {
                try {
                    byId.get(id).onEnable();
                    infos.put(id, new PluginInfo(info.descriptor(), PluginState.ENABLED, List.of()));
                } catch (RuntimeException e) {
                    log.error("[Plugins] {} onEnable failed", id, e);
                    failedStarts.put(id, String.valueOf(e));
                    infos.put(id, new PluginInfo(info.descriptor(), PluginState.DISABLED,
                            List.of("Start failed: " + e + " (switch it on again to retry)")));
                }
            }
        }
    }

    /**
     * Helper Method: Ids of the required dependencies
     * @param id: String plugin
     * @return List of ids
     */
    private List<String> requiredDependencies(String id) {
        return infos.get(id).descriptor().dependencies().stream()
                .filter(dep -> dep != null && !dep.optional() && infos.containsKey(dep.pluginId()))
                .map(PluginDependency::pluginId)
                .toList();
    }

    /**
     * Class of a loaded, not rejected plugin: where its files come from
     */
    public synchronized Optional<Class<?>> pluginClass(String pluginId) {
        FreamPlugin plugin = byId.get(pluginId);
        return plugin == null ? Optional.empty() : Optional.of(ClassUtils.getUserClass(plugin));
    }

    /**
     * All known plugins
     * @return List of infos
     */
    @Override
    public synchronized List<PluginInfo> findAll() {
        return List.copyOf(infos.values());
    }

    /**
     * Plugin by id
     * @param pluginId: String
     * @return Optional info
     */
    @Override
    public synchronized Optional<PluginInfo> find(String pluginId) {
        return Optional.ofNullable(infos.get(pluginId));
    }

    /**
     * Plugin is switched on and accepted
     * @param pluginId: String
     * @return true if enabled
     */
    @Override
    public synchronized boolean isEnabled(String pluginId) {
        PluginInfo info = infos.get(pluginId);
        return info != null && info.enabled();
    }

    /**
     * Rights of core and accepted plugins
     * @return List of rights
     */
    @Override
    public synchronized List<PermissionDefinition> allPermissions() {
        Map<String, PermissionDefinition> all = new LinkedHashMap<>();
        for (PermissionContributor contributor : permissionContributors.orderedStream().toList()) {
            for (PermissionDefinition p : contributor.getPermissions()) {
                all.putIfAbsent(p.key(), p);
            }
        }
        for (PluginInfo info : infos.values()) {
            if (info.state() == PluginState.REJECTED) {
                continue;
            }
            String use = usePermission(info.id());
            all.putIfAbsent(use, new PermissionDefinition(use, "Use plugin " + info.descriptor().name(),
                    "Use the functions of the plugin " + info.descriptor().name(), true));
            for (PermissionDefinition p : info.descriptor().permissions()) {
                all.putIfAbsent(p.key(), p);
            }
        }
        return List.copyOf(all.values());
    }

    /**
     * The right every plugin gets automatically: using it at all
     */
    public static String usePermission(String pluginId) {
        return "plugin." + pluginId + ".use";
    }

    /**
     * Limits of the core and of all plugins that are not rejected
     */
    public synchronized List<LimitDefinition> allLimits() {
        Map<String, LimitDefinition> all = new LinkedHashMap<>();
        for (PermissionContributor contributor : permissionContributors.orderedStream().toList()) {
            for (LimitDefinition l : contributor.getLimits()) {
                all.putIfAbsent(l.key(), l);
            }
        }
        for (PluginInfo info : infos.values()) {
            if (info.state() != PluginState.REJECTED) {
                for (LimitDefinition l : info.descriptor().limits()) {
                    all.putIfAbsent(l.key(), l);
                }
            }
        }
        return List.copyOf(all.values());
    }

    /**
     * A plugin whose schema / migrations failed is rejected, its tables are not as it expects
     */
    private PluginChecks.Result withDatabaseCheck(PluginChecks.Result result) {
        org.fream.plugin.data.PluginSchemaInitializer initializer = schemas.getIfAvailable();
        if (initializer == null || initializer.problems().isEmpty()) {
            return result;
        }
        Map<String, List<String>> problems = new LinkedHashMap<>(result.problems());
        List<String> order = new ArrayList<>(result.order());
        initializer.problems().forEach((id, problem) -> {
            problems.computeIfAbsent(id, _ -> new ArrayList<>()).add(problem);
            order.remove(id);
        });
        return new PluginChecks.Result(problems, order);
    }

    /**
     * Helper Method: Plugin from a jar must describe itself as its fream-plugin.properties, the launcher decided on those
     * Same id and version, else it and the plugins needing it are rejected
     * @param result: Result of the checks
     * @param candidates: List of candidates
     * @param byClass: Map class name to plugin
     * @return Result with manifest problems
     */
    private PluginChecks.Result withManifestCheck(PluginChecks.Result result, List<PluginChecks.Candidate> candidates,
                                                  Map<String, FreamPlugin> byClass) {
        org.fream.plugin.launch.PluginBootstrap.Launch started = launch.getIfAvailable();
        if (started == null || started.result() == null) {
            return result;
        }
        Map<String, List<String>> problems = new LinkedHashMap<>(result.problems());
        List<String> order = new ArrayList<>(result.order());
        for (PluginChecks.Candidate c : candidates) {
            PluginDescriptor d = c.descriptor();
            FreamPlugin plugin = byClass.get(c.className());
            if (d == null || d.id() == null || plugin == null
                    || ClassUtils.getUserClass(plugin).getClassLoader() != started.classLoader()
                    || started.classLoader() == PluginRegistry.class.getClassLoader()) {
                // not from a plugin jar, built in or tests
                continue;
            }
            org.fream.plugin.launch.LaunchRecord record = started.result().state().plugins().get(d.id());
            if (record == null || !record.loaded() || !java.util.Objects.equals(record.version(), d.version())) {
                problems.computeIfAbsent(d.id(), _ -> new ArrayList<>()).add("descriptor() (id " + d.id() + ", version "
                        + d.version() + ") differs from the fream-plugin.properties of its jar"
                        + (record == null ? "" : " (version " + record.version() + ")"));
                order.remove(d.id());
            }
        }
        // Users of a now rejected plugin wait for it, refresh handles that, they stay in the order
        return new PluginChecks.Result(problems, order);
    }

    /**
     * Plugins with a client part need a valid fream-client/plugin.json, otherwise rejected
     */
    private PluginChecks.Result withClientCheck(PluginChecks.Result result, List<PluginChecks.Candidate> candidates,
                                                Map<String, FreamPlugin> byClass) {
        Map<String, List<String>> problems = new LinkedHashMap<>(result.problems());
        List<String> order = new ArrayList<>(result.order());
        for (PluginChecks.Candidate c : candidates) {
            PluginDescriptor d = c.descriptor();
            if (d == null || d.id() == null || d.clientBundle() == null || d.clientBundle().isBlank()) continue;
            FreamPlugin plugin = byClass.get(c.className());
            java.nio.file.Path location;
            if (plugin instanceof ClientOnlyPlugin co) {
                location = co.jar();
            } else {
                try {
                    location = java.nio.file.Path.of(ClassUtils.getUserClass(plugin).getProtectionDomain().getCodeSource().getLocation().toURI());
                } catch (java.net.URISyntaxException | RuntimeException e) {
                    continue;
                }
            }
            List<String> own = new ArrayList<>();
            org.fream.plugin.client.ClientManifest m = org.fream.plugin.client.ClientManifest.read(location, own,
                    org.fream.plugin.client.ClientManifest.Limits.of(settingsService));
            if (own.isEmpty() && m != null) {
                clientManifests.put(d.id(), m);
            } else {
                problems.computeIfAbsent(d.id(), _ -> new ArrayList<>()).addAll(own);
                order.remove(d.id());
            }
        }
        return new PluginChecks.Result(problems, order);
    }

    /**
     * Helper Method: Descriptor, null if the plugin throws
     * @param plugin: FreamPlugin
     * @return PluginDescriptor or null
     */
    private static PluginDescriptor safeDescriptor(FreamPlugin plugin) {
        try {
            return plugin.descriptor();
        } catch (RuntimeException e) {
            log.error("[Plugins] {}.descriptor() failed", ClassUtils.getUserClass(plugin).getName(), e);
            return null;
        }
    }

    /**
     * Request paths per controller class
     */
    private Map<String, List<String>> endpointsByClass() {
        Map<String, List<String>> result = new HashMap<>();
        for (RequestMappingHandlerMapping mapping : context.getBeansOfType(RequestMappingHandlerMapping.class).values()) {
            for (Map.Entry<RequestMappingInfo, HandlerMethod> e : mapping.getHandlerMethods().entrySet()) {
                String className = ClassUtils.getUserClass(e.getValue().getBeanType()).getName();
                result.computeIfAbsent(className, _ -> new ArrayList<>()).addAll(e.getKey().getPatternValues());
            }
        }
        return result;
    }

    /**
     * Helper Method: Endpoint paths of a package
     * @param pkg: String package
     * @param endpoints: Map class to paths
     * @return List of paths
     */
    private static List<String> pathsIn(String pkg, Map<String, List<String>> endpoints) {
        List<String> paths = new ArrayList<>();
        endpoints.forEach((className, list) -> {
            if (className.startsWith(pkg + ".")) {
                paths.addAll(list);
            }
        });
        return paths;
    }

    /**
     * Core interfaces that beans of the package implement while the core has its own bean for them
     */
    private List<String> replacedCoreInterfaces(String pkg) {
        List<String> replaced = new ArrayList<>();
        for (String beanName : context.getBeanDefinitionNames()) {
            Class<?> type = context.getType(beanName);
            if (type == null) continue;
            Class<?> userType = ClassUtils.getUserClass(type);
            if (!userType.getName().startsWith(pkg + ".")) continue;
            for (Class<?> iface : ClassUtils.getAllInterfacesForClassAsSet(userType)) {
                if (!iface.getName().startsWith("org.fream.")
                        || iface.getName().startsWith(PluginChecks.PLUGIN_PACKAGE_ROOT)
                        || EXTENSION_POINTS.stream().anyMatch(ep -> ep.isAssignableFrom(iface))) {
                    continue;
                }
                boolean coreHasOne = java.util.Arrays.stream(context.getBeanNamesForType(iface)).anyMatch(other -> {
                    Class<?> otherType = context.getType(other);
                    return otherType != null && !ClassUtils.getUserClass(otherType).getName().startsWith(PluginChecks.PLUGIN_PACKAGE_ROOT);
                });
                if (coreHasOne && !replaced.contains(iface.getName())) {
                    replaced.add(iface.getName());
                }
            }
        }
        return replaced;
    }
}
