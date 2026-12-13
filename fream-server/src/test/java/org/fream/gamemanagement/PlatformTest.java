package org.fream.gamemanagement;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.gamemanagement.database.executor.GameExecutor;
import org.fream.gamemanagement.database.executor.GameExecutorServiceInterface;
import org.fream.gamemanagement.database.executor.operators.NativeOperator;
import org.fream.gamemanagement.database.game.GameEntity;
import org.fream.gamemanagement.database.game.GameServiceInterface;
import org.fream.gamemanagement.database.library.Library;
import org.fream.gamemanagement.database.library.LibraryServiceInterface;
import org.fream.gamemanagement.database.platform.Platform;
import org.fream.gamemanagement.database.platform.PlatformServiceInterface;
import org.fream.gamemanagement.database.platform.PlatformServiceInterface.PlatformInUseException;
import org.fream.gamemanagement.database.runtime.execution.ExecutionPlanForm;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Platforms: the first ones, names, refused deletion, default of a library and game edit
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class PlatformTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private PlatformServiceInterface platforms;
    @Autowired private GameExecutorServiceInterface executors;
    @Autowired private LibraryServiceInterface libraries;
    @Autowired private GameServiceInterface games;
    @Autowired private EntityManager entityManager;
    @MockitoSpyBean private JwtAuthenticationFilter jwtAuthenticationFilter;

    @TempDir Path dir;

    /**
     * Setup before each test
     */
    @BeforeEach
    void setUp() {
        doReturn(UUID.randomUUID()).when(jwtAuthenticationFilter).getCurrentUserUUID(any(HttpServletRequest.class));
    }

    /**
     * Helper Method: Platform by name
     * @param name: String name
     * @return Platform platform
     */
    private Platform named(String name) {
        return platforms.findAll().stream().filter(p -> p.getName().equals(name)).findFirst().orElseThrow();
    }

    /**
     * The first platforms exist
     */
    @Test
    void theFirstPlatformsExist() {
        List<String> names = platforms.findAll().stream().map(Platform::getName).toList();
        assertTrue(names.containsAll(List.of("Windows", "Linux")), names.toString());
        assertFalse(names.contains("Mac OS"), names.toString());
    }

    /**
     * Names are trimmed and unique
     */
    @Test
    void namesAreTrimmedAndUnique() {
        Platform console = platforms.create("  Console ");
        assertEquals("Console", console.getName());
        assertThrows(IllegalArgumentException.class, () -> platforms.create("console"));
        assertThrows(IllegalArgumentException.class, () -> platforms.create(" "));
        assertThrows(IllegalArgumentException.class, () -> platforms.create("x".repeat(61)));
        assertThrows(IllegalArgumentException.class, () -> platforms.rename(console.getId(), "windows"));
        assertEquals("Retro console", platforms.rename(console.getId(), "Retro console").getName());
        assertEquals("Retro console", platforms.rename(console.getId(), "Retro console").getName(), "own name is fine");
    }

    /**
     * A used platform cannot be deleted
     */
    @Test
    void aUsedPlatformCannotBeDeleted() throws Exception {
        Platform console = platforms.create("Console");
        GameExecutor emulator = executors.createExecutor("Emulator", new NativeOperator(), new ExecutionPlanForm(Map.of(), List.of(), true, null, null, null));
        executors.setPlatformIds(emulator.getId(), Set.of(console.getId()));
        Library lib = libraries.createLibrary("Console games", dir.toString(), console.getId());
        entityManager.flush();

        PlatformInUseException e = assertThrows(PlatformInUseException.class, () -> platforms.delete(console.getId()));
        assertEquals(new PlatformServiceInterface.PlatformUsage(0, 1, 1), e.usage());

        mockMvc.perform(delete("/api/gm/platforms/" + console.getId()).with(csrf()).with(admin()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("PLATFORM_IN_USE"))
                .andExpect(jsonPath("$.libraries").value(1))
                .andExpect(jsonPath("$.executors").value(1));

        executors.setPlatformIds(emulator.getId(), Set.of());
        libraries.findById(lib.getId()).ifPresent(l -> {
            ((org.fream.gamemanagement.database.library.LibraryEntity) l).setDefaultPlatformId(null);
            libraries.save(l);
        });
        entityManager.flush();
        mockMvc.perform(delete("/api/gm/platforms/" + console.getId()).with(csrf()).with(admin()))
                .andExpect(status().isNoContent());
        assertTrue(platforms.findById(console.getId()).isEmpty());
    }

    /**
     * Games get a platform by editing and show it
     */
    @Test
    void gamesGetAPlatformByEditingAndShowIt() throws Exception {
        Platform windows = named("Windows");
        Library lib = libraries.createLibrary("PC", dir.toString(), windows.getId());
        GameEntity game = (GameEntity) games.createGame(lib.getId(), "hades", null);
        assertEquals(windows.getId(), game.getPlatformId(), "the default of the library");
        entityManager.flush();

        Platform linux = named("Linux");
        mockMvc.perform(post("/api/gm/game/edit").contentType(MediaType.APPLICATION_JSON).with(csrf()).with(admin())
                        .content("{\"uuid\":\"" + game.getId() + "\",\"platformId\":\"" + linux.getId() + "\"}"))
                .andExpect(status().isOk());
        assertEquals(linux.getId(), games.findById(game.getId()).orElseThrow().getPlatformId());

        mockMvc.perform(post("/api/gm/game/edit").contentType(MediaType.APPLICATION_JSON).with(csrf()).with(admin())
                        .content("{\"uuid\":\"" + game.getId() + "\",\"platformId\":\"" + UUID.randomUUID() + "\",\"title\":\"x\"}"))
                .andExpect(status().isBadRequest());
        assertNotEquals("x", games.findById(game.getId()).orElseThrow().getTitle(), "nothing changed");

        mockMvc.perform(post("/api/gm/game/edit").contentType(MediaType.APPLICATION_JSON).with(csrf()).with(admin())
                        .content("{\"uuid\":\"" + game.getId() + "\",\"platformId\":\"\"}"))
                .andExpect(status().isOk());
        assertNull(games.findById(game.getId()).orElseThrow().getPlatformId(), "empty clears it");

        mockMvc.perform(get("/api/gm/platforms").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name == 'Windows')]").exists());
    }

    /**
     * Helper Method: Request as admin
     * @return RequestPostProcessor post processor
     */
    private static org.springframework.test.web.servlet.request.RequestPostProcessor admin() {
        return org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user("admin").authorities(
                new org.springframework.security.core.authority.SimpleGrantedAuthority("ADMIN"));
    }
}
