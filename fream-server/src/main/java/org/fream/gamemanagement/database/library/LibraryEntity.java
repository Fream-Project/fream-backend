package org.fream.gamemanagement.database.library;

import org.fream.gamemanagement.database.game.Game;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Game library stored in the database
 */
@Entity
@Table(name = "library")
@Getter
@Setter
public class LibraryEntity implements Library {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private String name;
    private String folderPath;

    @Column(name = "default_platform_id")
    private UUID defaultPlatformId;

    @ElementCollection
    @CollectionTable(name = "library_games", joinColumns = @JoinColumn(name = "library_id"))
    @Column(name = "game_uuid")
    private Set<UUID> gamesUUIDs = new HashSet<>();

    @ElementCollection
    @CollectionTable(name = "library_scanned_folders", joinColumns = @JoinColumn(name = "library_id"))
    private Set<ScannedFolder> scannedFolderNames = new HashSet<>();

    public LibraryEntity() { }

    public LibraryEntity(String name, String folderPath) throws FileNotFoundException {
        this.name = name;
        this.folderPath = folderPath;
        this.gamesUUIDs = new HashSet<>();
        this.scannedFolderNames = new HashSet<>();

        if (!new File(folderPath).exists()) {
            throw new FileNotFoundException(folderPath + " not found!");
        }
    }

    /**
     * Removes a game from the library
     * @param game: Game to remove, null ignored
     */
    public void deleteGameFromLibrary(Game game) {
        // Game Object Present?
        if (game != null) {
            gamesUUIDs.remove(game.getId());
            scannedFolderNames.removeIf(scannedFolder -> scannedFolder.folderName().equals(game.getFolderName()));
        } else {
            throw new NullPointerException("Game Object is Null!");
        }
    }
}