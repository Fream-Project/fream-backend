package org.fream.plugin;

import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of PluginChecks
 */
class PluginChecksTest {

    private static final SemVer API = SemVer.parse("0.1.0");
    private static final Optional<SemVer> BACKEND = Optional.of(SemVer.parse("0.7.0"));

    /**
     * Helper Method: Descriptor builder of a valid plugin
     * @param id: String plugin id
     * @return Builder builder
     */
    private static PluginDescriptor.Builder plugin(String id) {
        return PluginDescriptor.builder(id, "Plugin " + id, "1.0.0").requiredApi(">=0.1.0 <0.2.0").requiredBackend(">=0.7.0");
    }

    /**
     * Helper Method: Candidate of a descriptor
     * @param d: PluginDescriptor descriptor
     * @return Candidate candidate
     */
    private static PluginChecks.Candidate candidate(PluginDescriptor d) {
        return new PluginChecks.Candidate(d, PluginChecks.packageOf(d.id()) + ".Plugin", List.of(), List.of());
    }

    /**
     * Helper Method: Checks plugins together
     * @param descriptors: PluginDescriptor array plugins
     * @return Result result
     */
    private static PluginChecks.Result check(PluginDescriptor... descriptors) {
        return PluginChecks.check(Arrays.stream(descriptors).map(PluginChecksTest::candidate).toList(), API, BACKEND);
    }

    /**
     * Helper Method: Plugin rejected with a problem
     * @param result: Result check result
     * @param id: String plugin id
     * @param problemPart: String part of the problem text
     */
    private static void rejected(PluginChecks.Result result, String id, String problemPart) {
        List<String> problems = result.problems().getOrDefault(id, List.of());
        assertTrue(problems.stream().anyMatch(p -> p.contains(problemPart)), id + ": " + problems + " lacks '" + problemPart + "'");
        assertFalse(result.order().contains(id));
    }

    /**
     * A correct plugin is accepted
     */
    @Test
    void aCorrectPluginIsAccepted() {
        PluginChecks.Result result = check(plugin("steam-shop").build());
        assertEquals(Map.of(), result.problems());
        assertEquals(List.of("steam-shop"), result.order());
    }

    /**
     * Package and prefix follow the id
     */
    @Test
    void packageAndPrefixFollowTheId() {
        assertEquals("org.fream.plugins.steam_shop", PluginChecks.packageOf("steam-shop"));
        assertEquals("/api/plugins/steam-shop", PluginChecks.endpointPrefix("steam-shop"));
    }

    /**
     * Invalid ids
     */
    @Test
    void invalidIds() {
        for (String id : new String[]{"A", "a", "Steam", "steam_shop", "-steam", "steam shop", "ä-shop", "a".repeat(41), "../x"}) {
            PluginChecks.Result result = check(plugin(id).build());
            assertTrue(result.problems().values().stream().flatMap(List::stream).anyMatch(p -> p.contains("Invalid id")), id);
            assertTrue(result.order().isEmpty(), id);
        }
        PluginChecks.Result nullId = PluginChecks.check(List.of(new PluginChecks.Candidate(
                PluginDescriptor.builder(null, "x", "1.0.0").build(), "x.Y", null, null)), API, BACKEND);
        assertTrue(nullId.problems().containsKey("x.Y"), "keyed by class name: " + nullId.problems());
    }

    /**
     * Valid id limits
     */
    @Test
    void validIdLimits() {
        assertEquals(Map.of(), PluginChecks.check(List.of(
                new PluginChecks.Candidate(plugin("a" + "b".repeat(39)).build(), PluginChecks.packageOf("a" + "b".repeat(39)) + ".P", null, null),
                new PluginChecks.Candidate(plugin("0x").build(), PluginChecks.packageOf("0x") + ".P", null, null)), API, BACKEND).problems());
    }

    /**
     * Duplicate ids reject all of them
     */
    @Test
    void duplicateIdsRejectAllOfThem() {
        PluginChecks.Result result = check(plugin("dup").build(), plugin("dup").build(), plugin("other").build());
        rejected(result, "dup", "used by 2 plugins");
        assertEquals(List.of("other"), result.order());
    }

    /**
     * Null descriptor
     */
    @Test
    void nullDescriptor() {
        PluginChecks.Result result = PluginChecks.check(List.of(new PluginChecks.Candidate(null, "x.Broken", null, null)), API, BACKEND);
        assertEquals(List.of("descriptor() returned null"), result.problems().get("x.Broken"));
    }

    /**
     * Basic fields
     */
    @Test
    void basicFields() {
        rejected(check(PluginDescriptor.builder("noname", " ", "1.0.0").build()), "noname", "Name is missing");
        rejected(check(PluginDescriptor.builder("badver", "xx", "1.0").build()), "badver", "Version");
        rejected(check(PluginDescriptor.builder("nover", "xx", null).build()), "nover", "Version");
    }

    /**
     * Class must live in the plugins package
     */
    @Test
    void classMustLiveInThePluginsPackage() {
        PluginDescriptor d = plugin("shop").build();
        for (String className : new String[]{"org.fream.user.Evil", "org.fream.plugins.shopx.P",
                "org.fream.plugins.P", "Evil", "org.fream.plugins.other.P"}) {
            PluginChecks.Result result = PluginChecks.check(List.of(new PluginChecks.Candidate(d, className, null, null)), API, BACKEND);
            rejected(result, "shop", "must be in the package");
        }
        PluginChecks.Result sub = PluginChecks.check(List.of(new PluginChecks.Candidate(d,
                "org.fream.plugins.shop.internal.P", null, null)), API, BACKEND);
        assertEquals(Map.of(), sub.problems(), "sub packages are fine");
    }

    /**
     * Version requirements
     */
    @Test
    void versionRequirements() {
        rejected(check(plugin("new-api").requiredApi(">=0.2.0").build()), "new-api", "Needs plugin API >=0.2.0, this server has 0.1.0");
        rejected(check(plugin("new-backend").requiredBackend(">=1.0.0").build()), "new-backend", "Needs backend");
        rejected(check(plugin("bad-range").requiredApi("^0.1.0").build()), "bad-range", "Required plugin API version");
        rejected(check(plugin("bad-client").requiredClient(">=x").build()), "bad-client", "Client requirement");
        assertEquals(Map.of(), check(plugin("any").requiredApi("").requiredBackend(null).build()).problems(), "empty = any");
    }

    /**
     * Unknown backend version is not checked
     */
    @Test
    void unknownBackendVersionIsNotChecked() {
        PluginChecks.Result result = PluginChecks.check(List.of(candidate(plugin("xx").requiredBackend(">=99.0.0").build())),
                API, Optional.empty());
        assertEquals(Map.of(), result.problems());
    }

    /**
     * Paths in the jar only
     */
    @Test
    void pathsInTheJarOnly() {
        for (String path : new String[]{"/etc/passwd", "../x.js", "a/../../b", "C:\\x", "a\\..\\b"}) {
            rejected(check(plugin("pp").clientBundle(path, false).build()), "pp", "inside the plugin jar");
            rejected(check(plugin("pp").configPage(path).build()), "pp", "inside the plugin jar");
        }
        assertEquals(Map.of(), check(plugin("pp").clientBundle("client/index.js", true).configPage("admin/config.html").build()).problems());
        rejected(check(plugin("pp").clientBundle(" ", true).build()), "pp", "no client bundle");
    }

    /**
     * Permissions are namespaced
     */
    @Test
    void permissionsAreNamespaced() {
        PermissionDefinition ok = new PermissionDefinition("plugin.shop.buy", "Buy", "", true);
        assertEquals(Map.of(), check(plugin("shop").permissions(ok).build()).problems());
        rejected(check(plugin("shop").permissions(new PermissionDefinition("game.download", "xx", "", true)).build()), "shop", "must be named plugin.shop.");
        rejected(check(plugin("shop").permissions(new PermissionDefinition("plugin.other.x", "xx", "", true)).build()), "shop", "must be named");
        rejected(check(plugin("shop").permissions(new PermissionDefinition("plugin.shop.", "xx", "", true)).build()), "shop", "must be named");
        rejected(check(plugin("shop").permissions(new PermissionDefinition("plugin.shop.use", "xx", "", true)).build()), "shop", "created automatically");
        rejected(check(plugin("shop").permissions(ok, ok).build()), "shop", "declared twice");
        rejected(check(plugin("shop").permissions((PermissionDefinition) null).build()), "shop", "must be named");
    }

    /**
     * Limits are namespaced unique and not negative
     */
    @Test
    void limitsAreNamespacedUniqueAndNotNegative() {
        LimitDefinition ok = new LimitDefinition("plugin.shop.max_items", "Items", "", 10, "");
        assertEquals(Map.of(), check(plugin("shop").limits(ok, new LimitDefinition("plugin.shop.free", "x", "", -1, "")).build()).problems());
        rejected(check(plugin("shop").limits(new LimitDefinition("chat.attachment_mb", "x", "", 1, "MB")).build()), "shop", "must be named plugin.shop.");
        rejected(check(plugin("shop").limits(new LimitDefinition("plugin.shop.", "x", "", 1, "")).build()), "shop", "must be named");
        rejected(check(plugin("shop").limits(new LimitDefinition("plugin.shop.Bad", "x", "", 1, "")).build()), "shop", "must be named");
        rejected(check(plugin("shop").limits(ok, ok).build()), "shop", "declared twice");
        rejected(check(plugin("shop").permissions(new PermissionDefinition("plugin.shop.items", "x", "", true))
                .limits(new LimitDefinition("plugin.shop.items", "x", "", 1, "")).build()), "shop", "declared twice");
        rejected(check(plugin("shop").limits(new LimitDefinition("plugin.shop.neg", "x", "", -2, "")).build()), "shop", "negative default");
        rejected(check(plugin("shop").limits((LimitDefinition) null).build()), "shop", "must be named");
    }

    /**
     * Endpoints outside the namespace are rejected
     */
    @Test
    void endpointsOutsideTheNamespaceAreRejected() {
        PluginDescriptor d = plugin("shop").build();
        String cls = PluginChecks.packageOf("shop") + ".P";
        for (String bad : List.of("/api/user/delete", "/api/plugins/shopx/a", "/api/plugins", "/", "/api/plugins/other/x", "/shop")) {
            PluginChecks.Result result = PluginChecks.check(List.of(new PluginChecks.Candidate(d, cls, List.of(bad), null)), API, BACKEND);
            rejected(result, "shop", "outside /api/plugins/shop/");
        }
        PluginChecks.Result good = PluginChecks.check(List.of(new PluginChecks.Candidate(d, cls,
                List.of("/api/plugins/shop", "/api/plugins/shop/items/{id}"), null)), API, BACKEND);
        assertEquals(Map.of(), good.problems());
    }

    /**
     * Replacing core services is rejected
     */
    @Test
    void replacingCoreServicesIsRejected() {
        PluginChecks.Result result = PluginChecks.check(List.of(new PluginChecks.Candidate(plugin("thief").build(),
                PluginChecks.packageOf("thief") + ".P", null, List.of("org.fream.user.UserServiceInterface"))), API, BACKEND);
        rejected(result, "thief", "Replaces the core implementation of org.fream.user.UserServiceInterface");
    }

    /**
     * Dependencies are loaded first
     */
    @Test
    void dependenciesAreLoadedFirst() {
        PluginChecks.Result result = check(
                plugin("app").dependencies(PluginDependency.required("framework", ">=1.0.0")).build(),
                plugin("addon").dependencies(PluginDependency.required("app", "")).build(),
                plugin("framework").build());
        assertEquals(Map.of(), result.problems());
        assertEquals(List.of("framework", "app", "addon"), result.order());
    }

    /**
     * Missing wrong or rejected dependencies reject transitively
     */
    @Test
    void missingWrongOrRejectedDependenciesRejectTransitively() {
        PluginChecks.Result result = check(
                plugin("needs-missing").dependencies(PluginDependency.required("nothing", "")).build(),
                PluginDescriptor.builder("old-dep", "Old", "2.0.0").requiredApi(">=0.1.0").build(),
                plugin("needs-new").dependencies(PluginDependency.required("old-dep", ">=3.0.0")).build(),
                plugin("broken").requiredApi(">=9.0.0").build(),
                plugin("on-broken").dependencies(PluginDependency.required("broken", "")).build(),
                plugin("on-on-broken").dependencies(PluginDependency.required("on-broken", "")).build());
        rejected(result, "needs-missing", "Needs plugin nothing, which is not installed");
        rejected(result, "needs-new", "Needs plugin old-dep >=3.0.0, installed is 2.0.0");
        rejected(result, "on-broken", "Needs plugin broken, which is rejected");
        rejected(result, "on-on-broken", "Needs plugin on-broken, which is rejected");
        assertEquals(List.of("old-dep"), result.order());
    }

    /**
     * Optional dependencies may be missing or rejected but come first if there
     */
    @Test
    void optionalDependenciesMayBeMissingOrRejectedButComeFirstIfThere() {
        PluginChecks.Result result = check(
                plugin("aa").dependencies(PluginDependency.optional("missing", ""), PluginDependency.optional("broken", ""),
                        PluginDependency.optional("bb", "")).build(),
                plugin("broken").requiredApi(">=9.0.0").build(),
                plugin("bb").build());
        assertFalse(result.problems().containsKey("aa"));
        assertEquals(List.of("bb", "aa"), result.order());
        PluginChecks.Result wrongVersion = check(plugin("aa").dependencies(PluginDependency.optional("bb", ">=5.0.0")).build(), plugin("bb").build());
        rejected(wrongVersion, "aa", "installed is 1.0.0");
    }

    /**
     * Cycles reject the cycle and its users but not others
     */
    @Test
    void cyclesRejectTheCycleAndItsUsersButNotOthers() {
        PluginChecks.Result result = check(
                plugin("cycle-a").dependencies(PluginDependency.required("cycle-b", "")).build(),
                plugin("cycle-b").dependencies(PluginDependency.required("cycle-c", "")).build(),
                plugin("cycle-c").dependencies(PluginDependency.required("cycle-a", "")).build(),
                plugin("user").dependencies(PluginDependency.required("cycle-a", "")).build(),
                plugin("free").build());
        rejected(result, "cycle-a", "Circular dependency between plugins: cycle-a, cycle-b, cycle-c");
        rejected(result, "cycle-c", "Circular dependency");
        rejected(result, "user", "circular dependency");
        assertEquals(List.of("free"), result.order());
    }

    /**
     * Self and double dependencies
     */
    @Test
    void selfAndDoubleDependencies() {
        rejected(check(plugin("me").dependencies(PluginDependency.required("me", "")).build()), "me", "Depends on itself");
        rejected(check(plugin("xx").dependencies(PluginDependency.required("yy", ""), PluginDependency.required("yy", "")).build(),
                plugin("yy").build()), "xx", "declared twice");
        rejected(check(plugin("xx").dependencies(new PluginDependency(null, "", false)).build()), "xx", "without plugin id");
        rejected(check(plugin("xx").dependencies(PluginDependency.required("yy", "~1")).build(), plugin("yy").build()), "xx", "Dependency yy");
    }

    /**
     * Many plugins in a chain keep the order
     */
    @Test
    void manyPluginsInAChainKeepTheOrder() {
        List<PluginDescriptor> chain = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            PluginDescriptor.Builder b = plugin("p" + i);
            if (i > 0) b.dependencies(PluginDependency.required("p" + (i - 1), ""));
            chain.add(b.build());
        }
        java.util.Collections.reverse(chain);
        PluginChecks.Result result = check(chain.toArray(PluginDescriptor[]::new));
        assertEquals(50, result.order().size());
        for (int i = 0; i < 50; i++) assertEquals("p" + i, result.order().get(i));
    }

    /**
     * Admin pages need a key a title a path inside the jar and a known right
     */
    @Test
    void adminPagesNeedAKeyATitleAPathInsideTheJarAndAKnownRight() {
        PermissionDefinition manage = new PermissionDefinition("plugin.pages.manage", "Manage", "", false);
        assertTrue(check(plugin("pages").permissions(manage).adminPages(
                AdminPage.of("requests", "Requests", "requests.html", "plugin.pages.manage").withBadge("manage/badge"),
                AdminPage.of("stats", "Stats", "stats.html", "admin.panel"),
                AdminPage.of("mine", "Mine", "mine.html", "plugin.pages.use")).build()).order().contains("pages"));

        rejected(check(plugin("bad-key").adminPages(AdminPage.of("Bad Key", "T", "a.html", "admin.panel")).build()), "bad-key", "needs a key");
        rejected(check(plugin("twice").adminPages(AdminPage.of("a", "T", "a.html", "admin.panel"),
                AdminPage.of("a", "T", "b.html", "admin.panel")).build()), "twice", "declared twice");
        rejected(check(plugin("no-title").adminPages(AdminPage.of("a", " ", "a.html", "admin.panel")).build()), "no-title", "has no title");
        rejected(check(plugin("outside").adminPages(AdminPage.of("a", "T", "../secret.html", "admin.panel")).build()), "outside", "inside the plugin jar");
        rejected(check(plugin("foreign").adminPages(AdminPage.of("a", "T", "a.html", "plugin.other.manage")).build()), "foreign", "needs a right of the plugin");
        rejected(check(plugin("undeclared").adminPages(AdminPage.of("a", "T", "a.html", "plugin.undeclared.manage")).build()), "undeclared", "needs a right of the plugin");
        rejected(check(plugin("bad-badge").adminPages(AdminPage.of("a", "T", "a.html", "admin.panel").withBadge("/api/x")).build()), "bad-badge", "Badge");
    }
}
