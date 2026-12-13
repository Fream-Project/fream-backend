package org.fream.api.game;

import com.google.protobuf.Timestamp;
import org.junit.jupiter.api.Test;
import proto.*;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of ProviderGame
 */
class ProviderGameTest {

    /**
     * Provider game data is never null and leaves out blank media
     */
    @Test
    void providerGameDataIsNeverNullAndLeavesOutBlankMedia() {
        ProviderGameData game = new ProviderGameData("IGDB", "1", null, null, -5, null, Optional.of(" "),
                null, List.of("a", " ", ""), null, null, null);

        assertEquals("", game.title());
        assertEquals("", game.description());
        assertEquals(0, game.releaseYear());
        assertTrue(game.rating().isEmpty());
        assertTrue(game.coverId().isEmpty());
        assertEquals(List.of(), game.artworkIds());
        assertEquals(List.of("a"), game.logoIds());
        assertEquals(Set.of(), game.genreNames());
    }

    /**
     * Rating zero counts as none
     */
    @Test
    void ratingZeroCountsAsNone() {
        ProviderGameData game = new ProviderGameData("Steam", "2", "T", "", 2020, Optional.of(0.0), Optional.empty(),
                List.of(), List.of(), List.of(), List.of(), Set.of());
        assertTrue(game.rating().isEmpty());
    }

    /**
     * IGDB game is mapped with all media
     */
    @Test
    void igdbGameIsMappedWithAllMedia() {
        long release = LocalDate.of(2017, 4, 28).atStartOfDay().toEpochSecond(ZoneOffset.UTC);
        Game igdb = Game.newBuilder()
                .setId(26758)
                .setName("Kart Racer 8 Deluxe")
                .setSummary("Racing")
                .setTotalRating(87.5)
                .setFirstReleaseDate(Timestamp.newBuilder().setSeconds(release))
                .setCover(Cover.newBuilder().setImageId("cover1"))
                .addArtworks(Artwork.newBuilder().setImageId("art1"))
                .addArtworks(Artwork.newBuilder().setImageId(""))
                .addScreenshots(Screenshot.newBuilder().setImageId("shot1"))
                .addVideos(GameVideo.newBuilder().setVideoId("yt1"))
                .addGenres(Genre.newBuilder().setName("Racing"))
                .build();

        ProviderGame game = new IgdbGameApiProvider(null).toProviderGame(igdb);

        assertEquals("IGDB", game.providerName());
        assertEquals("26758", game.providerGameId());
        assertEquals("Kart Racer 8 Deluxe", game.title());
        assertEquals("Racing", game.description());
        assertEquals(2017, game.releaseYear());
        assertEquals(Optional.of(87.5), game.rating());
        assertEquals(Optional.of("cover1"), game.coverId());
        assertEquals(List.of("art1"), game.artworkIds());
        assertEquals(List.of("art1"), game.logoIds(), "IGDB offers its artworks as logos");
        assertEquals(List.of("shot1"), game.screenshotIds());
        assertEquals(List.of("yt1"), game.trailerIds());
        assertEquals(Set.of("Racing"), game.genreNames());
    }

    /**
     * IGDB falls back to the user rating and has no cover without one
     */
    @Test
    void igdbFallsBackToTheUserRatingAndHasNoCoverWithoutOne() {
        ProviderGame game = new IgdbGameApiProvider(null).toProviderGame(
                Game.newBuilder().setId(1).setName("X").setRating(70).build());
        assertEquals(Optional.of(70.0), game.rating());
        assertTrue(game.coverId().isEmpty());
        assertEquals(0, game.releaseYear());
    }
}
