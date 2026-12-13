package org.fream.gamemanagement.database.game;

import org.fream.api.game.GameProviderIdentifier;
import org.fream.features.savegamesynchro.entry.SaveEntry;
import org.fream.gamemanagement.database.library.LibraryEntity;
import org.fream.social.comment.CommentableObject;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/**
 * Game stored in the database
 */
@Entity
@Table(name = "game")
@Getter
@Setter
@NoArgsConstructor
@Slf4j
public class GameEntity extends CommentableObject implements Game {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private String title;
    private Boolean identified = false;

    @ElementCollection
    @CollectionTable(name = "game_provider_identifiers", joinColumns = @JoinColumn(name = "game_id"))
    private Set<GameProviderIdentifier> providerIdentifiers = new HashSet<>();

    @Column(columnDefinition = "TEXT")
    private String description;

    private int releaseYear;
    private Double rating;

    @ManyToOne
    @JoinColumn(name = "library_id")
    private LibraryEntity library;

    private String folderName;

    /**
     * Save entries of the game, see {@link SaveEntry}, bindings GAME and GROUP only
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "save_entries")
    private List<SaveEntry> saveEntries = new ArrayList<>();

    @Override
    public List<SaveEntry> getSaveEntries() {
        return saveEntries != null ? saveEntries : new ArrayList<>();
    }

    private String execPath;

    @Column(name = "platform_id")
    private UUID platformId;

    private String executableType;

    @ElementCollection
    @CollectionTable(name = "game_executer_ids", joinColumns = @JoinColumn(name = "game_id"))
    @Column(name = "executor_uuid")
    private Set<UUID> gameExecuterUUIDs = new HashSet<>();

    @ElementCollection
    @CollectionTable(name = "game_genre_ids", joinColumns = @JoinColumn(name = "game_id"))
    @Column(name = "genre_uuid")
    private Set<UUID> genresUUID = new HashSet<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "game_tag_ids", joinColumns = @JoinColumn(name = "game_id"))
    @Column(name = "tag_id")
    private Set<UUID> tagIds = new HashSet<>();

    @Override
    public UUID getLibraryId() {
        return library == null ? null : library.getId();
    }

    @Column(name = "cover_media_id")
    private UUID coverMediaId;

    @Column(name = "banner_media_id")
    private UUID bannerMediaId;

    @Column(name = "logo_media_id")
    private UUID logoMediaId;

    @ElementCollection
    @CollectionTable(name = "game_screenshot_media_ids", joinColumns = @JoinColumn(name = "game_id"))
    @Column(name = "media_uuid")
    private Set<UUID> screenshotMediaIds = new HashSet<>();

    @ElementCollection
    @CollectionTable(name = "game_trailer_media_ids", joinColumns = @JoinColumn(name = "game_id"))
    @Column(name = "media_uuid")
    private Set<UUID> trailerMediaIds = new HashSet<>();

    /**
     * Create GameEntity Object
     * @param library: Library of the Game
     * @param folderName: Folder Name of the Game inside the Library
     * @param metadata: Metadata of the Game as GameMetadata Record
     * @return Created GameEntity Object
     */
    public static GameEntity create(LibraryEntity library, String folderName, GameMetadata metadata) {
        // Create new Entity Object
        GameEntity entity = new GameEntity();
        // Set Library
        entity.setLibrary(library);
        // Set Folder Name
        entity.setFolderName(folderName);
        // Set Metadata
        entity.applyMetadata(metadata);

        // Return created Entity Object
        return entity;
    }

    /**
     * Sets or resets Game Metadata
     * @param metadata Metadata of the Game
     */
    public void applyMetadata(GameMetadata metadata) {
        // Check if Metadata is present
        if (metadata == null) return;

        // Set Title
        this.title = metadata.title();
        // Set Description of the Game
        this.description = metadata.description();
        // Set Release Year
        this.releaseYear = metadata.releaseYear();
        // Set Rating
        this.rating = metadata.rating();

        // Set the Provider Identifiers
        if (metadata.providerIdentifiers() != null) {
            this.providerIdentifiers = new HashSet<>(metadata.providerIdentifiers());
        }

        // Set Cover Media ID
        this.coverMediaId = metadata.coverMediaId();

        // Set Banner Media ID
        this.bannerMediaId = metadata.bannerMediaId();

        // Set Logo Media ID
        this.logoMediaId = metadata.logoMediaId();

        // Set Metadata Genre ID
        if (metadata.genreUuids() != null) {
            this.genresUUID = new HashSet<>(metadata.genreUuids());
        }

        // Set Screenshot Media ID
        if (metadata.screenshotMediaIds() != null) {
            this.screenshotMediaIds = new HashSet<>(metadata.screenshotMediaIds());
        }

        // Set Trailer Media ID
        if (metadata.trailerMediaIds() != null) {
            this.trailerMediaIds = new HashSet<>(metadata.trailerMediaIds());
        }

        // Set Identified as true if Provider Identifiers isn't empty
        this.identified = !this.providerIdentifiers.isEmpty();
    }

    @Override
    public Boolean isIdentified() {
        return this.identified;
    }

    @Override
    public String getMntPath() {
        if (this.library == null || this.library.getFolderPath() == null) return "";
        return new File(this.library.getFolderPath(), this.folderName).getPath();
    }

    @Override
    public String getCommentableType() {
        return "GAME";
    }

    @Override
    public float getSize() {
        // Folder Empty -> OMB
        if (getMntPath().isEmpty()) {
            log.warn("[Game] GameFolder MountPath not found. Game UUID: {}", this.getId());
            return 0.0f;
        }
        Path path = Path.of(getMntPath());
        if (!Files.exists(path)) {
            log.warn("[Game] GameFolder is empty: {}", this.getMntPath());
            return 0.0f;
        }

        try (Stream<Path> stream = Files.walk(path)) {
            // Calculate Total Bytes of every File inside the folder recursively
            long totalBytes = stream
                    .filter(Files::isRegularFile)
                    // all Sizes in One Stream
                    .mapToLong(p -> {
                        try {
                            return Files.size(p);
                        } catch (IOException e) {
                            return 0L;
                        }
                    })
                    // Summate all together
                    .sum();
            // Return Total Bytes as MebiByte
            return totalBytes / (1024f * 1024f);
        } catch (IOException e) {
            log.warn("Error determining file size for path: {}", getMntPath(), e);
            return 0.0f;
        }
    }
}