package org.fream.social.tracker;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.features.savegamesynchro.CreateSaveGameDto;
import org.fream.features.savegamesynchro.SaveGameRepository;
import org.fream.features.savegamesynchro.SaveGameServiceInternal;
import org.fream.features.savegamesynchro.SaveSlot;
import org.fream.features.savegamesynchro.entry.SaveBinding;
import org.fream.features.savegamesynchro.entry.SaveEntryKind;
import org.fream.mediamanagement.MediaEntity;
import org.fream.mediamanagement.MediaService;
import org.fream.social.tracker.device.UserDevice;
import org.fream.social.tracker.device.UserDeviceRepository;
import org.fream.social.tracker.device.UserDeviceService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Stored devices: kept beyond the presence, heartbeat, renamed by the client, removed with or without their
 * per-device save archives
 * No test transaction, devices are stored in their own transaction like in the server, the test cleans up
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserDeviceTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserDeviceService userDeviceService;

    @Autowired
    private SaveGameServiceInternal saveGameService;

    @Autowired
    private UserDeviceRepository userDeviceRepository;

    @Autowired
    private SaveGameRepository saveGameRepository;

    @MockitoBean
    private MediaService mediaService;

    private final java.util.List<UUID> users = new java.util.ArrayList<>();

    /**
     * Cleanup after each test
     */
    @AfterEach
    void cleanUp() {
        for (UUID u : users) {
            userDeviceRepository.deleteAll(userDeviceRepository.findAllByUserUUID(u));
            saveGameRepository.deleteAll(saveGameRepository.findAllByUserUUID(u));
        }
    }

    @MockitoSpyBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    private UUID user;

    /**
     * Setup before each test
     */
    @BeforeEach
    void setUp() throws Exception {
        user = UUID.randomUUID();
        users.add(user);
        doReturn(user).when(jwtAuthenticationFilter).getCurrentUserUUID(any(HttpServletRequest.class));
        MediaEntity media = mock(MediaEntity.class);
        when(media.getId()).thenAnswer(inv -> UUID.randomUUID());
        when(mediaService.uploadMedia(any(), any(), any())).thenReturn(media);
    }

    /**
     * Helper Method: Heartbeat of the test user from a device
     * @param deviceId: String device
     * @param name: String device name
     * @return String answer body
     */
    private String heartbeat(String deviceId, String name) {
        return "{\"deviceId\":\"" + deviceId + "\",\"deviceName\":\"" + name + "\",\"platform\":\"linux\","
                + "\"screenWidth\":1280,\"screenHeight\":800,\"installedGameIds\":[],\"activeDownloads\":{},"
                + "\"remotePlayActive\":false}";
    }

    /**
     * Record seen creates renames and throttles
     */
    @Test
    void recordSeenCreatesRenamesAndThrottles() {
        UserDevice created = userDeviceService.recordSeen(user, " deck ", " Handheld ").orElseThrow();
        assertEquals("deck", created.getDeviceId());
        assertEquals("Handheld", created.getName());
        LocalDateTime firstSeen = created.getLastSeen();

        // A blank name keeps the stored one, a quick second heartbeat does not touch "last seen".
        UserDevice again = userDeviceService.recordSeen(user, "deck", " ").orElseThrow();
        assertEquals("Handheld", again.getName());
        assertEquals(firstSeen, again.getLastSeen());

        assertEquals("Deck", userDeviceService.recordSeen(user, "deck", "Deck").orElseThrow().getName());
        assertEquals(1, userDeviceService.findAll(user).size());

        // Unnamed device, blank ID
        assertEquals(UserDeviceService.UNNAMED, userDeviceService.recordSeen(user, "pc", null).orElseThrow().getName());
        assertTrue(userDeviceService.recordSeen(user, " ", "x").isEmpty());
        // The same machine under another user is its own row
        UUID other = UUID.randomUUID();
        users.add(other);
        userDeviceService.recordSeen(other, "deck", "Other's Deck");
        assertEquals("Deck", userDeviceService.nameOf(user, "deck").orElseThrow());
        assertEquals("Other's Deck", userDeviceService.nameOf(other, "deck").orElseThrow());
    }

    /**
     * Heartbeat stores the device
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void heartbeatStoresTheDevice() throws Exception {
        mockMvc.perform(post("/api/devices/heartbeat").contentType(MediaType.APPLICATION_JSON)
                        .content(heartbeat("deck", "Handheld")).with(csrf()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/devices/known"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].deviceId").value("deck"))
                .andExpect(jsonPath("$[0].name").value("Handheld"))
                .andExpect(jsonPath("$[0].online").value(true));
    }

    /**
     * Helper Method: Stores a per device save archive
     * @param deviceId: String device
     */
    private void perDeviceArchive(String deviceId) throws Exception {
        saveGameService.createSaveGame(user, new CreateSaveGameDto(SaveBinding.GLOBAL, null, "emulator", "config", true,
                SaveEntryKind.FILE, "x", "MD5", deviceId, null,
                new MockMultipartFile("file", "a.zip", "application/zip", new byte[]{1})));
    }

    /**
     * Delete device keeps or deletes its archives
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void deleteDeviceKeepsOrDeletesItsArchives() throws Exception {
        userDeviceService.recordSeen(user, "deck", "Deck");
        userDeviceService.recordSeen(user, "pc", "PC");
        perDeviceArchive("deck");
        perDeviceArchive("pc");
        SaveSlot deckSlot = new SaveSlot(SaveBinding.GLOBAL, null, "emulator", "config", "deck");

        mockMvc.perform(delete("/api/devices/known/deck").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedSaves").value(0));
        assertFalse(userDeviceService.find(user, "deck").isPresent());
        assertEquals(1, saveGameService.findSlot(user, deckSlot).size());

        userDeviceService.recordSeen(user, "deck", "Deck");
        mockMvc.perform(delete("/api/devices/known/deck").param("deleteSaves", "true").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedSaves").value(1));
        assertTrue(saveGameService.findSlot(user, deckSlot).isEmpty());
        assertEquals(1, saveGameService.findSlot(user, new SaveSlot(SaveBinding.GLOBAL, null, "emulator", "config", "pc")).size());

        mockMvc.perform(delete("/api/devices/known/nope").with(csrf())).andExpect(status().isNotFound());
    }
}
