package org.fream.features.savegamesynchro.entry;

/**
 * One place on the player machine synchronised with the cloud, defined at a game or in an execution plan
 * Client resolves the placeholders of path, backend only checks that each placeholder is known
 * @param name: String fixed name like saves or config, entries matched by name, never by position
 * @param path: String path starting with a placeholder
 * @param kind: SaveEntryKind folder or single file, default DIRECTORY
 * @param binding: SaveBinding who shares the archive, default GAME
 * @param shareKey: String sharing group, optional for GROUP, required for GLOBAL, ignored for GAME
 * @param perDevice: Boolean every device keeps its own archive, e.g. emulator settings with device bound controller IDs
 */
public record SaveEntry(
        String name,
        String path,
        SaveEntryKind kind,
        SaveBinding binding,
        String shareKey,
        Boolean perDevice
) {
    /**
     * Trims values and sets the defaults
     */
    public SaveEntry {
        name = name == null ? null : name.trim();
        path = path == null ? null : path.trim();
        if (kind == null) {
            kind = SaveEntryKind.DIRECTORY;
        }
        if (binding == null) {
            binding = SaveBinding.GAME;
        }
        shareKey = shareKey == null || shareKey.isBlank() || binding == SaveBinding.GAME ? null : shareKey.trim();
        if (perDevice == null) {
            perDevice = false;
        }
    }
}
