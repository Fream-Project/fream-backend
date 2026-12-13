package org.fream.gamemanagement.database.runtime.execution;

/**
 * Single step run in one phase of the executor lifecycle
 * @param phase: StepPhase when this step runs
 * @param type: StepType action to perform
 * @param commandOrPath: String command or target path template with placeholders
 * @param workingDirectory: String optional working directory
 * @param content: String file content template for CREATE_TEXT_FILE
 * @param runOn: RunOn depending on the Fream lobby of the player, default ALWAYS
 * @param background: Boolean EXECUTE_COMMAND in ON_GAME_START started next to the game, e.g. a room server, ended with
 * the game, never the launch step
 */
public record ExecutionStepForm(
        StepPhase phase,
        StepType type,
        String commandOrPath,
        String workingDirectory,
        String content,
        RunOn runOn,
        Boolean background
) {
    /**
     * Sets the defaults for missing values
     */
    public ExecutionStepForm {
        if (runOn == null) {
            runOn = RunOn.ALWAYS;
        }
        if (background == null) {
            background = false;
        }
    }

    /**
     * Action of a step
     */
    public enum StepType {
        CREATE_DIRECTORY,
        DELETE_DIRECTORY,
        EXECUTE_COMMAND,
        INSTALL_REDISTRIBUTABLE,
        UNPACK_ARCHIVE,
        CREATE_TEXT_FILE
    }

    /**
     * When a step runs, depending on the connected Fream lobby of the player, the virtual LAN
     */
    public enum RunOn {
        /**
         * Always
         */
        ALWAYS,
        /**
         * Connected to a lobby, as host or guest
         */
        IN_LOBBY,
        /**
         * Not connected to a lobby
         */
        NO_LOBBY,
        /**
         * Connected, and the player created the lobby
         */
        LOBBY_HOST,
        /**
         * Connected to someone else's lobby
         */
        LOBBY_GUEST
    }
}
