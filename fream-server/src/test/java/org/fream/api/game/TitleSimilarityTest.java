package org.fream.api.game;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of TitleSimilarity
 */
class TitleSimilarityTest {

    /**
     * Percent
     * @param a: String first title
     * @param b: String second title
     * @param expected: int similarity in percent
     */
    @ParameterizedTest
    @CsvSource({
            "Stray, Stray, 100",
            // folder names are often lower case
            "stray, STRAY, 100",
            "abc, xyz, 0",
            "Stray, Strax, 80",
            "'', '', 100",
    })
    void percent(String a, String b, int expected) {
        assertEquals(expected, TitleSimilarity.percent(a, b));
    }

    /**
     * Null counts as empty text
     */
    @Test
    void nullCountsAsEmptyText() {
        assertEquals(100, TitleSimilarity.percent(null, null));
        assertEquals(100, TitleSimilarity.percent(null, ""));
        assertEquals(0, TitleSimilarity.percent(null, "Stray"));
        assertEquals(0, TitleSimilarity.percent("Stray", null));
    }

    /**
     * Symmetric and in range
     */
    @Test
    void symmetricAndInRange() {
        String[] titles = {"Kart Racer 8 Deluxe", "Kart Racer 8", "SpeedRunners", "Lethal League Blaze", "x", "ÄÖÜ ß 日本"};
        for (String a : titles) {
            for (String b : titles) {
                int p = TitleSimilarity.percent(a, b);
                assertEquals(p, TitleSimilarity.percent(b, a), a + " / " + b);
                assertTrue(p >= 0 && p <= 100, a + " / " + b + " = " + p);
            }
        }
    }

    /**
     * More similar titles score higher
     */
    @Test
    void moreSimilarTitlesScoreHigher() {
        assertTrue(TitleSimilarity.percent("Kart Racer 8 Deluxe", "Kart Racer 8")
                > TitleSimilarity.percent("Kart Racer 8 Deluxe", "Kart Party Superstars"));
    }

    /**
     * Long texts work
     */
    @Test
    void longTextsWork() {
        String a = "a".repeat(5000);
        assertEquals(100, TitleSimilarity.percent(a, a));
        assertEquals(50, TitleSimilarity.percent(a, "a".repeat(2500)));
    }
}
