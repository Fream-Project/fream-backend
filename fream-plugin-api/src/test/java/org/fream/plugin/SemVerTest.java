package org.fream.plugin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of SemVer parsing and order
 */
class SemVerTest {

    /**
     * Valid versions parse
     * @param text: String version
     */
    @ParameterizedTest
    @ValueSource(strings = {"0.0.0", "0.7.0", "1.2.3", "10.20.30", "1.0.0-alpha", "1.0.0-alpha.1", "1.0.0-0.3.7",
            "1.0.0-x.7.z.92", "1.0.0+20130313144700", "1.0.0-beta+exp.sha.5114f85", " 1.2.3 ",
            "9223372036854775807.0.0"})
    void validVersions(String text) {
        assertEquals(text.trim(), SemVer.parse(text).toString());
    }

    /**
     * Invalid versions are refused
     * @param text: String version
     */
    @ParameterizedTest
    @ValueSource(strings = {"", " ", "1", "1.0", "1.0.0.0", "v1.0.0", "01.0.0", "1.01.0", "1.0.01", "1.0.0-",
            "1.0.0-01", "1.0.0+", "1.0.0-alpha..1", "-1.0.0", "a.b.c", "1.0.0 beta", "1.0.0-ä",
            "99999999999999999999.0.0", ">=1.0.0"})
    void invalidVersions(String text) {
        assertThrows(IllegalArgumentException.class, () -> SemVer.parse(text));
    }

    /**
     * Null is refused
     */
    @Test
    void nullIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> SemVer.parse(null));
        assertThrows(IllegalArgumentException.class, () -> SemVer.of(-1, 0, 0));
    }

    /**
     * Order follows semver.org
     */
    @Test
    void orderFollowsSemverDotOrg() {
        // example order from semver.org point 11
        List<String> expected = List.of("1.0.0-alpha", "1.0.0-alpha.1", "1.0.0-alpha.beta", "1.0.0-beta",
                "1.0.0-beta.2", "1.0.0-beta.11", "1.0.0-rc.1", "1.0.0", "1.0.1", "1.1.0", "2.0.0", "10.0.0");
        List<SemVer> shuffled = new ArrayList<>(expected.stream().map(SemVer::parse).toList());
        Collections.shuffle(shuffled, new java.util.Random(42));
        Collections.sort(shuffled);
        assertEquals(expected, shuffled.stream().map(SemVer::toString).toList());
    }

    /**
     * Numbers compare as numbers, not text
     */
    @Test
    void numericComparisonNotText() {
        assertTrue(SemVer.parse("0.10.0").compareTo(SemVer.parse("0.9.0")) > 0);
        assertTrue(SemVer.parse("1.0.0-rc.10").compareTo(SemVer.parse("1.0.0-rc.9")) > 0);
    }

    /**
     * Build metadata ignored for equality
     */
    @Test
    void buildMetadataIsIgnoredForEquality() {
        assertEquals(SemVer.parse("1.0.0+a"), SemVer.parse("1.0.0+b"));
        assertEquals(SemVer.parse("1.0.0+a").hashCode(), SemVer.parse("1.0.0").hashCode());
        assertNotEquals(SemVer.parse("1.0.0-a"), SemVer.parse("1.0.0"));
        assertFalse(SemVer.parse("1.0.0").isPreRelease());
        assertTrue(SemVer.parse("1.0.0-a").isPreRelease());
    }
}
