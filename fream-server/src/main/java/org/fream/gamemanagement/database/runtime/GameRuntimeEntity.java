package org.fream.gamemanagement.database.runtime;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * JPA Entity representing an available runtime, emulator, or firmware managed by the Fream server
 */
@Entity
@Table(name = "game_runtime")
@Getter
@Setter
@NoArgsConstructor
public class GameRuntimeEntity implements GameRuntime {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Column(name = "version_tag", nullable = false)
    private String versionTag;

    @Column(nullable = false)
    private String category;

    @Column(nullable = false)
    private boolean installed = false;

    @Column(name = "media_uuid")
    private UUID mediaUUID;

    @Column(name = "archive_filename")
    private String archiveFilename;

    @Column(name = "size_bytes")
    private long sizeBytes = 0;

    /**
     * Constructor for creating a new game runtime entry
     * @param name Display name, e.g. "GE-Proton"
     * @param versionTag Version identifier, e.g. "GE-Proton9-1"
     * @param category Category name, e.g. "Proton"
     */
    public GameRuntimeEntity(String name, String versionTag, String category) {
        this.name = name;
        this.versionTag = versionTag;
        this.category = category;
        this.installed = false;
    }
}