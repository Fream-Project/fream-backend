package org.fream.plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Semantic version MAJOR.MINOR.PATCH[-PRERELEASE][+BUILD] after semver.org 2.0.0
 * Build metadata kept but ignored for order and equality, pre release lower than its release
 */
public final class SemVer implements Comparable<SemVer> {

    private static final Pattern FORMAT = Pattern.compile(
            "(0|[1-9]\\d*)\\.(0|[1-9]\\d*)\\.(0|[1-9]\\d*)"
                    + "(?:-((?:0|[1-9]\\d*|\\d*[A-Za-z-][0-9A-Za-z-]*)(?:\\.(?:0|[1-9]\\d*|\\d*[A-Za-z-][0-9A-Za-z-]*))*))?"
                    + "(?:\\+([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?");

    private final long major;
    private final long minor;
    private final long patch;
    private final List<String> preRelease;
    private final String build;

    private SemVer(long major, long minor, long patch, List<String> preRelease, String build) {
        this.major = major;
        this.minor = minor;
        this.patch = patch;
        this.preRelease = List.copyOf(preRelease);
        this.build = build;
    }

    /**
     * Parses a version, surrounding blanks ignored
     * @param text: String version
     * @return SemVer parsed
     * @throws IllegalArgumentException no semantic version, also 1.0, v1.0.0 or leading zeros
     */
    public static SemVer parse(String text) {
        if (text == null) {
            throw new IllegalArgumentException("Version is missing");
        }
        Matcher m = FORMAT.matcher(text.trim());
        if (!m.matches()) {
            throw new IllegalArgumentException("Not a semantic version (MAJOR.MINOR.PATCH): '" + text + "'");
        }
        try {
            List<String> pre = m.group(4) == null ? List.of() : List.of(m.group(4).split("\\."));
            return new SemVer(Long.parseLong(m.group(1)), Long.parseLong(m.group(2)), Long.parseLong(m.group(3)),
                    pre, m.group(5));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Version number too large: '" + text + "'");
        }
    }

    /**
     * Release version from numbers
     * @param major: long major
     * @param minor: long minor
     * @param patch: long patch
     * @return SemVer without pre release
     * @throws IllegalArgumentException negative number
     */
    public static SemVer of(long major, long minor, long patch) {
        if (major < 0 || minor < 0 || patch < 0) {
            throw new IllegalArgumentException("Negative version number");
        }
        return new SemVer(major, minor, patch, new ArrayList<>(), null);
    }

    /**
     * Major number
     * @return long major
     */
    public long major() {
        return major;
    }

    /**
     * Minor number
     * @return long minor
     */
    public long minor() {
        return minor;
    }

    /**
     * Patch number
     * @return long patch
     */
    public long patch() {
        return patch;
    }

    /**
     * Has a pre release part
     * @return true for e.g. 1.0.0-beta
     */
    public boolean isPreRelease() {
        return !preRelease.isEmpty();
    }

    /**
     * Order after semver, build ignored
     * @param other: SemVer to compare
     * @return int compare result
     */
    @Override
    public int compareTo(SemVer other) {
        int c = Long.compare(major, other.major);
        if (c == 0) c = Long.compare(minor, other.minor);
        if (c == 0) c = Long.compare(patch, other.patch);
        if (c != 0) return c;
        // release ranks above its pre releases
        if (preRelease.isEmpty() || other.preRelease.isEmpty()) {
            return Boolean.compare(preRelease.isEmpty(), other.preRelease.isEmpty());
        }
        for (int i = 0; i < Math.min(preRelease.size(), other.preRelease.size()); i++) {
            String a = preRelease.get(i);
            String b = other.preRelease.get(i);
            boolean aNum = a.chars().allMatch(Character::isDigit);
            boolean bNum = b.chars().allMatch(Character::isDigit);
            int r;
            if (aNum && bNum) {
                r = a.length() != b.length() ? Integer.compare(a.length(), b.length()) : a.compareTo(b);
            } else if (aNum != bNum) {
                // numeric identifiers rank lower
                r = aNum ? -1 : 1;
            } else {
                r = a.compareTo(b);
            }
            if (r != 0) return r;
        }
        return Integer.compare(preRelease.size(), other.preRelease.size());
    }

    /**
     * Equal after compareTo, build ignored
     * @param o: Object to compare
     * @return true if same version
     */
    @Override
    public boolean equals(Object o) {
        return o instanceof SemVer other && compareTo(other) == 0;
    }

    /**
     * Hash without build
     * @return int hash
     */
    @Override
    public int hashCode() {
        return Objects.hash(major, minor, patch, preRelease);
    }

    /**
     * Version text
     * @return String with pre release and build
     */
    @Override
    public String toString() {
        return major + "." + minor + "." + patch
                + (preRelease.isEmpty() ? "" : "-" + String.join(".", preRelease))
                + (build == null ? "" : "+" + build);
    }
}
