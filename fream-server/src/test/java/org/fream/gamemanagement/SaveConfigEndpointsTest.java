package org.fream.gamemanagement;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.features.savegamesynchro.entry.SaveBinding;
import org.fream.features.savegamesynchro.entry.SaveEntriesMode;
import org.fream.features.savegamesynchro.entry.SaveEntry;
import org.fream.gamemanagement.database.executor.GameExecutorServiceInterface;
import org.fream.gamemanagement.database.executor.operators.NativeOperator;
import org.fream.gamemanagement.database.game.GameEntity;
import org.fream.gamemanagement.database.game.GameServiceInterface;
import org.fream.gamemanagement.database.runtime.execution.ExecutionPlanForm;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Save entries and path variables are checked when a plan or game is saved
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class SaveConfigEndpointsTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameExecutorServiceInterface gameExecutorService;

    @Autowired
    private GameServiceInterface gameService;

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
     * Helper Method: Plan with variables and entries
     * @param vars: Map<String, String> variables
     * @param entries: List<SaveEntry> save entries
     * @return ExecutionPlanForm plan
     */
    private static ExecutionPlanForm plan(Map<String, String> vars, List<SaveEntry> entries) {
        return new ExecutionPlanForm(Map.of(), List.of(), true, vars, entries, SaveEntriesMode.REPLACE);
    }

    /**
     * Helper Method: Stored executor
     * @return UUID id
     */
    private UUID executor() {
        return gameExecutorService.createExecutor("Test", new NativeOperator(), plan(Map.of(), List.of())).getId();
    }

    /**
     * Plan defaults
     */
    @Test
    void planDefaults() {
        ExecutionPlanForm unset = objectMapper.readValue("{\"steps\":[]}", ExecutionPlanForm.class);
        assertEquals(Map.of(), unset.pathVariables());
        assertEquals(List.of(), unset.saveEntries());
        assertEquals(SaveEntriesMode.MERGE, unset.saveEntriesMode());
    }

    /**
     * Plan is validated
     */
    @Test
    @WithMockUser(authorities = "ADMIN")
    void planIsValidated() throws Exception {
        UUID id = executor();
        ExecutionPlanForm valid = plan(Map.of("USER_HOME", "{PREFIX_PATH}/pfx/drive_c/users/steamuser"), List.of(
                new SaveEntry("saves", "{PREFIX_PATH}/bis/user", null, SaveBinding.GROUP, "emulator", false),
                new SaveEntry("config", "{USER_HOME}/Config.json", null, SaveBinding.GLOBAL, "emulator", true)));
        mockMvc.perform(put("/api/gm/executor/" + id + "/execution-plan").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(valid)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.executionPlan.saveEntriesMode").value("REPLACE"))
                .andExpect(jsonPath("$.executionPlan.saveEntries[1].binding").value("GLOBAL"))
                .andExpect(jsonPath("$.executionPlan.pathVariables.USER_HOME").exists());

        ExecutionPlanForm cycle = plan(Map.of("A", "{B}", "B", "{A}"), List.of());
        mockMvc.perform(put("/api/gm/executor/" + id + "/execution-plan").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(cycle)).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("SAVE_CONFIG_INVALID"))
                .andExpect(jsonPath("$.code").value("VARIABLE_CYCLE"));

        ExecutionPlanForm unknown = plan(Map.of(), List.of(new SaveEntry("saves", "{USER_HOME}/x", null, null, null, null)));
        mockMvc.perform(put("/api/gm/executor/" + id + "/execution-plan").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(unknown)).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNKNOWN_PLACEHOLDER"))
                .andExpect(jsonPath("$.subject").value("saves"))
                .andExpect(jsonPath("$.detail").value("{USER_HOME}"));
    }

    /**
     * Game entries are validated
     */
    @Test
    @WithMockUser(authorities = "ADMIN")
    void gameEntriesAreValidated() throws Exception {
        GameEntity game = new GameEntity();
        game.setTitle("Save Test");
        gameService.save(game);
        gameExecutorService.createExecutor("Proton", new NativeOperator(),
                plan(Map.of("DOCUMENTS", "{PREFIX_PATH}/pfx/drive_c/users/steamuser/Documents"), List.of()));

        String ok = objectMapper.writeValueAsString(Map.of("uuid", game.getId().toString(), "saveEntries", List.of(
                Map.of("name", "saves", "path", "{DOCUMENTS}/My Games/X"))));
        mockMvc.perform(post("/api/gm/game/edit").contentType(MediaType.APPLICATION_JSON).content(ok).with(csrf()))
                .andExpect(status().isOk());
        GameEntity stored = (GameEntity) gameService.findById(game.getId()).orElseThrow();
        assertEquals("{DOCUMENTS}/My Games/X", stored.getSaveEntries().getFirst().path());

        String global = objectMapper.writeValueAsString(Map.of("uuid", game.getId().toString(), "saveEntries", List.of(
                Map.of("name", "c", "path", "{HOME}/c", "binding", "GLOBAL", "shareKey", "k"))));
        mockMvc.perform(post("/api/gm/game/edit").contentType(MediaType.APPLICATION_JSON).content(global).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GLOBAL_NOT_ALLOWED"));

        String clear = objectMapper.writeValueAsString(Map.of("uuid", game.getId().toString(), "saveEntries", List.of()));
        mockMvc.perform(post("/api/gm/game/edit").contentType(MediaType.APPLICATION_JSON).content(clear).with(csrf()))
                .andExpect(status().isOk());
        assertEquals(0, ((GameEntity) gameService.findById(game.getId()).orElseThrow()).getSaveEntries().size());
    }
}
