package org.fream.api.game;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Immutable ProviderGame as the providers build it
 * Lists and sets copied and never null, blank media identifiers left out
 */
public record ProviderGameData(
        String providerName,
        String providerGameId,
        String title,
        String description,
        int releaseYear,
        Optional<Double> rating,
        Optional<String> coverId,
        List<String> artworkIds,
        List<String> logoIds,
        List<String> screenshotIds,
        List<String> trailerIds,
        Set<String> genreNames
) implements ProviderGame {

    /**
     * Cleans the values, null becomes empty
     */
    public ProviderGameData {
        title = title == null ? "" : title;
        description = description == null ? "" : description;
        releaseYear = Math.max(releaseYear, 0);
        rating = rating == null ? Optional.empty() : rating.filter(value -> value > 0);
        coverId = coverId == null ? Optional.empty() : coverId.filter(id -> !id.isBlank());
        artworkIds = cleaned(artworkIds);
        logoIds = cleaned(logoIds);
        screenshotIds = cleaned(screenshotIds);
        trailerIds = cleaned(trailerIds);
        genreNames = genreNames == null ? Set.of() : Set.copyOf(genreNames.stream().filter(n -> n != null && !n.isBlank()).toList());
    }

    /**
     * Helper Method: Media identifiers without blank ones
     * @param ids: List of identifiers, may be null
     * @return List without null and blank entries
     */
    private static List<String> cleaned(List<String> ids) {
        return ids == null ? List.of() : ids.stream().filter(id -> id != null && !id.isBlank()).toList();
    }
}
