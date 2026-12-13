package org.fream.gamemanagement.database.genre;

import java.util.UUID;

/**
 * Interface of Game Genre
 */
public interface Genre {
    /**
     * Get UUID of the Genre Entity
     * @return UUID of the Genre
     */
    UUID getId();

    /**
     * Get Name of the Genre, the actual genre
     * @return Name as String
     */
    String getName();
}