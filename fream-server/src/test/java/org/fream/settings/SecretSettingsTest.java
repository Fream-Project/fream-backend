package org.fream.settings;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.plugins.secret_probe.SecretProbe;
import org.fream.user.sso.SsoProviderService;
import org.fream.user.sso.dto.SsoProviderForm;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Secret settings: never sent by the API, readable only by the core and their own plugin
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@RecordApplicationEvents
class SecretSettingsTest {

    @Autowired private SettingsServiceInterface settings;
    @Autowired private MockMvc mockMvc;
    @Autowired private ApplicationEvents events;
    @Autowired private SsoProviderService ssoProviders;
    @MockitoSpyBean private JwtAuthenticationFilter jwtAuthenticationFilter;

    String core;
    String own;
    String other;

    /**
     * Setup before each test
     */
    @BeforeEach
    void setUp() {
        doReturn(UUID.randomUUID()).when(jwtAuthenticationFilter).getCurrentUserUUID(any(HttpServletRequest.class));
        String id = UUID.randomUUID().toString().substring(0, 8);
        core = "test_secret_" + id;
        own = "plugin.secret-probe.token_" + id;
        other = "plugin.another.token_" + id;
        settings.registerDefaultSetting(SettingDefinition.secret("Core secret", core, SettingCategory.API, "core-value"));
        settings.registerDefaultSetting(SettingDefinition.secret("Own secret", own, SettingCategory.PLUGINS, "own-value"));
        settings.registerDefaultSetting(SettingDefinition.secret("Other secret", other, SettingCategory.PLUGINS, "other-value"));
    }

    /**
     * The core and the own plugin read the value others do not
     */
    @Test
    void theCoreAndTheOwnPluginReadTheValueOthersDoNot() {
        assertEquals("core-value", settings.getSettingValueByKeyOr(core, "fallback"));
        assertEquals("own-value", SecretProbe.read(settings, own));
        assertEquals("fallback", SecretProbe.read(settings, core));
        assertEquals("fallback", SecretProbe.read(settings, other));

        Setting listed = SecretProbe.all(settings).stream().filter(s -> s.getKey().equals(core)).findFirst().orElseThrow();
        assertNull(listed.getValue());
        assertNull(listed.getDefaultValue());
        assertTrue(listed.isSecret());
        assertEquals("own-value", SecretProbe.all(settings).stream().filter(s -> s.getKey().equals(own)).findFirst()
                .orElseThrow().getValue());
    }

    /**
     * An existing setting becomes secret
     */
    @Test
    void anExistingSettingBecomesSecret() {
        String key = "test_later_" + UUID.randomUUID();
        settings.registerDefaultSetting(new SettingDefinition("Token", key, SettingCategory.API, "x"));
        assertEquals("x", SecretProbe.read(settings, key));
        settings.registerDefaultSetting(SettingDefinition.secret("Token", key, SettingCategory.API, "x"));
        assertEquals("fallback", SecretProbe.read(settings, key));
    }

    /**
     * The API sends only whether a secret is set
     */
    @Test
    @WithMockUser(authorities = "ADMIN")
    void theApiSendsOnlyWhetherASecretIsSet() throws Exception {
        String body = mockMvc.perform(get("/api/settings/get")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertFalse(body.contains("core-value"), "no value");
        assertTrue(body.contains("\"key\":\"" + core + "\""));

        mockMvc.perform(post("/api/settings/set").param("key", core).param("value", "new-value").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(core + " has been set"));
        assertEquals("new-value", settings.getSettingValueByKeyOr(core, ""));
        SettingUpdatedEvent event = events.stream(SettingUpdatedEvent.class).filter(e -> e.key().equals(core))
                .findFirst().orElseThrow();
        assertNull(event.value(), "listeners do not get the value");

        mockMvc.perform(post("/api/settings/set").param("key", core).param("value", "").with(csrf()))
                .andExpect(status().isOk());
        String after = mockMvc.perform(get("/api/settings/get")).andReturn().getResponse().getContentAsString();
        assertTrue(after.contains("\"key\":\"" + core + "\",\"value\":\"\",\"defaultValue\":\"\",\"secret\":true,\"isSet\":false"), after);
    }

    /**
     * SSO providers come without their secret
     */
    @Test
    @WithMockUser(authorities = "ADMIN")
    void ssoProvidersComeWithoutTheirSecret() throws Exception {
        ssoProviders.createProvider(new SsoProviderForm("Test SSO", false, "https://sso.example", "fream", "very-secret",
                true, true, false, java.util.List.of(), null, null, false, false, true, false, false, null, null));
        String body = mockMvc.perform(get("/api/sso/providers")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertFalse(body.contains("very-secret"), body);
        assertTrue(body.contains("\"clientSecretSet\":true"), body);
    }
}
