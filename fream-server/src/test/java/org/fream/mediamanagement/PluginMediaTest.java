package org.fream.mediamanagement;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.plugin.data.PluginDataDeletionService;
import org.fream.settings.SettingsServiceInterface;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Media of plugins: own categories and folders, the admin's size limit, who may see them, deletion with the plugin's data
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PluginMediaTest {

    @Autowired private MediaServiceInterface mediaService;
    @Autowired private SettingsServiceInterface settings;
    @Autowired private PluginDataDeletionService deletion;
    @Autowired private MockMvc mockMvc;
    @MockitoSpyBean private JwtAuthenticationFilter jwt;

    @TempDir
    Path root;

    private final UUID owner = UUID.randomUUID();
    private final UUID stranger = UUID.randomUUID();
    private final MediaCategory covers = MediaCategory.forPlugin("shop", "covers");

    /**
     * Setup before each test
     */
    @BeforeEach
    void setUp() {
        settings.updateSettingValue("fream_data_root_path", root.toString());
        settings.updateSettingValue(MediaService.PLUGIN_MEDIA_MAX_MB, "1");
    }

    /**
     * Cleanup after each test
     */
    @AfterEach
    void tearDown() throws Exception {
        settings.updateSettingValue(MediaService.PLUGIN_MEDIA_MAX_MB, "50");
        deletion.deleteData("shop");
    }

    /**
     * Helper Method: Stores random bytes as media
     * @param category: MediaCategory category
     * @param ownerId: UUID owner, null for none
     * @param bytes: int size
     * @return Media stored
     */
    private Media store(MediaCategory category, UUID ownerId, int bytes) throws IOException {
        return mediaService.uploadMedia(FileUpload.ofBytes("a.png", "image/png", new byte[bytes]), category, ownerId);
    }

    /**
     * Helper Method: Logs the user into the security context
     * @param user: UUID user id
     */
    private void actAs(UUID user) {
        doReturn(user).when(jwt).getCurrentUserUUID(any(HttpServletRequest.class));
    }

    /**
     * Plugin media go to their own folder
     */
    @Test
    void pluginMediaGoToTheirOwnFolder() throws IOException {
        Media media = store(covers, owner, 10);
        assertEquals(covers, media.getCategory());
        assertEquals(root.resolve("media").resolve("plugin.shop.covers").toAbsolutePath(), mediaService.getPhysicalPath(media).getParent());
    }

    /**
     * The admins limit holds for plugins only
     */
    @Test
    void theAdminsLimitHoldsForPluginsOnly() throws IOException {
        int oneMb = 1024 * 1024;
        // exactly the limit
        store(covers, owner, oneMb);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> store(covers, owner, oneMb + 1));
        assertTrue(e.getMessage().contains("plugin_media_max_mb"), e.getMessage());
        // core media are not limited by this setting
        store(MediaCategory.OTHER, owner, oneMb + 1);

        settings.updateSettingValue(MediaService.PLUGIN_MEDIA_MAX_MB, "2");
        // raised by the admin
        store(covers, owner, oneMb + 1);
        settings.updateSettingValue(MediaService.PLUGIN_MEDIA_MAX_MB, "nonsense");
        // broken setting: falls back to 50
        store(covers, owner, oneMb + 1);
        settings.updateSettingValue(MediaService.PLUGIN_MEDIA_MAX_MB, "-5");
        assertThrows(IllegalArgumentException.class, () -> store(covers, owner, 1), "negative: nothing allowed");
    }

    /**
     * Too large file from a path is refused too
     */
    @Test
    void tooLargeFileFromAPathIsRefusedToo() throws IOException {
        Path big = root.resolve("big.bin");
        Files.write(big, new byte[1024 * 1024 + 1]);
        assertThrows(IllegalArgumentException.class, () -> mediaService.saveFromFile(big.toFile(), covers, owner));
    }

    /**
     * Private media only for their owner shared ones for everyone
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void privateMediaOnlyForTheirOwnerSharedOnesForEveryone() throws Exception {
        Media own = store(covers, owner, 10);
        Media shared = store(covers, null, 10);

        actAs(owner);
        mockMvc.perform(get("/api/media/" + own.getId())).andExpect(status().isOk());
        mockMvc.perform(get("/api/media/" + shared.getId())).andExpect(status().isOk());

        actAs(stranger);
        mockMvc.perform(get("/api/media/" + own.getId())).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/media/" + shared.getId())).andExpect(status().isOk());
    }

    /**
     * A download names the file like the upload, stored under its id
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void aDownloadNamesTheFileLikeTheUpload() throws Exception {
        Media upload = mediaService.uploadMedia(FileUpload.ofBytes("Spielstand Ärger 1.zip", "application/zip", new byte[10]),
                covers, owner);
        assertFalse(mediaService.getPhysicalPath(upload).getFileName().toString().startsWith("Spielstand"), "stored by id");
        actAs(owner);
        mockMvc.perform(get("/api/media/" + upload.getId())).andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.startsWith("inline;"),
                        org.hamcrest.Matchers.containsString("filename*=UTF-8''Spielstand%20%C3%84rger%201.zip"))));
    }

    /**
     * Deleting the plugins data removes its media but no others
     */
    @Test
    void deletingThePluginsDataRemovesItsMediaButNoOthers() throws Exception {
        Media pluginMedia = store(covers, owner, 10);
        Media otherPlugin = store(MediaCategory.forPlugin("shopping", "covers"), owner, 10);
        Media core = store(MediaCategory.OTHER, owner, 10);
        Path pluginFile = mediaService.getPhysicalPath(pluginMedia);

        Map<String, Object> result = deletion.deleteData("shop");

        assertEquals(1, result.get("media"));
        assertTrue(mediaService.findById(pluginMedia.getId()).isEmpty());
        assertFalse(Files.exists(pluginFile));
        assertTrue(mediaService.findById(otherPlugin.getId()).isPresent(), "plugin 'shopping' is not 'shop'");
        assertTrue(mediaService.findById(core.getId()).isPresent());
        deletion.deleteData("shopping");
    }
}
