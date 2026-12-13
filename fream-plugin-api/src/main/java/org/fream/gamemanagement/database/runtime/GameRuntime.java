package org.fream.gamemanagement.database.runtime;

import java.util.UUID;

/**
 * Interface representing a specific downloaded/installed game runtime, emulator, or firmware package
 */
public interface GameRuntime {
    /**
     * Unique identifier of the game runtime
     * @return UUID of the runtime
     */
    UUID getId();

    /**
     * Name of the runtime, e.g. "GE-Proton"
     * @return Display name string
     */
    String getName();

    /**
     * Specific version tag, e.g. "GE-Proton9-1"
     * @return Version tag string
     */
    String getVersionTag();

    /**
     * Target category or type, e.g. "Proton", "Luxtorpeda", "Emulator"
     * @return Category name string
     */
    String getCategory();

    /**
     * Indicates whether this runtime package is fully downloaded on the Fream server
     * @return true if installed on server, false otherwise
     */
    boolean isInstalled();

    /**
     * Reference UUID to the stored archive file in Fream's MediaManagement system
     * @return UUID of the media asset, or null if not yet downloaded
     */
    UUID getMediaUUID();

    /**
     * Original archive filename, e.g. "GE-Proton9-1.tar.gz"
     * @return Filename string
     */
    String getArchiveFilename();

    /**
     * Size of the archive in bytes
     * @return Archive file size
     */
    long getSizeBytes();
}