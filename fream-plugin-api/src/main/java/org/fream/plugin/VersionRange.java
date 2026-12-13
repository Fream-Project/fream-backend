package org.fream.plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Version requirement, comparisons joined by blanks, all must hold, e.g. >=0.7.0 <1.0.0
 * Operators >=, >, <=, <, =, bare version means =
 * Empty, blank or * means any version, pre releases compared as semver orders them
 */
public final class VersionRange {

    private static final Pattern PART = Pattern.compile("(>=|<=|>|<|=)?\\s*(\\S+)");

    /**
     * One comparison of the range
     * @param operator: String >=, >, <=, < or =
     * @param version: SemVer to compare with
     */
    private record Comparison(String operator, SemVer version) {
        /**
         * Version meets the comparison
         * @param v: SemVer to check
         * @return true if it holds
         */
        boolean test(SemVer v) {
            int c = v.compareTo(version);
            return switch (operator) {
                case ">=" -> c >= 0;
                case ">" -> c > 0;
                case "<=" -> c <= 0;
                case "<" -> c < 0;
                default -> c == 0;
            };
        }

        /**
         * Comparison as text
         * @return String operator and version
         */
        @Override
        public String toString() {
            return operator + version;
        }
    }

    private final List<Comparison> comparisons;
    private final String text;

    private VersionRange(List<Comparison> comparisons, String text) {
        this.comparisons = List.copyOf(comparisons);
        this.text = text;
    }

    /**
     * Range for any version
     * @return VersionRange *
     */
    public static VersionRange any() {
        return new VersionRange(List.of(), "*");
    }

    /**
     * Parses a requirement
     * @param text: String requirement, empty or * for any
     * @return VersionRange parsed
     * @throws IllegalArgumentException unknown operator, invalid version or a range no version can meet, e.g. >=2.0.0 <1.0.0
     */
    public static VersionRange parse(String text) {
        if (text == null || text.isBlank() || text.trim().equals("*")) {
            return any();
        }
        // operator with or without blank before the version
        String normalized = text.trim().replaceAll("(>=|<=|>|<|=)\\s+(?=\\d)", "$1");
        List<Comparison> parts = new ArrayList<>();
        for (String token : normalized.split("\\s+")) {
            Matcher m = PART.matcher(token);
            if (!m.matches() || m.group(2).matches("[<>=].*")) {
                throw new IllegalArgumentException("Invalid version requirement '" + token + "' in '" + text + "'");
            }
            parts.add(new Comparison(m.group(1) == null ? "=" : m.group(1), SemVer.parse(m.group(2))));
        }
        VersionRange range = new VersionRange(parts, text.trim());
        if (range.isEmpty()) {
            throw new IllegalArgumentException("No version can meet '" + text + "'");
        }
        return range;
    }

    /**
     * Version meets all comparisons
     * @param version: SemVer to check
     * @return true if it matches
     */
    public boolean matches(SemVer version) {
        return comparisons.stream().allMatch(c -> c.test(version));
    }

    /**
     * Version text meets all comparisons
     * @param version: String version
     * @return true if it matches
     */
    public boolean matches(String version) {
        return matches(SemVer.parse(version));
    }

    /**
     * Range without comparisons
     * @return true for any version
     */
    public boolean isAny() {
        return comparisons.isEmpty();
    }

    /**
     * Helper Method: No version at all can meet the range, checked on the bounds
     * @return true if empty
     */
    private boolean isEmpty() {
        SemVer low = null;
        boolean lowInclusive = true;
        SemVer high = null;
        boolean highInclusive = true;
        for (Comparison c : comparisons) {
            switch (c.operator()) {
                case ">=", ">" -> {
                    boolean inclusive = c.operator().equals(">=");
                    int cmp = low == null ? 1 : c.version().compareTo(low);
                    if (cmp > 0 || (cmp == 0 && !inclusive)) {
                        low = c.version();
                        lowInclusive = inclusive;
                    }
                }
                case "<=", "<" -> {
                    boolean inclusive = c.operator().equals("<=");
                    int cmp = high == null ? -1 : c.version().compareTo(high);
                    if (cmp < 0 || (cmp == 0 && !inclusive)) {
                        high = c.version();
                        highInclusive = inclusive;
                    }
                }
                default -> {
                    // = means every other comparison must accept exactly this version
                    SemVer exact = c.version();
                    return !comparisons.stream().allMatch(other -> other.test(exact));
                }
            }
        }
        if (low == null || high == null) {
            return false;
        }
        int cmp = low.compareTo(high);
        return cmp > 0 || (cmp == 0 && !(lowInclusive && highInclusive));
    }

    /**
     * Range as entered
     * @return String text
     */
    @Override
    public String toString() {
        return text;
    }
}
