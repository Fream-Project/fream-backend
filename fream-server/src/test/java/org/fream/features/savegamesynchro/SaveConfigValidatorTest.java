package org.fream.features.savegamesynchro;

import org.fream.features.savegamesynchro.entry.*;
import org.fream.features.savegamesynchro.entry.SaveConfigException.Code;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of SaveConfigValidator
 */
class SaveConfigValidatorTest {

    /**
     * Helper Method: Save entry
     * @param name: String entry name
     * @param path: String save path
     * @return SaveEntry entry
     */
    private static SaveEntry entry(String name, String path) {
        return new SaveEntry(name, path, null, null, null, null);
    }

    /**
     * Helper Method: Validation of entries fails
     * @param entries: List<SaveEntry> to check
     * @param vars: Set<String> known variables
     * @param global: boolean global entries
     * @return SaveConfigException thrown error
     */
    private static SaveConfigException entriesFail(List<SaveEntry> entries, Set<String> vars, boolean global) {
        return assertThrows(SaveConfigException.class, () -> SaveConfigValidator.validateEntries(entries, vars, global));
    }

    /**
     * Helper Method: Validation of variables fails
     * @param vars: Map<String, String> to check
     * @return SaveConfigException thrown error
     */
    private static SaveConfigException variablesFail(Map<String, String> vars) {
        return assertThrows(SaveConfigException.class, () -> SaveConfigValidator.validatePathVariables(vars));
    }

    /**
     * Entry defaults
     */
    @Test
    void entryDefaults() {
        SaveEntry e = new SaveEntry(" saves ", " {GAME_DIR}/saves ", null, null, " key ", null);
        assertEquals("saves", e.name());
        assertEquals("{GAME_DIR}/saves", e.path());
        assertEquals(SaveEntryKind.DIRECTORY, e.kind());
        assertEquals(SaveBinding.GAME, e.binding());
        assertNull(e.shareKey(), "GAME has no share key");
        assertFalse(e.perDevice());
        assertEquals("key", new SaveEntry("x", "{HOME}", null, SaveBinding.GROUP, " key ", null).shareKey());
        assertNull(new SaveEntry("x", "{HOME}", null, SaveBinding.GROUP, " ", null).shareKey());
    }

    /**
     * Valid entries
     */
    @Test
    void validEntries() {
        assertDoesNotThrow(() -> SaveConfigValidator.validateEntries(List.of(
                entry("saves", "{GAME_DIR}/saves"),
                entry("config", "{USER_HOME}/AppData/Roaming/X/config.ini"),
                new SaveEntry("emu", "{PREFIX_PATH}/Config.json", SaveEntryKind.FILE, SaveBinding.GLOBAL, "emulator", true),
                entry("shell-ish", "{HOME}/${NOT_A_PLACEHOLDER}/{lower}")
        ), Set.of("USER_HOME"), true));
        assertDoesNotThrow(() -> SaveConfigValidator.validateEntries(null, Set.of(), false));
    }

    /**
     * Entry names
     */
    @Test
    void entryNames() {
        assertEquals(Code.ENTRY_NAME_INVALID, entriesFail(List.of(entry("Saves", "{HOME}")), Set.of(), false).getCode());
        assertEquals(Code.ENTRY_NAME_INVALID, entriesFail(List.of(entry("", "{HOME}")), Set.of(), false).getCode());
        assertEquals(Code.ENTRY_NAME_INVALID, entriesFail(List.of(entry("a b", "{HOME}")), Set.of(), false).getCode());
        assertEquals(Code.ENTRY_NAME_INVALID, entriesFail(List.of(entry("x".repeat(41), "{HOME}")), Set.of(), false).getCode());
        SaveConfigException dup = entriesFail(List.of(entry("saves", "{HOME}/a"), entry("saves", "{HOME}/b")), Set.of(), false);
        assertEquals(Code.ENTRY_NAME_DUPLICATE, dup.getCode());
        assertEquals("saves", dup.getSubject());
    }

    /**
     * Paths
     */
    @Test
    void paths() {
        assertEquals(Code.PATH_EMPTY, entriesFail(List.of(entry("a", " ")), Set.of(), false).getCode());
        assertEquals(Code.PATH_NOT_ANCHORED, entriesFail(List.of(entry("a", "/home/user/saves")), Set.of(), false).getCode());
        assertEquals(Code.PATH_NOT_ANCHORED, entriesFail(List.of(entry("a", "saves/{GAME_DIR}")), Set.of(), false).getCode());
        assertEquals(Code.PATH_PARENT_SEGMENT, entriesFail(List.of(entry("a", "{GAME_DIR}/../x")), Set.of(), false).getCode());
        assertEquals(Code.PATH_PARENT_SEGMENT, entriesFail(List.of(entry("a", "{GAME_DIR}\\..\\x")), Set.of(), false).getCode());
        assertDoesNotThrow(() -> SaveConfigValidator.validateEntries(List.of(entry("a", "{GAME_DIR}/..x/x..")), Set.of(), false));
    }

    /**
     * Placeholders
     */
    @Test
    void placeholders() {
        SaveConfigException unknown = entriesFail(List.of(entry("a", "{USER_HOME}/x")), Set.of(), false);
        assertEquals(Code.UNKNOWN_PLACEHOLDER, unknown.getCode());
        assertEquals("{USER_HOME}", unknown.getDetail());
        for (String launchOnly : List.of("{GAME_DIR}/{VIRTUAL_IP}", "{GAME_EXE}", "{RUNTIME_PATH_0}/x", "{HOME}/{LOBBY_NAME}")) {
            assertEquals(Code.PLACEHOLDER_NOT_ALLOWED, entriesFail(List.of(entry("a", launchOnly)), Set.of(), false).getCode(), launchOnly);
        }
        assertEquals(Code.TEXT_OPTION_NOT_ALLOWED,
                entriesFail(List.of(entry("a", "{HOME}/{USERNAME_1_10_\"^a-z\"_\"_\"}")), Set.of(), false).getCode());
    }

    /**
     * Bindings
     */
    @Test
    void bindings() {
        SaveEntry global = new SaveEntry("c", "{HOME}/c", null, SaveBinding.GLOBAL, "emulator", false);
        assertEquals(Code.GLOBAL_NOT_ALLOWED, entriesFail(List.of(global), Set.of(), false).getCode());
        SaveEntry noKey = new SaveEntry("c", "{HOME}/c", null, SaveBinding.GLOBAL, null, false);
        assertEquals(Code.SHARE_KEY_REQUIRED, entriesFail(List.of(noKey), Set.of(), true).getCode());
        SaveEntry badKey = new SaveEntry("c", "{HOME}/c", null, SaveBinding.GROUP, "Ryu Jinx", false);
        assertEquals(Code.SHARE_KEY_INVALID, entriesFail(List.of(badKey), Set.of(), true).getCode());
        assertDoesNotThrow(() -> SaveConfigValidator.validateEntries(
                List.of(new SaveEntry("c", "{HOME}/c", null, SaveBinding.GROUP, null, false)), Set.of(), false));
    }

    /**
     * Path variables
     */
    @Test
    void pathVariables() {
        Map<String, String> ok = new LinkedHashMap<>();
        ok.put("DRIVE_C", "{PREFIX_PATH}/pfx/drive_c");
        ok.put("USER_HOME", "{DRIVE_C}/users/steamuser");
        ok.put("DOCUMENTS", "{USER_HOME}/Documents");
        ok.put("WIN_HOME", "C:/Users/someone");
        assertDoesNotThrow(() -> SaveConfigValidator.validatePathVariables(ok));
        assertDoesNotThrow(() -> SaveConfigValidator.validatePathVariables(null));

        assertEquals(Code.VARIABLE_NAME_INVALID, variablesFail(Map.of("user_home", "{HOME}")).getCode());
        assertEquals(Code.VARIABLE_RESERVED, variablesFail(Map.of("HOME", "{PREFIX_PATH}")).getCode());
        assertEquals(Code.VARIABLE_RESERVED, variablesFail(Map.of("RUNTIME_PATH_9", "{HOME}")).getCode());
        assertEquals(Code.VARIABLE_RESERVED, variablesFail(Map.of("USERNAME", "x")).getCode());
        assertEquals(Code.VARIABLE_EMPTY, variablesFail(Map.of("X", " ")).getCode());
        assertEquals(Code.UNKNOWN_PLACEHOLDER, variablesFail(Map.of("X", "{NOPE}/x")).getCode());
        assertEquals(Code.PLACEHOLDER_NOT_ALLOWED, variablesFail(Map.of("X", "{VIRTUAL_IP}")).getCode());
    }

    /**
     * Path variable cycles
     */
    @Test
    void pathVariableCycles() {
        SaveConfigException self = variablesFail(Map.of("A", "{A}/x"));
        assertEquals(Code.VARIABLE_CYCLE, self.getCode());
        assertEquals("A -> A", self.getDetail());

        Map<String, String> ring = new LinkedHashMap<>();
        ring.put("A", "{B}");
        ring.put("B", "{C}");
        ring.put("C", "{A}");
        ring.put("D", "{A}");
        SaveConfigException cycle = variablesFail(ring);
        assertEquals(Code.VARIABLE_CYCLE, cycle.getCode());
        assertEquals("A -> B -> C -> A", cycle.getDetail());

        // A diamond is not a cycle
        Map<String, String> diamond = Map.of("A", "{B}/{C}", "B", "{D}", "C", "{D}", "D", "{HOME}");
        assertDoesNotThrow(() -> SaveConfigValidator.validatePathVariables(diamond));
    }

    /**
     * Placeholder scanner
     */
    @Test
    void placeholderScanner() {
        List<SavePlaceholders.Found> found = SavePlaceholders.find("{A}/${B}/{c}/{D_1}/{USERNAME_1_10_\"x\"_\"_\"}/{}/{E");
        assertEquals(List.of(
                new SavePlaceholders.Found("A", false),
                new SavePlaceholders.Found("D_1", false),
                new SavePlaceholders.Found("USERNAME_1_10", true)), found);
        assertTrue(SavePlaceholders.find(null).isEmpty());
    }

    /**
     * Slots
     */
    @Test
    void slots() {
        java.util.UUID game = java.util.UUID.randomUUID();
        assertNull(new SaveSlot(SaveBinding.GAME, game, null, "saves", null).problem());
        assertNull(new SaveSlot(SaveBinding.GROUP, game, "emulator", "saves", null).problem());
        assertNull(new SaveSlot(SaveBinding.GLOBAL, null, "emulator", "config", "dev-1").problem());
        assertEquals("owning game missing", new SaveSlot(SaveBinding.GAME, null, null, "saves", null).problem());
        assertEquals("GAME has no share key", new SaveSlot(SaveBinding.GAME, game, "k", "saves", null).problem());
        assertEquals("share key missing", new SaveSlot(SaveBinding.GROUP, game, " ", "saves", null).problem());
        assertEquals("GLOBAL has no game", new SaveSlot(SaveBinding.GLOBAL, game, "k", "c", null).problem());
        assertEquals("invalid entry name", new SaveSlot(SaveBinding.GAME, game, null, "Bad Name", null).problem());
        assertEquals("binding missing", new SaveSlot(null, game, null, "saves", null).problem());

        String perDevice = new SaveSlot(SaveBinding.GLOBAL, null, "emulator", "config", "dev-1").key();
        String shared = new SaveSlot(SaveBinding.GLOBAL, null, "emulator", "config", null).key();
        assertFalse(perDevice.equals(shared));
        assertEquals(new SaveSlot(SaveBinding.GAME, game, null, "saves", " ").key(),
                new SaveSlot(SaveBinding.GAME, game, "", "saves", null).key());
    }
}
