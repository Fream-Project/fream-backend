package org.fream.plugin;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.features.ytdownloader.YouTubeDownloadServiceInterface;
import org.fream.plugins.PluginCalls;
import org.fream.settings.Setting;
import org.fream.settings.SettingCategory;
import org.fream.settings.SettingsServiceInterface;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * The plugin registry with real, test plugins in the Spring context: valid ones, dependencies, and plugins that
 * break the rules on purpose, see package org.fream.plugins in the tests
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "plugin-test"})
class PluginRegistryTest {

    @Autowired private PluginRegistry registry;
    @Autowired private SettingsServiceInterface settingsService;
    @Autowired private MockMvc mockMvc;
    @Autowired private YouTubeDownloadServiceInterface youTube;
    @MockitoSpyBean private JwtAuthenticationFilter jwtAuthenticationFilter;

    /**
     * Setup before each test
     */
    @BeforeEach
    void authenticated() {
        doReturn(UUID.randomUUID()).when(jwtAuthenticationFilter).getCurrentUserUUID(any(HttpServletRequest.class));
    }

    /**
     * Cleanup after each test
     */
    @AfterEach
    void allSwitchedOnAgain() {
        for (PluginInfo info : registry.findAll()) {
            if (info.state() != PluginState.REJECTED && !info.id().equals("explodes")) {
                registry.setEnabled(info.id(), true);
            }
        }
    }

    /**
     * Helper Method: State of every plugin
     * @return Map plugin id to state
     */
    private Map<String, PluginState> states() {
        return registry.findAll().stream().collect(Collectors.toMap(PluginInfo::id, PluginInfo::state));
    }

    /**
     * Helper Method: Problems of a plugin
     * @param id: String plugin id
     * @return List of problems
     */
    private List<String> problems(String id) {
        return registry.find(id).orElseThrow().problems();
    }

    /**
     * States after start
     */
    @Test
    void statesAfterStart() {
        Map<String, PluginState> states = states();
        assertEquals(PluginState.ENABLED, states.get("demo"));
        assertEquals(PluginState.ENABLED, states.get("demo-addon"));
        assertEquals(PluginState.ENABLED, states.get("optional-user"));
        assertEquals(PluginState.REJECTED, states.get("too-new"));
        assertEquals(PluginState.REJECTED, states.get("bad-endpoint"));
        assertEquals(PluginState.REJECTED, states.get("cycle-a"));
        assertEquals(PluginState.REJECTED, states.get("cycle-b"));
        assertEquals(PluginState.REJECTED, states.get("twin"));
        assertEquals(PluginState.REJECTED, states.get("thief"));
        assertEquals(PluginState.REJECTED, states.get("elsewhere"));
        assertEquals(PluginState.DISABLED, states.get("explodes"));
        assertEquals(PluginState.WAITING_FOR_DEPENDENCY, states.get("needs-explodes"));
    }

    /**
     * Reasons are readable
     */
    @Test
    void reasonsAreReadable() {
        assertTrue(problems("too-new").getFirst().contains("Needs plugin API >=99.0.0"), problems("too-new").toString());
        assertTrue(problems("bad-endpoint").stream().anyMatch(p -> p.contains("/api/user/plugin-hijack is outside")));
        assertTrue(problems("thief").stream().anyMatch(p -> p.contains("YouTubeDownloadServiceInterface")));
        assertTrue(problems("twin").getFirst().contains("used by 2 plugins"));
        assertTrue(problems("elsewhere").getFirst().contains("must be in the package org.fream.plugins.elsewhere"));
        assertTrue(problems("explodes").getFirst().contains("Start failed") && problems("explodes").getFirst().contains("boom"));
        assertTrue(problems("needs-explodes").getFirst().contains("explodes"));
        assertTrue(problems("demo").isEmpty());
    }

    /**
     * Dependencies start first
     */
    @Test
    void dependenciesStartFirst() {
        List<String> calls = PluginCalls.all();
        assertTrue(calls.indexOf("demo:enable") >= 0);
        assertTrue(calls.indexOf("demo:enable") < calls.indexOf("demo-addon:enable"), calls.toString());
        assertTrue(calls.indexOf("demo:enable") < calls.indexOf("optional-user:enable"), calls.toString());
        assertFalse(calls.contains("too-new:enable"), "rejected plugins never start");
        assertFalse(calls.contains("needs-explodes:enable"));
    }

    /**
     * Endpoint works while enabled and closes when switched off
     */
    @Test
    @WithMockUser(authorities = {"plugin.demo.use", "plugin.demo-addon.use"})
    void endpointWorksWhileEnabledAndClosesWhenSwitchedOff() throws Exception {
        mockMvc.perform(get("/api/plugins/demo/hello")).andExpect(status().isOk()).andExpect(content().string("hello from demo"));
        mockMvc.perform(get("/api/plugins/demo-addon/ping")).andExpect(status().isOk());

        PluginCalls.clear();
        registry.setEnabled("demo", false);
        assertEquals(PluginState.DISABLED, states().get("demo"));
        assertEquals(PluginState.WAITING_FOR_DEPENDENCY, states().get("demo-addon"), "needs demo");
        assertEquals(PluginState.ENABLED, states().get("optional-user"), "demo is only optional for it");
        assertEquals(List.of("demo-addon:disable", "demo:disable"), PluginCalls.all(), "users stop first");
        assertEquals("false", settingsService.findByKey("plugin.demo.enabled").orElseThrow().getValue());

        mockMvc.perform(get("/api/plugins/demo/hello")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("PLUGIN_NOT_AVAILABLE"))
                .andExpect(jsonPath("$.state").value("DISABLED"));
        mockMvc.perform(get("/api/plugins/demo-addon/ping")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.state").value("WAITING_FOR_DEPENDENCY"));

        PluginCalls.clear();
        registry.setEnabled("demo", true);
        assertEquals(PluginState.ENABLED, states().get("demo-addon"), "runs again with demo");
        assertEquals(List.of("demo:enable", "demo-addon:enable"), PluginCalls.all());
        mockMvc.perform(get("/api/plugins/demo-addon/ping")).andExpect(status().isOk());
    }

    /**
     * An addon switched off stays off when its dependency comes back
     */
    @Test
    void anAddonSwitchedOffStaysOffWhenItsDependencyComesBack() {
        registry.setEnabled("demo-addon", false);
        registry.setEnabled("demo", false);
        registry.setEnabled("demo", true);
        assertEquals(PluginState.DISABLED, states().get("demo-addon"));
    }

    /**
     * The shutdown stops every running plugin users first and keeps the switches
     */
    @Test
    void theShutdownStopsEveryRunningPluginUsersFirstAndKeepsTheSwitches() {
        PluginCalls.clear();
        registry.stopAll();
        List<String> calls = PluginCalls.all();
        assertTrue(calls.contains("demo:disable"), calls.toString());
        assertTrue(calls.indexOf("demo-addon:disable") < calls.indexOf("demo:disable"), calls.toString());
        assertFalse(calls.contains("too-new:disable"), "never started, never stopped");
        assertEquals(PluginState.DISABLED, states().get("demo"));
        assertTrue(settingsService.getBooleanSetting(PluginRegistry.enabledSettingKey("demo"), false), "still switched on for the next start");
    }

    /**
     * Switching twice is harmless
     */
    @Test
    void switchingTwiceIsHarmless() {
        PluginCalls.clear();
        registry.setEnabled("demo", true);
        assertEquals(List.of(), PluginCalls.all(), "already running: no second onEnable");
        registry.setEnabled("demo", false);
        registry.setEnabled("demo", false);
        assertEquals(1, PluginCalls.all().stream().filter("demo:disable"::equals).count());
    }

    /**
     * Rejected or unknown plugins cannot be switched on
     */
    @Test
    void rejectedOrUnknownPluginsCannotBeSwitchedOn() {
        assertThrows(IllegalStateException.class, () -> registry.setEnabled("too-new", true));
        assertThrows(IllegalArgumentException.class, () -> registry.setEnabled("nope", true));
        // Switching a rejected plugin off is allowed, the admin's choice is kept for when it is fixed
        assertEquals(PluginState.REJECTED, registry.setEnabled("too-new", false).state());
        registry.setEnabled("too-new", false);
        settingsService.updateSettingValue("plugin.too-new.enabled", "true");
    }

    /**
     * Endpoints of rejected plugins stay closed also outside their path
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void endpointsOfRejectedPluginsStayClosedAlsoOutsideTheirPath() throws Exception {
        mockMvc.perform(get("/api/user/plugin-hijack")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.state").value("REJECTED"));
        mockMvc.perform(get("/api/plugins/too-new/x")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/plugins/does-not-exist/x")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.state").value("UNKNOWN"));
        mockMvc.perform(get("/api/plugins/../user/x")).andExpect(status().is4xxClientError());
    }

    /**
     * The rejected thief is still in the context but known as rejected
     */
    @Test
    void theRejectedThiefIsStillInTheContextButKnownAsRejected() {
        // registry cannot unload beans, the launcher does that, the check finds it
        assertTrue(youTube.getClass().getName().contains("plugins.thief"));
        assertEquals(PluginState.REJECTED, states().get("thief"));
    }

    /**
     * Users see only running plugins with their client info
     */
    @Test
    @WithMockUser(authorities = {"plugin.demo.use", "plugin.too-new.use", "plugin.explodes.use"})
    void usersSeeOnlyRunningPluginsWithTheirClientInfo() throws Exception {
        mockMvc.perform(get("/api/plugins")).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == 'demo')].client.level").value("sandbox"))
                .andExpect(jsonPath("$[?(@.id == 'demo')].client.pages.page").value("page.html"))
                .andExpect(jsonPath("$[?(@.id == 'demo')].client.network[0]").value("https://api.example.org"))
                .andExpect(jsonPath("$[?(@.id == 'demo')].client.zip").value("/api/plugins/demo/client.zip"))
                .andExpect(jsonPath("$[?(@.id == 'demo')].versionKey").value("v1.2.0"))
                .andExpect(jsonPath("$[?(@.id == 'demo')].version").value("1.2.0"))
                .andExpect(jsonPath("$[?(@.id == 'too-new')]").isEmpty())
                .andExpect(jsonPath("$[?(@.id == 'explodes')]").isEmpty());
    }

    /**
     * Plugins the user may not use are not listed
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void pluginsTheUserMayNotUseAreNotListed() throws Exception {
        mockMvc.perform(get("/api/plugins")).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == 'demo')]").isEmpty());
    }

    /**
     * Normal users cannot use the admin endpoints
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void normalUsersCannotUseTheAdminEndpoints() throws Exception {
        mockMvc.perform(get("/api/admin/plugins")).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/plugins/demo/enabled").param("value", "false")).andExpect(status().isForbidden());
        assertEquals(PluginState.ENABLED, states().get("demo"));
    }

    /**
     * Admin list and switch
     */
    @Test
    @WithMockUser(authorities = "ADMIN")
    void adminListAndSwitch() throws Exception {
        mockMvc.perform(get("/api/admin/plugins")).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == 'too-new')].state").value("REJECTED"))
                .andExpect(jsonPath("$[?(@.id == 'demo')].permissions[0].key").value("plugin.demo.edit"))
                .andExpect(jsonPath("$[?(@.id == 'demo')].hasConfigPage").value(true))
                .andExpect(jsonPath("$[?(@.id == 'demo-addon')].dependencies[0].pluginId").value("demo"));
        mockMvc.perform(post("/api/admin/plugins/demo/enabled").param("value", "false")).andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("DISABLED"));
        mockMvc.perform(post("/api/admin/plugins/too-new/enabled").param("value", "true")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("PLUGIN_REJECTED"));
        mockMvc.perform(post("/api/admin/plugins/nope/enabled").param("value", "true")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/admin/plugins/demo/enabled").param("value", "maybe")).andExpect(status().isBadRequest());
    }

    /**
     * Every plugin has a switch in the plugins category
     */
    @Test
    void everyPluginHasASwitchInThePluginsCategory() {
        Setting setting = settingsService.findByKey("plugin.demo.enabled").orElseThrow();
        assertEquals(SettingCategory.PLUGINS, setting.getCategory());
        assertTrue(settingsService.findByKey("plugin.too-new.enabled").isPresent(), "also for rejected plugins");
        assertTrue(settingsService.findByKey("plugin.twin.enabled").isPresent(), "once for a duplicate id");
    }

    /**
     * Plugin endpoints need the use right of the plugin
     */
    @Test
    @WithMockUser(authorities = {"chat.use"})
    void pluginEndpointsNeedTheUseRightOfThePlugin() throws Exception {
        mockMvc.perform(get("/api/plugins/demo/hello")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("PERMISSION_DENIED"))
                .andExpect(jsonPath("$.permission").value("plugin.demo.use"));
    }

    /**
     * Plugin endpoints without login are 401
     */
    @Test
    void pluginEndpointsWithoutLoginAre401() throws Exception {
        mockMvc.perform(get("/api/plugins/demo/hello")).andExpect(status().isUnauthorized());
    }

    /**
     * Plugin limits are known to the server
     */
    @Test
    void pluginLimitsAreKnownToTheServer() {
        assertTrue(registry.allLimits().stream().anyMatch(l -> l.key().equals("plugin.demo.max_notes") && l.defaultValue() == 3));
    }

    /**
     * Permissions of running and switched off plugins but not rejected ones
     */
    @Test
    void permissionsOfRunningAndSwitchedOffPluginsButNotRejectedOnes() {
        List<String> keys = registry.allPermissions().stream().map(PermissionDefinition::key).toList();
        assertTrue(keys.contains("plugin.demo.use"));
        assertTrue(keys.contains("plugin.demo.edit"));
        assertTrue(keys.contains("plugin.explodes.use"));
        assertFalse(keys.contains("plugin.too-new.use"));
        assertEquals(keys.size(), keys.stream().distinct().count(), "no duplicates");
    }

    /**
     * Info names the plugin API version
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void infoNamesThePluginApiVersion() throws Exception {
        mockMvc.perform(get("/api/info")).andExpect(jsonPath("$.pluginApiVersion").value(PluginApi.VERSION));
    }

    /**
     * A failed start is retried only when the admin switches the plugin on again
     */
    @Test
    void aFailedStartIsRetriedOnlyWhenTheAdminSwitchesThePluginOnAgain() {
        PluginCalls.clear();
        registry.setEnabled("demo", false);
        registry.setEnabled("demo", true);
        assertFalse(PluginCalls.all().stream().anyMatch(c -> c.startsWith("needs-explodes")),
                "nothing that needs the failed plugin is started: " + PluginCalls.all());
        assertEquals(PluginState.DISABLED, states().get("explodes"));

        // retry: fails again
        registry.setEnabled("explodes", true);
        assertEquals(PluginState.DISABLED, states().get("explodes"));
        assertTrue(problems("explodes").getFirst().contains("switch it on again to retry"));
        assertEquals(PluginState.WAITING_FOR_DEPENDENCY, states().get("needs-explodes"));
    }

    @Autowired private org.fream.events.FreamEvents events;

    /**
     * Events reach only running plugins
     */
    @Test
    void eventsReachOnlyRunningPlugins() throws Exception {
        UUID first = UUID.randomUUID();
        events.publish(new org.fream.events.CoreEvents.UserOnline(first));
        assertTrue(waitFor("demo:online:" + first), "delivered while demo runs: " + PluginCalls.all());

        registry.setEnabled("demo", false);
        UUID second = UUID.randomUUID();
        events.publish(new org.fream.events.CoreEvents.UserOnline(second));
        assertFalse(waitFor("demo:online:" + second), "not delivered while demo is off");
    }

    /**
     * Helper Method: Waits up to a few seconds for a recorded call
     * @param call: String call text
     * @return boolean true if recorded
     */
    private static boolean waitFor(String call) throws InterruptedException {
        for (int i = 0; i < 20; i++) {
            if (PluginCalls.all().contains(call)) return true;
            Thread.sleep(50);
        }
        return false;
    }
}
