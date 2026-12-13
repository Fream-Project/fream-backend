package org.fream.user;

import jakarta.annotation.Nullable;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Entity representing a game owned by a user
 */
@Entity
@Table(name = "owning_game")
@Getter
public class OwningGameEntity implements OwningGame {

    /**
     * Primary key of the entity
     * UUID
     */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /**
     * UUID of the user who owns the game
     */
    @Setter
    private UUID userUUID;

    /**
     * UUID of the game
     */
    @Setter
    private UUID gameUUID;

    /**
     * Total playtime in minutes
     */
    @Setter
    private double playtimeMinutes;

    /**
     * Timestamp of the last time the game was played
     */
    @Setter
    @Nullable
    private LocalDateTime lastPlayed;

    /**
     * Timestamp of when the game was bought
     */
    private LocalDateTime boughtDateTime;

    /**
     * Constructor for the OwningGame entity
     */
    public OwningGameEntity() {
        // Init Playtime
        playtimeMinutes = 0;
        // Init LastPlayed
        lastPlayed = null;
        // Init BoughtDateTime to current time
        boughtDateTime = LocalDateTime.now();
    }
}