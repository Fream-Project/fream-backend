package org.fream.features.multiplayer;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.features.multiplayer.dto.CreateNetworkForm;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for VirtualNetworkController
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class VirtualNetworkControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoSpyBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    private UUID testUserUUID;

    /**
     * Setup before each test
     */
    @BeforeEach
    void setUp() {
        testUserUUID = UUID.randomUUID();
        // Return our test UUID whenever getCurrentUserUUID is called on the filter
        doReturn(testUserUUID).when(jwtAuthenticationFilter).getCurrentUserUUID(any(HttpServletRequest.class));
    }

    /**
     * Test the creation of a new virtual network
     * @throws Exception if something goes wrong during the request
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void testCreateNetwork() throws Exception {
        CreateNetworkForm form = new CreateNetworkForm("Test Retro LAN", List.of());

        mockMvc.perform(post("/api/multiplayer/network/create")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(form)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Test Retro LAN"))
                .andExpect(jsonPath("$.hostId").value(testUserUUID.toString()))
                .andExpect(jsonPath("$.baseIp").value("10.0.0.0"));
    }

    /**
     * Test joining an existing virtual network
     * @throws Exception if something goes wrong during the request
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void testJoinNetwork() throws Exception {
        // Create a new network, host joins automatically
        CreateNetworkForm form = new CreateNetworkForm("Test Network", List.of());
        MvcResult result = mockMvc.perform(post("/api/multiplayer/network/create")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(form)))
                .andExpect(status().isOk())
                .andReturn();

        // Extract the created network ID from the JSON response
        String responseString = result.getResponse().getContentAsString();
        String networkId = objectMapper.readTree(responseString).get("id").asString();

        // Stub a second user and join the network
        UUID player2UUID = UUID.randomUUID();
        doReturn(player2UUID).when(jwtAuthenticationFilter).getCurrentUserUUID(any(HttpServletRequest.class));

        mockMvc.perform(post("/api/multiplayer/network/join")
                        .with(csrf())
                        .param("networkId", networkId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(player2UUID.toString()))
                .andExpect(jsonPath("$.virtualIpAddress").exists())
                .andExpect(jsonPath("$.virtualMacAddress").exists());
    }

    /**
     * Test that a user cannot join the same network twice
     * @throws Exception if something goes wrong during the request
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void testDoubleJoinFails() throws Exception {
        // Create network, host joins automatically
        CreateNetworkForm form = new CreateNetworkForm("Test Network", List.of());
        MvcResult result = mockMvc.perform(post("/api/multiplayer/network/create")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(form)))
                .andExpect(status().isOk())
                .andReturn();

        String networkId = objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asString();

        // Host attempts to join again
        // should return 409 CONFLICT
        mockMvc.perform(post("/api/multiplayer/network/join")
                        .with(csrf())
                        .param("networkId", networkId))
                .andExpect(status().isConflict());
    }

    /**
     * Test retrieving the list of members in a network
     * @throws Exception if something goes wrong during the request
     */
    @Test
    @org.fream.testsupport.WithDefaultUser
    void testGetNetworkMembers() throws Exception {
        // Create network
        CreateNetworkForm form = new CreateNetworkForm("Members Test LAN", List.of());
        MvcResult result = mockMvc.perform(post("/api/multiplayer/network/create")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(form)))
                .andExpect(status().isOk())
                .andReturn();

        String networkId = objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asString();

        // Verify host is listed as member
        mockMvc.perform(get("/api/multiplayer/network/members")
                        .param("networkId", networkId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].userId").value(testUserUUID.toString()))
                .andExpect(jsonPath("$[0].virtualIpAddress").value("10.0.0.2"));
    }
}