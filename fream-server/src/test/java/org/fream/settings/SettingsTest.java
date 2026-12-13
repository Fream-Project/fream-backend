package org.fream.settings;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.features.multiplayer.MultiplayerSettings;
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

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Settings as plugins will declare them, {@link SettingDefinition} and as the admin UI changes them
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@RecordApplicationEvents
class SettingsTest {

    @Autowired private SettingsServiceInterface settingsService;
    @Autowired private MockMvc mockMvc;
    @Autowired private ApplicationEvents events;
    @MockitoSpyBean private JwtAuthenticationFilter jwtAuthenticationFilter;

    /**
     * Setup before each test
     */
    @BeforeEach
    void authenticated() {
        // The online tracking interceptor needs a user id, the authority comes from @WithMockUser
        doReturn(UUID.randomUUID()).when(jwtAuthenticationFilter).getCurrentUserUUID(any(HttpServletRequest.class));
    }

    /**
     * Helper Method: Unique setting key
     * @return String key
     */
    private String key() {
        return "test." + UUID.randomUUID();
    }

    /**
     * New setting starts with its default
     */
    @Test
    void newSettingStartsWithItsDefault() {
        String key = key();
        settingsService.registerDefaultSetting(new SettingDefinition("Name", key, SettingCategory.GENERAL, "42"));
        Setting setting = settingsService.findByKey(key).orElseThrow();
        assertEquals("42", setting.getValue());
        assertEquals("42", setting.getDefaultValue());
        assertEquals(42, settingsService.getIntSetting(key, 0));
    }

    /**
     * Re registering updates name category default but keeps the value
     */
    @Test
    void reRegisteringUpdatesNameCategoryDefaultButKeepsTheValue() {
        String key = key();
        settingsService.registerDefaultSetting(new SettingDefinition("Old", key, SettingCategory.GENERAL, "a"));
        assertTrue(settingsService.updateSettingValue(key, "chosen by admin"));

        settingsService.registerDefaultSetting(new SettingDefinition("New", key, SettingCategory.API, "b"));

        Setting setting = settingsService.findByKey(key).orElseThrow();
        assertEquals("New", setting.getName());
        assertEquals(SettingCategory.API, setting.getCategory());
        assertEquals("b", setting.getDefaultValue());
        assertEquals("chosen by admin", setting.getValue());
    }

    /**
     * Reading falls back on missing blank or broken values
     */
    @Test
    void readingFallsBackOnMissingBlankOrBrokenValues() {
        String key = key();
        assertEquals("fb", settingsService.getSettingValueByKeyOr(key, "fb"));
        settingsService.registerDefaultSetting(new SettingDefinition("n", key, SettingCategory.GENERAL, "  "));
        assertEquals("fb", settingsService.getSettingValueByKeyOr(key, "fb"), "blank counts as unset");
        settingsService.updateSettingValue(key, "not a number");
        assertEquals(7, settingsService.getIntSetting(key, 7));
        assertFalse(settingsService.getBooleanSetting(key, true), "anything but 'true' is false");
        assertFalse(settingsService.updateSettingValue(key(), "x"), "unknown key");
    }

    /**
     * Admin sets a valid value and an event is published
     */
    @Test
    @WithMockUser(authorities = "ADMIN")
    void adminSetsAValidValueAndAnEventIsPublished() throws Exception {
        mockMvc.perform(post("/api/settings/set").param("key", MultiplayerSettings.FORCE_RELAY).param("value", "true"))
                .andExpect(status().isOk());
        assertEquals(Optional.of("true"), settingsService.findByKey(MultiplayerSettings.FORCE_RELAY).map(Setting::getValue));
        assertEquals(1, events.stream(SettingUpdatedEvent.class)
                .filter(e -> e.key().equals(MultiplayerSettings.FORCE_RELAY) && "true".equals(e.value())).count());
    }

    /**
     * Invalid value is refused and nothing changes
     */
    @Test
    @WithMockUser(authorities = "ADMIN")
    void invalidValueIsRefusedAndNothingChanges() throws Exception {
        String before = settingsService.findByKey(MultiplayerSettings.LOBBY_SUBNET).orElseThrow().getValue();
        for (String bad : new String[]{"not a subnet", "10.0.0.0/33", "10.0.0.0/8", "", "300.1.1.1/24"}) {
            mockMvc.perform(post("/api/settings/set").param("key", MultiplayerSettings.LOBBY_SUBNET).param("value", bad))
                    .andExpect(status().isBadRequest());
        }
        assertEquals(before, settingsService.findByKey(MultiplayerSettings.LOBBY_SUBNET).orElseThrow().getValue());
        assertEquals(0, events.stream(SettingUpdatedEvent.class).count());
    }

    /**
     * Unknown key is 404
     */
    @Test
    @WithMockUser(authorities = "ADMIN")
    void unknownKeyIs404() throws Exception {
        mockMvc.perform(post("/api/settings/set").param("key", key()).param("value", "x"))
                .andExpect(status().isNotFound());
    }

    /**
     * Normal users cannot change settings
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void normalUsersCannotChangeSettings() throws Exception {
        mockMvc.perform(post("/api/settings/set").param("key", MultiplayerSettings.FORCE_RELAY).param("value", "true"))
                .andExpect(status().isForbidden());
    }
}
