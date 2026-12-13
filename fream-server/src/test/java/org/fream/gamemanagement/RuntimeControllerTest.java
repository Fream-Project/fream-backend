package org.fream.gamemanagement;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.gamemanagement.database.runtime.execution.ExecutionPlanForm;
import org.fream.gamemanagement.database.runtime.execution.ExecutionStepForm;
import org.fream.mediamanagement.MediaCategory;
import org.fream.mediamanagement.MediaEntity;
import org.fream.mediamanagement.MediaService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Runtime upload, firmware / emulator files from the admin's computer and the execution plan's prefix setting
 * The media storage is mocked: nothing is written to the media folder
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class RuntimeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private MediaService mediaService;

    @MockitoSpyBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    /**
     * Setup before each test
     */
    @BeforeEach
    void setUp() {
        doReturn(UUID.randomUUID()).when(jwtAuthenticationFilter).getCurrentUserUUID(any(HttpServletRequest.class));
    }

    /**
     * Helper Method: Firmware upload
     * @return MockMultipartFile file
     */
    private MockMultipartFile firmware() {
        return new MockMultipartFile("file", "PS3UPDAT.PUP", "application/octet-stream", new byte[]{1, 2, 3, 4});
    }

    /**
     * Helper Method: Runtime archive stored under a name
     * @param id: UUID runtime id
     * @param filename: String expected name
     */
    private void storedMediaIs(UUID id, String filename) throws Exception {
        MediaEntity media = mock(MediaEntity.class);
        when(media.getId()).thenReturn(id);
        when(media.getOriginalFilename()).thenReturn(filename);
        when(mediaService.uploadMedia(any(), eq(MediaCategory.RUNTIME))).thenReturn(media);
    }

    /**
     * Uploaded file becomes an installed runtime
     */
    @Test
    @WithMockUser(authorities = "ADMIN")
    void uploadedFileBecomesAnInstalledRuntime() throws Exception {
        UUID mediaId = UUID.randomUUID();
        storedMediaIs(mediaId, "PS3UPDAT.PUP");

        mockMvc.perform(multipart("/api/gm/runtimes/upload").file(firmware()).with(csrf())
                        .param("name", "Console Firmware").param("versionTag", "4.92").param("category", "Firmware"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Console Firmware"))
                .andExpect(jsonPath("$.versionTag").value("4.92"))
                .andExpect(jsonPath("$.installed").value(true))
                .andExpect(jsonPath("$.mediaUUID").value(mediaId.toString()))
                .andExpect(jsonPath("$.archiveFilename").value("PS3UPDAT.PUP"))
                .andExpect(jsonPath("$.sizeBytes").value(4));

        // The same name, category and version a second time is refused
        mockMvc.perform(multipart("/api/gm/runtimes/upload").file(firmware()).with(csrf())
                        .param("name", "Console Firmware").param("versionTag", "4.92").param("category", "Firmware"))
                .andExpect(status().isBadRequest());
    }

    /**
     * Upload needs name version and category
     */
    @Test
    @WithMockUser(authorities = "ADMIN")
    void uploadNeedsNameVersionAndCategory() throws Exception {
        mockMvc.perform(multipart("/api/gm/runtimes/upload").file(firmware()).with(csrf())
                        .param("name", " ").param("versionTag", "4.92").param("category", "Firmware"))
                .andExpect(status().isBadRequest());
    }

    /**
     * Only admins upload
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void onlyAdminsUpload() throws Exception {
        mockMvc.perform(multipart("/api/gm/runtimes/upload").file(firmware()).with(csrf())
                        .param("name", "Console Firmware").param("versionTag", "4.92").param("category", "Firmware"))
                .andExpect(status().isForbidden());
    }

    /**
     * Plan without prefix setting keeps a prefix
     */
    @Test
    void planWithoutPrefixSettingKeepsAPrefix() {
        ExecutionPlanForm unset = objectMapper.readValue("{\"environmentVariables\":{},\"steps\":[]}", ExecutionPlanForm.class);
        assertTrue(unset.usesPrefix());
        ExecutionPlanForm off = objectMapper.readValue("{\"environmentVariables\":{},\"steps\":[],\"usesPrefix\":false}", ExecutionPlanForm.class);
        assertFalse(off.usesPrefix());
    }

    /**
     * Steps run always and in foreground unless set
     */
    @Test
    void stepsRunAlwaysAndInForegroundUnlessSet() {
        ExecutionStepForm unset = objectMapper.readValue(
                "{\"phase\":\"ON_GAME_START\",\"type\":\"EXECUTE_COMMAND\",\"commandOrPath\":\"x\"}", ExecutionStepForm.class);
        assertEquals(ExecutionStepForm.RunOn.ALWAYS, unset.runOn());
        assertFalse(unset.background());
        ExecutionStepForm set = objectMapper.readValue(
                "{\"phase\":\"ON_GAME_START\",\"type\":\"EXECUTE_COMMAND\",\"commandOrPath\":\"x\",\"runOn\":\"LOBBY_HOST\",\"background\":true}",
                ExecutionStepForm.class);
        assertEquals(ExecutionStepForm.RunOn.LOBBY_HOST, set.runOn());
        assertTrue(set.background());
    }
}
