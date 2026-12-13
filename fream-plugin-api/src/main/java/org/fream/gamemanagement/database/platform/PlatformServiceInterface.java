package org.fream.gamemanagement.database.platform;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Platforms of the server
 */
public interface PlatformServiceInterface {

    /**
     * Maximal length of a platform name
     */
    int MAX_NAME = 60;

    /**
     * Every platform
     * @return List sorted by name, case ignored
     */
    List<? extends Platform> findAll();

    /**
     * Platform by id
     * @param id: UUID of the platform
     * @return Optional platform
     */
    Optional<? extends Platform> findById(UUID id);

    /**
     * Creates a platform
     * @param name: String name of the platform
     * @return Platform created
     * @throws IllegalArgumentException name blank, too long or already used, case ignored
     */
    Platform create(String name);

    /**
     * Renames a platform
     * @param id: UUID of the platform
     * @param name: String new name
     * @return Platform renamed
     * @throws IllegalArgumentException unknown id or name blank, too long or already used
     */
    Platform rename(UUID id, String name);

    /**
     * Deletes a platform no game, library or executor uses
     * @param id: UUID of the platform
     * @throws PlatformInUseException still used
     * @throws IllegalArgumentException unknown id
     */
    void delete(UUID id);

    /**
     * Where a platform is used
     * @param id: UUID of the platform
     * @return PlatformUsage counts of games, libraries with it as default and executors suited for it
     */
    PlatformUsage usage(UUID id);

    /**
     * Usage counts of a platform
     * @param games: long number of games of the platform
     * @param libraries: long number of libraries using it as default platform
     * @param executors: long number of executors suited for it
     */
    record PlatformUsage(long games, long libraries, long executors) {
        /**
         * Platform used anywhere
         * @return true if any count is above 0
         */
        public boolean used() {
            return games + libraries + executors > 0;
        }
    }

    /**
     * Platform could not be deleted, still used
     */
    final class PlatformInUseException extends RuntimeException {
        private final transient PlatformUsage usage;

        public PlatformInUseException(PlatformUsage usage) {
            super("Platform is used by " + usage.games() + " games, " + usage.libraries() + " libraries and "
                    + usage.executors() + " executors");
            this.usage = usage;
        }

        /**
         * Usage that blocked the delete
         * @return PlatformUsage counts
         */
        public PlatformUsage usage() {
            return usage;
        }
    }
}
