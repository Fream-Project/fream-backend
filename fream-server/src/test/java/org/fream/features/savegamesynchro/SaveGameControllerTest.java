package org.fream.features.savegamesynchro;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.mediamanagement.MediaCategory;
import org.fream.mediamanagement.MediaEntity;
import org.fream.mediamanagement.MediaService;
import org.fream.settings.SettingsService;
import org.fream.social.tracker.device.UserDeviceService;
import org.fream.user.OwningGame;
import org.fream.user.OwningGameEntity;
import org.fream.user.OwningGameService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Cloud save archives: identity, slot, versions, kinds, restore, retention, ownership, the media storage is a
 * mock that keeps the uploaded bytes in files of a temp folder
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class SaveGameControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private OwningGameService owningGameService;

    @Autowired
    private SettingsService settingsService;

    @Autowired
    private org.fream.user.UserRepository users;

    @Autowired
    private org.fream.permission.PermissionService permissions;

    @Autowired
    private UserDeviceService userDeviceService;

    @MockitoBean
    private MediaService mediaService;

    @MockitoSpyBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @TempDir
    Path storage;

    private UUID user;
    private UUID game;
    private final Map<UUID, MediaEntity> media = new HashMap<>();

    /**
     * Setup before each test
     */
    @BeforeEach
    void setUp() throws Exception {
        user = UUID.randomUUID();
        actAs(user);
        game = ownGame(user);

        when(mediaService.uploadMedia(any(), eq(MediaCategory.SAVE_GAME), any())).thenAnswer(inv -> {
            org.fream.mediamanagement.FileUpload file = inv.getArgument(0);
            try (java.io.InputStream in = file.openStream()) {
                return store(in.readAllBytes());
            }
        });
        when(mediaService.saveFromFile(any(File.class), eq(MediaCategory.SAVE_GAME), any())).thenAnswer(inv ->
                store(Files.readAllBytes(((File) inv.getArgument(0)).toPath())));
        when(mediaService.findById(any())).thenAnswer(inv -> Optional.ofNullable(media.get((UUID) inv.getArgument(0))));
        when(mediaService.getPhysicalPath(any())).thenAnswer(inv ->
                storage.resolve(((MediaEntity) inv.getArgument(0)).getId().toString()));
    }

    /**
     * Helper Method: Stores bytes as save archive media
     * @param bytes: byte[] content
     * @return MediaEntity stored
     */
    private MediaEntity store(byte[] bytes) throws Exception {
        UUID id = UUID.randomUUID();
        Files.write(storage.resolve(id.toString()), bytes);
        MediaEntity entity = mock(MediaEntity.class);
        when(entity.getId()).thenReturn(id);
        media.put(id, entity);
        return entity;
    }

    /**
     * Helper Method: Logs the user into the security context
     * @param userId: UUID user
     */
    private void actAs(UUID userId) {
        doReturn(userId).when(jwtAuthenticationFilter).getCurrentUserUUID(any(HttpServletRequest.class));
    }

    /**
     * Helper Method: Game owned by the user
     * @param userId: UUID owner
     * @return UUID owning game id
     */
    private UUID ownGame(UUID userId) {
        OwningGame owning = new OwningGameEntity();
        owning.setUserUUID(userId);
        owning.setGameUUID(UUID.randomUUID());
        owningGameService.save(owning);
        return owning.getId();
    }

    /**
     * Helper Method: Upload request of a save archive
     * @param binding: String device or shared
     * @param owningGame: UUID owning game
     * @param shareKey: String key of shared archives
     * @param entry: String save entry name
     * @param perDevice: boolean per device archive
     * @param kind: String folder or file
     * @param checksum: String checksum of the content
     * @param device: String device id
     * @param content: String archive content
     * @return MockMultipartHttpServletRequestBuilder request
     */
    private MockMultipartHttpServletRequestBuilder upload(String binding, UUID owningGame, String shareKey,
                                                          String entry, boolean perDevice, String kind,
                                                          String checksum, String device, String content) {
        MockMultipartHttpServletRequestBuilder request = multipart("/api/user/save-game/create");
        request.file(new MockMultipartFile("file", "save.zip", "application/zip", content.getBytes()));
        request.param("binding", binding).param("entryName", entry).param("perDevice", String.valueOf(perDevice))
                .param("kind", kind).param("checksum", checksum).param("checksumType", "MD5")
                .param("deviceId", device).param("deviceName", "Device " + device);
        if (owningGame != null) {
            request.param("owningGameUUID", owningGame.toString());
        }
        if (shareKey != null) {
            request.param("shareKey", shareKey);
        }
        request.with(csrf());
        return request;
    }

    /**
     * Helper Method: Archives of an owning game
     * @param owningGame: UUID owning game
     * @return JsonNode list
     */
    private JsonNode list(UUID owningGame) throws Exception {
        String body = mockMvc.perform(get("/api/user/save-games")
                        .param("owningGameUUID", owningGame != null ? owningGame.toString() : ""))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    /**
     * Upload list and download
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void uploadListAndDownload() throws Exception {
        mockMvc.perform(upload("GAME", game, null, "saves", false, "DIRECTORY", "aaa", "pc", "zip-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.binding").value("GAME"))
                .andExpect(jsonPath("$.entryName").value("saves"))
                .andExpect(jsonPath("$.kind").value("DIRECTORY"))
                .andExpect(jsonPath("$.deviceId").value("pc"))
                .andExpect(jsonPath("$.deviceName").value("Device pc"))
                .andExpect(jsonPath("$.slotDeviceId").doesNotExist());

        JsonNode versions = list(game);
        assertEquals(1, versions.size());
        String id = versions.get(0).get("saveGameUUID").asString();

        mockMvc.perform(get("/api/user/save-game/" + id))
                .andExpect(status().isOk())
                .andExpect(content().bytes("zip-1".getBytes()));
        // The device was stored by the upload
        assertEquals("Device pc", userDeviceService.nameOf(user, "pc").orElseThrow());
    }

    /**
     * Download of a vanished archive is 404 not a server error
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void downloadOfAVanishedArchiveIs404NotAServerError() throws Exception {
        mockMvc.perform(upload("GAME", game, null, "saves", false, "DIRECTORY", "aaa", "pc", "zip-1")).andExpect(status().isOk());
        String id = list(game).get(0).get("saveGameUUID").asString();

        // File deleted on the server's disk, cleanup by hand, broken disk
        try (java.util.stream.Stream<java.nio.file.Path> files = Files.list(storage)) {
            for (java.nio.file.Path file : files.toList()) {
                Files.delete(file);
            }
        }
        mockMvc.perform(get("/api/user/save-game/" + id)).andExpect(status().isNotFound());

        // Media entry gone
        media.clear();
        mockMvc.perform(get("/api/user/save-game/" + id)).andExpect(status().isNotFound());
    }

    /**
     * Slots are separate
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void slotsAreSeparate() throws Exception {
        mockMvc.perform(upload("GAME", game, null, "saves", false, "DIRECTORY", "g", "pc", "a")).andExpect(status().isOk());
        mockMvc.perform(upload("GROUP", game, "emulator", "saves", false, "DIRECTORY", "r", "pc", "b")).andExpect(status().isOk());
        mockMvc.perform(upload("GROUP", game, "emulator2", "saves", false, "DIRECTORY", "e", "pc", "c")).andExpect(status().isOk());
        mockMvc.perform(upload("GLOBAL", null, "emulator", "config", true, "FILE", "c1", "pc", "d")).andExpect(status().isOk());
        mockMvc.perform(upload("GLOBAL", null, "emulator", "config", true, "FILE", "c2", "deck", "e")).andExpect(status().isOk());

        JsonNode versions = list(game);
        assertEquals(5, versions.size());
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (JsonNode v : versions) {
            keys.add(v.get("binding").asString() + "/" + v.get("shareKey").asString("") + "/" + v.get("entryName").asString()
                    + "/" + v.get("slotDeviceId").asString(""));
        }
        assertEquals(java.util.Set.of("GAME//saves/", "GROUP/emulator/saves/", "GROUP/emulator2/saves/",
                "GLOBAL/emulator/config/pc", "GLOBAL/emulator/config/deck"), keys);

        // Another game of the user sees its own archives and the GLOBAL ones, not those of the first game
        UUID otherGame = ownGame(user);
        JsonNode other = list(otherGame);
        assertEquals(2, other.size());
        for (JsonNode v : other) {
            assertEquals("GLOBAL", v.get("binding").asString());
        }
    }

    /**
     * Invalid slots are refused
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void invalidSlotsAreRefused() throws Exception {
        mockMvc.perform(upload("GAME", game, "key", "saves", false, "DIRECTORY", "x", "pc", "a")).andExpect(status().isBadRequest());
        mockMvc.perform(upload("GROUP", game, null, "saves", false, "DIRECTORY", "x", "pc", "a")).andExpect(status().isBadRequest());
        mockMvc.perform(upload("GLOBAL", null, null, "config", false, "FILE", "x", "pc", "a")).andExpect(status().isBadRequest());
        mockMvc.perform(upload("GAME", game, null, "Bad Name", false, "DIRECTORY", "x", "pc", "a")).andExpect(status().isBadRequest());
        mockMvc.perform(upload("GAME", game, null, "saves", false, "DIRECTORY", "x", " ", "a")).andExpect(status().isBadRequest());
        // GLOBAL ignores a game sent along: it belongs to no game
        mockMvc.perform(upload("GLOBAL", game, "ryu", "config", false, "FILE", "x", "pc", "a"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.owningGameUUID").doesNotExist());
    }

    /**
     * Kind must stay the same
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void kindMustStayTheSame() throws Exception {
        mockMvc.perform(upload("GLOBAL", null, "emulator", "config", false, "FILE", "x", "pc", "a")).andExpect(status().isOk());
        mockMvc.perform(upload("GLOBAL", null, "emulator", "config", false, "DIRECTORY", "y", "pc", "b"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("KIND_MISMATCH"));
    }

    /**
     * Foreign games and versions are hidden
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void foreignGamesAndVersionsAreHidden() throws Exception {
        mockMvc.perform(upload("GAME", game, null, "saves", false, "DIRECTORY", "x", "pc", "mine")).andExpect(status().isOk());
        String id = list(game).get(0).get("saveGameUUID").asString();

        UUID stranger = UUID.randomUUID();
        actAs(stranger);
        mockMvc.perform(upload("GAME", game, null, "saves", false, "DIRECTORY", "x", "pc", "theirs")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/user/save-games").param("owningGameUUID", game.toString())).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/user/save-game/" + id)).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/user/save-game/" + id + "/restore").with(csrf())).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/user/save-game/delete").param("saveGameUUID", id).with(csrf())).andExpect(status().isForbidden());
        assertEquals(0, list(null).size());
    }

    /**
     * Restore makes a version the newest
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void restoreMakesAVersionTheNewest() throws Exception {
        mockMvc.perform(upload("GAME", game, null, "saves", false, "DIRECTORY", "old", "pc", "old-zip")).andExpect(status().isOk());
        Thread.sleep(5);
        mockMvc.perform(upload("GAME", game, null, "saves", false, "DIRECTORY", "new", "deck", "new-zip")).andExpect(status().isOk());
        JsonNode versions = list(game);
        assertEquals("new", versions.get(0).get("checksum").asString());
        String oldId = versions.get(1).get("saveGameUUID").asString();

        Thread.sleep(5);
        mockMvc.perform(post("/api/user/save-game/" + oldId + "/restore").param("deviceId", "laptop").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checksum").value("old"))
                .andExpect(jsonPath("$.deviceId").value("laptop"));
        versions = list(game);
        assertEquals(3, versions.size());
        assertEquals("old", versions.get(0).get("checksum").asString());
        String restoredId = versions.get(0).get("saveGameUUID").asString();
        mockMvc.perform(get("/api/user/save-game/" + restoredId)).andExpect(content().bytes("old-zip".getBytes()));
    }

    /**
     * Retention counts per archive
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void retentionCountsPerArchive() throws Exception {
        // The number of kept saves is a limit of the user, here a personal one of 2
        org.fream.user.UserEntity real = new org.fream.user.UserEntity();
        real.setUsername("ret-" + UUID.randomUUID().toString().substring(0, 8));
        real.getPersonalLimits().put("savegame.history", 2L);
        real = users.save(real);
        permissions.invalidateAll();
        user = real.getId();
        actAs(user);
        game = ownGame(user);
        for (int i = 0; i < 4; i++) {
            mockMvc.perform(upload("GAME", game, null, "saves", false, "DIRECTORY", "s" + i, "pc", "z" + i)).andExpect(status().isOk());
            Thread.sleep(5);
        }
        mockMvc.perform(upload("GAME", game, null, "config", false, "FILE", "c0", "pc", "c")).andExpect(status().isOk());

        JsonNode versions = list(game);
        Map<String, Integer> perEntry = new HashMap<>();
        for (JsonNode v : versions) {
            perEntry.merge(v.get("entryName").asString(), 1, Integer::sum);
        }
        assertEquals(Map.of("saves", 2, "config", 1), perEntry);
        // The newest two are kept
        java.util.List<String> kept = new java.util.ArrayList<>();
        for (JsonNode v : versions) {
            if (v.get("entryName").asString().equals("saves")) {
                kept.add(v.get("checksum").asString());
            }
        }
        assertEquals(java.util.List.of("s3", "s2"), kept);
    }

    /**
     * Delete slot removes all versions of one archive
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void deleteSlotRemovesAllVersionsOfOneArchive() throws Exception {
        mockMvc.perform(upload("GROUP", game, "emulator", "saves", false, "DIRECTORY", "a", "pc", "a")).andExpect(status().isOk());
        mockMvc.perform(upload("GROUP", game, "emulator", "saves", false, "DIRECTORY", "b", "pc", "b")).andExpect(status().isOk());
        mockMvc.perform(upload("GAME", game, null, "saves", false, "DIRECTORY", "c", "pc", "c")).andExpect(status().isOk());

        String body = objectMapper.writeValueAsString(Map.of("binding", "GROUP", "owningGameUUID", game.toString(),
                "shareKey", "emulator", "entryName", "saves"));
        mockMvc.perform(post("/api/user/save-games/delete-slot").contentType(MediaType.APPLICATION_JSON).content(body).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted").value(2));
        JsonNode versions = list(game);
        assertEquals(1, versions.size());
        assertEquals("GAME", versions.get(0).get("binding").asString());
    }

    /**
     * Versions of games no longer owned are deleted
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void versionsOfGamesNoLongerOwnedAreDeleted() throws Exception {
        UUID owning = ownGame(user);
        mockMvc.perform(upload("GAME", owning, null, "saves", false, "DIRECTORY", "a", "pc", "a")).andExpect(status().isOk());
        // Ownership moves away, as if the game was removed from the user
        owningGameService.findById(owning).orElseThrow().setUserUUID(UUID.randomUUID());
        assertEquals(0, list(null).size());
    }
}
