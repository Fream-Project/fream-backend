package org.fream.gamemanagement;

import org.fream.gamemanagement.database.game.Game;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * Takes a finished package with manifest.sha256 into a library and creates its game, identified by provider id, no scan guessing
 * Metadata loaded first, package moves only when everything is valid
 * Same file system renamed, else copied into a hidden library folder and renamed, no scan sees half a game
 * Scans and imports run one after the other, new game announced with CoreEvents.GameAdded
 */
public interface GameImportInterface {

    /**
     * Maximal length of a folder name
     */
    int MAX_FOLDER_NAME = 200;

    /**
     * What to import
     * @param packageDir: Path with the chunks and manifest.sha256, gone after a successful import
     * @param libraryId: UUID library to import into
     * @param folderName: String game folder in the library, no path, not hidden, unused
     * @param providerName: String metadata provider e.g. IGDB, null for the main game provider
     * @param externalId: String id of the game at the provider
     * @param execPath: String start file relative to the game folder, null when unknown
     * @param platformId: UUID platform of the game, null for the library default
     * @param executorIds: List of executors to link, first is the default, may be empty
     * @param verify: boolean check every checksum and archive before moving, slow for big games
     */
    record ImportRequest(Path packageDir, UUID libraryId, String folderName, String providerName, String externalId,
                         String execPath, UUID platformId, List<UUID> executorIds, boolean verify) {
        /**
         * Copies the executor list, null becomes empty
         */
        public ImportRequest {
            executorIds = executorIds == null ? List.of() : List.copyOf(executorIds);
        }
    }

    /**
     * Imports the package
     * @param request: ImportRequest what to import
     * @return Game created
     * @throws IllegalArgumentException unknown library, platform, executor or provider game, bad or taken folder name, no manifest
     * @throws GamePackerInterface.PackerException package failed the verify check
     * @throws IOException moving failed, the package stays where it was
     */
    Game importPackage(ImportRequest request) throws IOException, InterruptedException;

    /**
     * Takes a game out of its library, announced with CoreEvents.GameRemoved
     * Runs under the library lock like imports and scans
     * @param gameId: UUID of the game
     * @param deleteFiles: boolean delete its folder in the library too
     * @return false when there is no such game
     * @throws IOException deleting the folder failed, the entry is gone already
     */
    boolean removeGame(UUID gameId, boolean deleteFiles) throws IOException, InterruptedException;
}
