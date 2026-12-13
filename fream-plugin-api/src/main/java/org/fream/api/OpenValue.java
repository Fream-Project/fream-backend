package org.fream.api;

import com.fasterxml.jackson.annotation.JsonValue;

import java.util.*;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Base of value types plugins can extend, like categories or message types
 * Core values are UPPER_CASE constants, plugins add plugin.<plugin id>.<name>
 * One instance per name, so == works like with an enum, JSON and database store the name
 */
public abstract class OpenValue implements Comparable<OpenValue> {

    /**
     * Pattern of core names
     */
    public static final Pattern CORE = Pattern.compile("[A-Z][A-Z0-9_]{0,63}");
    /**
     * Pattern of plugin names, plugin.<id>.<name> or plugin.<id> where the type allows it
     */
    public static final Pattern PLUGIN = Pattern.compile("plugin\\.[a-z0-9][a-z0-9-]{1,39}(\\.[a-z0-9][a-z0-9_-]{0,39})?");

    private final String name;
    private final boolean core;

    protected OpenValue(String name, boolean core) {
        this.name = name;
        this.core = core;
    }

    /**
     * Name of the value, what is stored and sent
     * @return String name
     */
    @JsonValue
    public final String name() {
        return name;
    }

    /**
     * Core or plugin value
     * @return true for core constants, false for plugin values
     */
    public final boolean isCore() {
        return core;
    }

    /**
     * Plugin the value belongs to
     * @return Optional plugin id, empty for core values
     */
    public final Optional<String> pluginId() {
        if (core) return Optional.empty();
        String rest = name.substring("plugin.".length());
        int dot = rest.indexOf('.');
        return Optional.of(dot < 0 ? rest : rest.substring(0, dot));
    }

    /**
     * Name of the value
     * @return String name
     */
    @Override
    public final String toString() {
        return name;
    }

    /**
     * Orders by name, equals and hashCode stay identity
     * @param other: OpenValue to compare
     * @return int compare result of the names
     */
    @Override
    public final int compareTo(OpenValue other) {
        return name.compareTo(other.name);
    }

    /**
     * Holds the instances of one value type
     */
    protected static final class Registry<T extends OpenValue> {

        private final String typeName;
        private final boolean pluginNeedsName;
        private final Function<String, T> pluginFactory;
        private final Map<String, T> values = new LinkedHashMap<>();

        /**
         * Registry of one value type
         * @param typeName: String name for error messages
         * @param pluginNeedsName: boolean true if plugin values need plugin.<id>.<name>, false allows plugin.<id> alone
         * @param pluginFactory: Function creating a plugin value by name
         */
        public Registry(String typeName, boolean pluginNeedsName, Function<String, T> pluginFactory) {
            this.typeName = typeName;
            this.pluginNeedsName = pluginNeedsName;
            this.pluginFactory = pluginFactory;
        }

        /**
         * Registers a core constant
         * @param value: T core value
         * @return T the same value
         * @throws IllegalStateException invalid or duplicate name
         */
        public synchronized T core(T value) {
            if (!CORE.matcher(value.name()).matches() || values.containsKey(value.name())) {
                throw new IllegalStateException("Invalid or duplicate core " + typeName + ": " + value.name());
            }
            values.put(value.name(), value);
            return value;
        }

        /**
         * Value of a name, plugin values created on first use
         * @param name: String core or plugin name
         * @return T instance of the name
         * @throws IllegalArgumentException unknown core name or no plugin form
         */
        public synchronized T of(String name) {
            if (name == null) {
                throw new IllegalArgumentException(typeName + " is missing");
            }
            T known = values.get(name);
            if (known != null) {
                return known;
            }
            boolean plugin = PLUGIN.matcher(name).matches() && (!pluginNeedsName || name.chars().filter(c -> c == '.').count() == 2);
            if (!plugin) {
                throw new IllegalArgumentException("Unknown " + typeName + " '" + name + "' (plugins use plugin.<id>"
                        + (pluginNeedsName ? ".<name>" : "[.<name>]") + ")");
            }
            T created = pluginFactory.apply(name);
            values.put(name, created);
            return created;
        }

        /**
         * All values of the type
         * @return List of core values in declaration order, then plugin values in order of first use
         */
        public synchronized List<T> values() {
            return new ArrayList<>(values.values());
        }
    }
}
