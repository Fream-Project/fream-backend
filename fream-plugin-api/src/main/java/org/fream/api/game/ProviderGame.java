package org.fream.api.game;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Details of a game as a metadata provider delivers them, independent of its data format
 * Media are provider identifiers, buildMediaUrl turns them into URLs
 */
public interface ProviderGame {

    /**
     * Name of the provider that delivered the game
     * @return String as getProviderName
     */
    String providerName();

    /**
     * ID of the game at the provider
     * @return String provider id
     */
    String providerGameId();

    /**
     * Title of the game
     * @return String title, empty if unknown
     */
    String title();

    /**
     * Short description
     * @return String description, empty if the provider has none
     */
    String description();

    /**
     * Year of the first release
     * @return int year, 0 if unknown
     */
    int releaseYear();

    /**
     * Rating from 0 to 100
     * @return Optional rating, empty if the provider has none
     */
    Optional<Double> rating();

    /**
     * Cover of the game
     * @return Optional cover id, empty if the provider has none
     */
    Optional<String> coverId();

    /**
     * Artworks and wide images, first one becomes the banner
     * @return List of artwork ids
     */
    List<String> artworkIds();

    /**
     * Logos of the game
     * @return List of logo ids
     */
    List<String> logoIds();

    /**
     * Screenshots of the game
     * @return List of screenshot ids
     */
    List<String> screenshotIds();

    /**
     * Trailer videos of the game
     * @return List of trailer ids
     */
    List<String> trailerIds();

    /**
     * Genres of the game
     * @return Set of genre names
     */
    Set<String> genreNames();
}
