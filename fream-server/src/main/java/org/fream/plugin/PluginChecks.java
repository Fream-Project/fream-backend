package org.fream.plugin;

import java.util.*;
import java.util.regex.Pattern;

/**
 * The rules a plugin must meet to be enabled, pure logic, no Spring: every rule is tested on its own
 * Problems are texts for the admin, a plugin with problems is rejected
 */
public final class PluginChecks {

    public static final Pattern ID = Pattern.compile("[a-z0-9][a-z0-9-]{1,39}");
    public static final String PLUGIN_PACKAGE_ROOT = "org.fream.plugins.";
    static final Pattern ADMIN_PAGE_KEY = Pattern.compile("[a-z0-9][a-z0-9-]{0,39}");

    /**
     * A plugin found in the server, with what the server found out about its code
     */
    public record Candidate(
            PluginDescriptor descriptor,
            String className,
            /* request paths of the controllers in the plugin's package */
            List<String> endpointPaths,
            /* core interfaces its beans implement although the core has its own bean for them */
            List<String> replacedCoreInterfaces
    ) {
        public Candidate {
            endpointPaths = endpointPaths == null ? List.of() : List.copyOf(endpointPaths);
            replacedCoreInterfaces = replacedCoreInterfaces == null ? List.of() : List.copyOf(replacedCoreInterfaces);
        }
    }

    /**
     * @param problems: Map<String, List<String>> rejected plugins, by id, or by class name if the id is unusable and
     * why
     * @param order: List<String> plugins without problems, dependencies before the plugins that need them
     */
    public record Result(Map<String, List<String>> problems, List<String> order) {
    }

    private PluginChecks() {
    }

    /**
     * Java package of a plugin: org.fream.plugins.<id with '-' as '_'>.
     */
    public static String packageOf(String pluginId) {
        return PLUGIN_PACKAGE_ROOT + pluginId.replace('-', '_');
    }

    /**
     * Path prefix of the plugin endpoints
     * @param pluginId: String plugin
     * @return String /api/plugins/<id>
     */
    public static String endpointPrefix(String pluginId) {
        return "/api/plugins/" + pluginId;
    }

    /**
     * @param backendVersion: Optional<SemVer> version of this backend, empty if unknown, then backend requirements are
     * not checked
     */
    public static Result check(List<Candidate> candidates, SemVer apiVersion, Optional<SemVer> backendVersion) {
        Map<String, List<String>> problems = new LinkedHashMap<>();
        Map<String, Candidate> byId = new LinkedHashMap<>();
        Map<String, Integer> idCount = new HashMap<>();
        for (Candidate c : candidates) {
            if (c.descriptor() != null && c.descriptor().id() != null) {
                idCount.merge(c.descriptor().id(), 1, Integer::sum);
            }
        }

        for (Candidate c : candidates) {
            PluginDescriptor d = c.descriptor();
            if (d == null) {
                problems.computeIfAbsent(c.className(), _ -> new ArrayList<>()).add("descriptor() returned null");
                continue;
            }
            String id = d.id();
            if (id == null || !ID.matcher(id).matches()) {
                problems.computeIfAbsent(id == null || id.isBlank() ? c.className() : id, _ -> new ArrayList<>())
                        .add("Invalid id '" + id + "': 2-40 characters, lower case letters, digits and '-', "
                                + "starting with a letter or digit");
                continue;
            }
            List<String> own = problems.computeIfAbsent(id, _ -> new ArrayList<>());
            if (idCount.get(id) > 1) {
                own.add("Id '" + id + "' is used by " + idCount.get(id) + " plugins (" + c.className() + ")");
                continue;
            }
            byId.put(id, c);
            checkOwn(c, apiVersion, backendVersion, own);
        }

        // dependencies missing, wrong version, rejected or cyclic, repeat until nothing changes
        // a rejected dependency rejects its users transitively
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Candidate c : byId.values()) {
                String id = c.descriptor().id();
                List<String> own = problems.get(id);
                if (!own.isEmpty()) {
                    continue;
                }
                for (PluginDependency dep : c.descriptor().dependencies()) {
                    Optional<String> problem = dependencyProblem(id, dep, byId, problems);
                    if (problem.isPresent()) {
                        own.add(problem.get());
                        changed = true;
                        break;
                    }
                }
            }
        }

        List<String> valid = byId.keySet().stream().filter(id -> problems.get(id).isEmpty()).toList();
        List<String> order = new ArrayList<>();
        Set<String> inCycle = topologicalOrder(valid, byId, order);
        for (String id : inCycle) {
            problems.get(id).add("Circular dependency between plugins: " + String.join(", ", inCycle));
        }
        // Users of a plugin in a cycle are rejected too
        if (!inCycle.isEmpty()) {
            order.removeIf(id -> requiresAny(byId.get(id), inCycle, byId, new HashSet<>()));
            for (String id : valid) {
                if (!inCycle.contains(id) && !order.contains(id) && problems.get(id).isEmpty()) {
                    problems.get(id).add("Needs a plugin with a circular dependency");
                }
            }
        }
        problems.values().removeIf(List::isEmpty);
        return new Result(problems, order);
    }

    /**
     * Helper Method: Checks id, versions and paths of one plugin
     * @param c: Candidate plugin
     * @param apiVersion: SemVer of the plugin API
     * @param backendVersion: Optional SemVer of the server
     * @param own: List for problems
     */
    private static void checkOwn(Candidate c, SemVer apiVersion, Optional<SemVer> backendVersion, List<String> own) {
        PluginDescriptor d = c.descriptor();
        String id = d.id();
        if (d.name() == null || d.name().isBlank()) {
            own.add("Name is missing");
        }
        try {
            SemVer.parse(d.version());
        } catch (IllegalArgumentException e) {
            own.add("Version: " + e.getMessage());
        }
        String pkg = c.className().contains(".") ? c.className().substring(0, c.className().lastIndexOf('.')) : "";
        String expected = packageOf(id);
        if (!pkg.equals(expected) && !pkg.startsWith(expected + ".")) {
            own.add("Plugin class must be in the package " + expected + " (is " + (pkg.isEmpty() ? "<default>" : pkg) + ")");
        }
        requirement("plugin API", d.requiredApi(), Optional.of(apiVersion), own);
        requirement("backend", d.requiredBackend(), backendVersion, own);
        try {
            VersionRange.parse(d.requiredClient());
        } catch (IllegalArgumentException e) {
            own.add("Client requirement: " + e.getMessage());
        }
        relativePath("Client bundle", d.clientBundle(), own);
        relativePath("Config page", d.configPage(), own);
        if (d.clientRequired() && (d.clientBundle() == null || d.clientBundle().isBlank())) {
            own.add("Client part is marked as required, but there is no client bundle");
        }

        Set<String> keys = new HashSet<>();
        for (PermissionDefinition p : d.permissions()) {
            if (p == null || p.key() == null || !p.key().startsWith("plugin." + id + ".")
                    || !p.key().substring(("plugin." + id + ".").length()).matches("[a-z0-9][a-z0-9.-]*")) {
                own.add("Permission '" + (p == null ? null : p.key()) + "' must be named plugin." + id + ".<name>");
            } else if (p.key().equals("plugin." + id + ".use")) {
                own.add("Permission plugin." + id + ".use is created automatically");
            } else if (!keys.add(p.key())) {
                own.add("Permission " + p.key() + " is declared twice");
            }
        }

        Set<String> limitKeys = new HashSet<>();
        for (LimitDefinition l : d.limits()) {
            if (l == null || l.key() == null || !l.key().startsWith("plugin." + id + ".")
                    || !l.key().substring(("plugin." + id + ".").length()).matches("[a-z0-9][a-z0-9._-]*")) {
                own.add("Limit '" + (l == null ? null : l.key()) + "' must be named plugin." + id + ".<name>");
            } else if (keys.contains(l.key()) || !limitKeys.add(l.key())) {
                own.add("Limit " + l.key() + " is declared twice (or as a permission too)");
            } else if (l.defaultValue() < LimitDefinition.UNLIMITED) {
                own.add("Limit " + l.key() + " has a negative default (only -1 = unlimited)");
            }
        }

        Set<String> pageKeys = new HashSet<>();
        for (AdminPage page : d.adminPages()) {
            if (page == null || page.key() == null || !ADMIN_PAGE_KEY.matcher(page.key()).matches()) {
                own.add("Admin page '" + (page == null ? null : page.key()) + "' needs a key of a-z, 0-9 and -");
                continue;
            }
            if (!pageKeys.add(page.key())) {
                own.add("Admin page " + page.key() + " is declared twice");
            }
            if (page.title() == null || page.title().isBlank()) {
                own.add("Admin page " + page.key() + " has no title");
            }
            if (page.path() == null || page.path().isBlank()) {
                own.add("Admin page " + page.key() + " has no path");
            }
            relativePath("Admin page " + page.key(), page.path(), own);
            String right = page.permission();
            boolean ownRight = right != null && (keys.contains(right) || right.equals("plugin." + id + ".use"));
            boolean coreRight = right != null && right.startsWith("admin.");
            if (!ownRight && !coreRight) {
                own.add("Admin page " + page.key() + " needs a right of the plugin or a core admin right (is " + right + ")");
            }
            if (page.badge() != null && (page.badge().isBlank() || page.badge().startsWith("/")
                    || List.of(page.badge().split("/")).contains(".."))) {
                own.add("Badge of admin page " + page.key() + " must be a path below " + endpointPrefix(id) + "/");
            }
        }

        String prefix = endpointPrefix(id);
        for (String path : c.endpointPaths()) {
            if (!(path.equals(prefix) || path.startsWith(prefix + "/"))) {
                own.add("Endpoint " + path + " is outside " + prefix + "/");
            }
        }
        for (String replaced : c.replacedCoreInterfaces()) {
            own.add("Replaces the core implementation of " + replaced);
        }
        Set<String> depIds = new HashSet<>();
        for (PluginDependency dep : d.dependencies()) {
            if (dep == null || dep.pluginId() == null) {
                own.add("Dependency without plugin id");
                continue;
            }
            if (dep.pluginId().equals(id)) {
                own.add("Depends on itself");
            }
            if (!depIds.add(dep.pluginId())) {
                own.add("Dependency " + dep.pluginId() + " is declared twice");
            }
            try {
                VersionRange.parse(dep.versions());
            } catch (IllegalArgumentException e) {
                own.add("Dependency " + dep.pluginId() + ": " + e.getMessage());
            }
        }
    }

    /**
     * Helper Method: Version range matches
     * @param what: String name for the message
     * @param range: String version range
     * @param actual: Optional SemVer present
     * @param own: List for problems
     */
    private static void requirement(String what, String range, Optional<SemVer> actual, List<String> own) {
        VersionRange parsed;
        try {
            parsed = VersionRange.parse(range);
        } catch (IllegalArgumentException e) {
            own.add("Required " + what + " version: " + e.getMessage());
            return;
        }
        if (actual.isPresent() && !parsed.matches(actual.get())) {
            own.add("Needs " + what + " " + range + ", this server has " + actual.get());
        }
    }

    /**
     * Helper Method: Path is relative and stays inside
     * @param what: String name for the message
     * @param path: String path
     * @param own: List for problems
     */
    private static void relativePath(String what, String path, List<String> own) {
        if (path == null || path.isBlank()) {
            return;
        }
        String p = path.replace('\\', '/');
        if (p.startsWith("/") || p.matches("[A-Za-z]:.*") || List.of(p.split("/")).contains("..")) {
            own.add(what + " must be a path inside the plugin jar: " + path);
        }
    }

    /**
     * Helper Method: Problem of one dependency
     * @param id: String plugin
     * @param dep: PluginDependency
     * @param byId: Map of candidates
     * @param problems: Map of problems found so far
     * @return Optional problem
     */
    private static Optional<String> dependencyProblem(String id, PluginDependency dep, Map<String, Candidate> byId,
                                                      Map<String, List<String>> problems) {
        if (dep == null || dep.pluginId() == null) {
            // reported by checkOwn
            return Optional.empty();
        }
        Candidate other = byId.get(dep.pluginId());
        if (other == null) {
            return dep.optional() ? Optional.empty() : Optional.of("Needs plugin " + dep.pluginId() + ", which is not installed");
        }
        boolean versionOk;
        try {
            versionOk = VersionRange.parse(dep.versions()).matches(SemVer.parse(other.descriptor().version()));
        } catch (IllegalArgumentException e) {
            versionOk = false;
        }
        if (!versionOk) {
            return Optional.of("Needs plugin " + dep.pluginId() + " " + dep.versions() + ", installed is "
                    + other.descriptor().version());
        }
        if (!problems.get(dep.pluginId()).isEmpty() && !dep.optional()) {
            return Optional.of("Needs plugin " + dep.pluginId() + ", which is rejected");
        }
        return Optional.empty();
    }

    /**
     * Fills order, dependencies first and returns the plugins on a cycle
     */
    private static Set<String> topologicalOrder(List<String> valid, Map<String, Candidate> byId, List<String> order) {
        Map<String, Integer> missing = new LinkedHashMap<>();
        Map<String, List<String>> users = new HashMap<>();
        for (String id : valid) {
            int count = 0;
            for (PluginDependency dep : byId.get(id).descriptor().dependencies()) {
                if (valid.contains(dep.pluginId())) {
                    count++;
                    users.computeIfAbsent(dep.pluginId(), _ -> new ArrayList<>()).add(id);
                }
            }
            missing.put(id, count);
        }
        Deque<String> ready = new ArrayDeque<>();
        missing.forEach((id, count) -> {
            if (count == 0) ready.add(id);
        });
        while (!ready.isEmpty()) {
            String id = ready.poll();
            order.add(id);
            for (String user : users.getOrDefault(id, List.of())) {
                if (missing.merge(user, -1, Integer::sum) == 0) {
                    ready.add(user);
                }
            }
        }
        Set<String> rest = new java.util.TreeSet<>(valid);
        order.forEach(rest::remove);
        // Only the plugins that are on a cycle themselves, the others wait on them
        Set<String> cycle = new java.util.TreeSet<>();
        for (String id : rest) {
            if (reaches(id, id, byId, rest, new HashSet<>())) {
                cycle.add(id);
            }
        }
        return cycle;
    }

    /**
     * Helper Method: Dependency path from a plugin to a target
     * @param from: String start plugin
     * @param target: String target plugin
     * @param byId: Map of candidates
     * @param within: Set of plugins considered
     * @param seen: Set of visited plugins
     * @return true if reachable
     */
    private static boolean reaches(String from, String target, Map<String, Candidate> byId, Set<String> within, Set<String> seen) {
        for (PluginDependency dep : byId.get(from).descriptor().dependencies()) {
            if (!within.contains(dep.pluginId())) continue;
            if (dep.pluginId().equals(target)) return true;
            if (seen.add(dep.pluginId()) && reaches(dep.pluginId(), target, byId, within, seen)) return true;
        }
        return false;
    }

    /**
     * Helper Method: Plugin needs one of the ids, transitively
     * @param c: Candidate plugin
     * @param ids: Set of plugin ids
     * @param byId: Map of candidates
     * @param seen: Set of visited plugins
     * @return true if needed
     */
    private static boolean requiresAny(Candidate c, Set<String> ids, Map<String, Candidate> byId, Set<String> seen) {
        for (PluginDependency dep : c.descriptor().dependencies()) {
            if (ids.contains(dep.pluginId())) return true;
            Candidate next = byId.get(dep.pluginId());
            if (next != null && seen.add(dep.pluginId()) && requiresAny(next, ids, byId, seen)) return true;
        }
        return false;
    }
}
