package org.fream.plugin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of VersionRange
 */
class VersionRangeTest {

    /**
     * Range matches a version or not
     * @param range: String requirement
     * @param version: String version to check
     * @param expected: boolean expected result
     */
    @ParameterizedTest(name = "{0} matches {1}: {2}")
    @CsvSource(delimiter = '|', value = {
            ">=0.7.0 <1.0.0 | 0.7.0 | true",
            ">=0.7.0 <1.0.0 | 0.9.99 | true",
            ">=0.7.0 <1.0.0 | 1.0.0 | false",
            ">=0.7.0 <1.0.0 | 0.6.9 | false",
            ">=0.7.0 <1.0.0 | 1.0.0-rc.1 | true",      // pre-release of 1.0.0 is below 1.0.0
            ">=0.7.0 | 0.7.0-beta | false",
            ">0.7.0 | 0.7.0 | false",
            ">0.7.0 | 0.7.1 | true",
            "<=1.0.0 | 1.0.0 | true",
            "<=1.0.0 | 1.0.0+build.5 | true",
            "=0.7.0 | 0.7.0 | true",
            "0.7.0 | 0.7.1 | false",
            ">= 0.7.0  < 1.0.0 | 0.8.0 | true",          // blanks after operators
            "* | 99.0.0 | true",
    })
    void matches(String range, String version, boolean expected) {
        assertEquals(expected, VersionRange.parse(range).matches(version));
    }

    /**
     * Empty, blank and * mean any version
     */
    @Test
    void emptyMeansAnyVersion() {
        for (String any : new String[]{null, "", "   ", "*", " * "}) {
            VersionRange range = VersionRange.parse(any);
            assertTrue(range.isAny());
            assertTrue(range.matches("0.0.0-alpha"));
        }
    }

    /**
     * Unsupported or broken syntax is refused
     * @param text: String requirement
     */
    @ParameterizedTest
    @ValueSource(strings = {"~1.0.0", "^1.0.0", "=>1.0.0", ">=1.0", "1.x", ">=1.0.0 || <0.5.0", "> =1.0.0",
            ">=", "<", "latest", ">=1.0.0,<2.0.0", "!=1.0.0"})
    void unsupportedOrBrokenSyntaxIsRefused(String text) {
        assertThrows(IllegalArgumentException.class, () -> VersionRange.parse(text));
    }

    /**
     * Ranges no version can meet are refused
     * @param text: String requirement
     */
    @ParameterizedTest
    @ValueSource(strings = {">=2.0.0 <1.0.0", ">1.0.0 <1.0.0", ">=1.0.0 <1.0.0", "=1.0.0 =2.0.0", "=1.0.0 >1.0.0",
            ">1.0.0 <=1.0.0"})
    void rangesNoVersionCanMeetAreRefused(String text) {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> VersionRange.parse(text));
        assertTrue(e.getMessage().contains("No version can meet"), e.getMessage());
    }

    /**
     * Narrow but possible ranges are accepted
     */
    @Test
    void narrowButPossibleRangesAreAccepted() {
        assertTrue(VersionRange.parse(">=1.0.0 <=1.0.0").matches("1.0.0"));
        assertTrue(VersionRange.parse(">1.0.0 <1.0.1").matches("1.0.1-alpha"));
        assertTrue(VersionRange.parse("=1.0.0 >=0.5.0").matches("1.0.0"));
    }

    /**
     * Invalid version to check is refused
     */
    @Test
    void invalidVersionToCheckIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> VersionRange.parse(">=1.0.0").matches("unknown"));
    }
}
