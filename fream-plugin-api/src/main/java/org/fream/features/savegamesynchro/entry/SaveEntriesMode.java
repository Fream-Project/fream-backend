package org.fream.features.savegamesynchro.entry;

/**
 * How the save entries of an execution plan combine with those of the game
 */
public enum SaveEntriesMode {
    /**
     * Entries of game and plan together, a plan entry with the name of a game entry replaces only that one
     */
    MERGE,
    /**
     * Only the plan entries, e.g. emulators where the save place of the game means nothing
     */
    REPLACE
}
