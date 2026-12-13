package org.fream.api.game;

import org.apache.commons.text.similarity.LevenshteinDistance;

import java.util.Locale;

/**
 * How well a found title matches the searched one, used by the scan for best match and minimum confidence
 */
public final class TitleSimilarity {

    private TitleSimilarity() {
    }

    /**
     * Levenshtein similarity in percent, case ignored, null counts as empty
     * @param first: String title
     * @param second: String title
     * @return int 100 same text, 0 nothing in common, two empty texts 100
     */
    public static int percent(String first, String second) {
        String a = first == null ? "" : first.toLowerCase(Locale.ROOT);
        String b = second == null ? "" : second.toLowerCase(Locale.ROOT);
        int maxLength = Math.max(a.length(), b.length());
        if (maxLength == 0) {
            return 100;
        }
        int distance = LevenshteinDistance.getDefaultInstance().apply(a, b);
        return (int) Math.round((1.0 - (double) distance / maxLength) * 100);
    }
}
