package org.fream.features.savegamesynchro;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.mediamanagement.MediaEntity;
import org.fream.mediamanagement.MediaService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * An upload of the other kind, folder / file is answered with 409, also when the controller's transaction is the
 * outermost one, no test transaction around it: the refused upload must not mark it rollback-only, which made
 * the server answer 500, found by the client's end-to-end test
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SaveGameKindConflictTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SaveGameRepository saveGameRepository;

    @MockitoBean
    private MediaService mediaService;

    @MockitoSpyBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    private UUID user;

    /**
     * Setup before each test
     */
    @BeforeEach
    void setUp() throws Exception {
        user = UUID.randomUUID();
        doReturn(user).when(jwtAuthenticationFilter).getCurrentUserUUID(any(HttpServletRequest.class));
        MediaEntity media = mock(MediaEntity.class);
        when(media.getId()).thenAnswer(inv -> UUID.randomUUID());
        when(mediaService.uploadMedia(any(), any(), any())).thenReturn(media);
    }

    /**
     * Cleanup after each test
     */
    @AfterEach
    void cleanUp() {
        saveGameRepository.deleteAll(saveGameRepository.findAllByUserUUID(user));
    }

    /**
     * Helper Method: Upload request of a kind
     * @param kind: String folder or file
     * @return MockMultipartHttpServletRequestBuilder request
     */
    private org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder upload(String kind) {
        return (org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder) multipart("/api/user/save-game/create")
                .file(new MockMultipartFile("file", "a.zip", "application/zip", new byte[]{1, 2}))
                .param("binding", "GLOBAL").param("shareKey", "emulator").param("entryName", "config")
                .param("perDevice", "false").param("kind", kind).param("checksum", "x").param("checksumType", "MD5")
                .param("deviceId", "pc")
                .with(csrf());
    }

    /**
     * Other kind is a conflict not a server error
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void otherKindIsAConflictNotAServerError() throws Exception {
        mockMvc.perform(upload("FILE")).andExpect(status().isOk());
        mockMvc.perform(upload("DIRECTORY"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("KIND_MISMATCH"));
    }
}
