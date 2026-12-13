package org.fream.gamemanagement.database.genre;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Genre Service Interface
 */
public interface GenreServiceInterface {
    /**
     * Find Genre by Name
     * @param name: String of the targeted Genre
     * @return Optional Genre Object, empty -> no Genre found
     */
    Optional<? extends Genre> findByName(String name);

    /**
     * Find all Genre
     * @return List with all Genres
     */
    List<? extends Genre> findAll();

    /**
     * find Genres by List of UUIDs
     * @param uuids: List<UUID> List of targeted UUIDs
     * @return List with found Genres
     */
    List<? extends Genre> findByUUIDs(List<UUID> uuids);

    /**
     * Find Generes Names by List of UUIDs
     * @param uuids: List<UUID> List of targeted UUIDs
     * @return List with found Genre Strings
     */
    List<String> findNamesByUUIDs(List<UUID> uuids);

    /**
     * Create Genre by Name
     * @param name: Name of the new Genre
     * @return created GenreEntity
     */
    Genre createGenre(String name);

    /**
     * Save Genre Object to DB
     * @param genre: Genre Entity to be saved
     */
    void save(Genre genre);
}