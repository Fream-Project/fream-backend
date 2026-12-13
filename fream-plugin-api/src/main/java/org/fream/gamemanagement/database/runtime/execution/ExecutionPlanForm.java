package org.fream.gamemanagement.database.runtime.execution;

import org.fream.features.savegamesynchro.entry.SaveEntriesMode;
import org.fream.features.savegamesynchro.entry.SaveEntry;

import java.util.List;
import java.util.Map;

/**
 * Execution blueprint how a client prepares and launches a game via a GameExecutor
 * Launch command is the last EXECUTE_COMMAND step in ON_GAME_START
 * @param environmentVariables: Map of environment variables and value templates
 * @param steps: List of steps across the lifecycle phases
 * @param usesPrefix: Boolean client keeps a prefix folder per game, e.g. a Wine prefix, without it no {PREFIX_PATH},
 * default true
 * @param pathVariables: Map placeholder name to value with placeholders, e.g. {USER_HOME}, usable in save paths and
 * steps, built in names not redefinable
 * @param saveEntries: List of save entries of this plan
 * @param saveEntriesMode: SaveEntriesMode how they combine with the game entries, default MERGE
 */
public record ExecutionPlanForm(
        Map<String, String> environmentVariables,
        List<ExecutionStepForm> steps,
        Boolean usesPrefix,
        Map<String, String> pathVariables,
        List<SaveEntry> saveEntries,
        SaveEntriesMode saveEntriesMode
) {
    /**
     * Sets the defaults for missing values
     */
    public ExecutionPlanForm {
        if (environmentVariables == null) {
            environmentVariables = Map.of();
        }
        if (steps == null) {
            steps = List.of();
        }
        if (usesPrefix == null) {
            usesPrefix = true;
        }
        if (pathVariables == null) {
            pathVariables = Map.of();
        }
        if (saveEntries == null) {
            saveEntries = List.of();
        }
        if (saveEntriesMode == null) {
            saveEntriesMode = SaveEntriesMode.MERGE;
        }
    }
}
