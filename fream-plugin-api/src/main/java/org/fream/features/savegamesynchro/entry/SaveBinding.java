package org.fream.features.savegamesynchro.entry;

/**
 * Who shares the cloud archive of a save entry
 */
public enum SaveBinding {
    /**
     * All executors of the game with an entry of this name share one archive
     */
    GAME,
    /**
     * All executors of the game with the same share key, e.g. emulator, without key the executor ID is the key
     */
    GROUP,
    /**
     * All games of all executors with the same share key share one archive, e.g. one emulator configuration
     */
    GLOBAL
}
