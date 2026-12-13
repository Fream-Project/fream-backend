package org.fream.features.savegamesynchro;

import org.fream.features.savegamesynchro.entry.SaveBinding;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Identity of one cloud archive of a user, shared by all its versions
 * GAME is owning game and entry name, GROUP adds the share key, GLOBAL is share key and entry name without game
 * Per device entries add the device
 * @param binding: SaveBinding who shares the archive
 * @param owningGameUUID: UUID owning game for GAME and GROUP, null for GLOBAL
 * @param shareKey: String sharing group for GROUP and GLOBAL, null for GAME, client uses the executor ID for GROUP
 * without key
 * @param entryName: String name of the save entry
 * @param deviceId: String device of a per device entry, else null
 */
public record SaveSlot(SaveBinding binding, UUID owningGameUUID, String shareKey, String entryName, String deviceId) {

    private static final Pattern KEY = Pattern.compile("[a-z0-9][a-z0-9_-]{0,39}");

    /**
     * Blank values become null
     */
    public SaveSlot {
        shareKey = blankToNull(shareKey);
        entryName = blankToNull(entryName);
        deviceId = blankToNull(deviceId);
    }

    /**
     * Helper Method: Trimmed value or null
     * @param value: String value
     * @return String trimmed, null when blank
     */
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /**
     * Checks that the fields fit the binding
     * @return String what is wrong, null if valid
     */
    public String problem() {
        if (binding == null) {
            return "binding missing";
        }
        if (entryName == null || !KEY.matcher(entryName).matches()) {
            return "invalid entry name";
        }
        if (shareKey != null && !KEY.matcher(shareKey).matches()) {
            return "invalid share key";
        }
        return switch (binding) {
            case GAME -> owningGameUUID == null ? "owning game missing" : shareKey != null ? "GAME has no share key" : null;
            case GROUP -> owningGameUUID == null ? "owning game missing" : shareKey == null ? "share key missing" : null;
            case GLOBAL -> owningGameUUID != null ? "GLOBAL has no game" : shareKey == null ? "share key missing" : null;
        };
    }

    /**
     * Key stored with every version to find all versions of the archive
     * @return String key of the slot
     */
    public String key() {
        return binding + "|" + (owningGameUUID != null ? owningGameUUID : "") + "|" + (shareKey != null ? shareKey : "")
                + "|" + entryName + "|" + (deviceId != null ? deviceId : "");
    }
}
