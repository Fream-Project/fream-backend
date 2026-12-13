package org.fream.gamemanagement.database.runtime.execution;

/**
 * Defines the exact lifecycle phase in which an execution step must be triggered
 */
public enum StepPhase {
    ON_RUNTIME_INSTALL,
    ON_GAME_INSTALL,
    ON_GAME_START,
    ON_MULTIPLAYER_LOBBY_CHANGE,
    ON_GAME_CLOSE,
    ON_GAME_UNINSTALL,
    ON_RUNTIME_UNINSTALL
}