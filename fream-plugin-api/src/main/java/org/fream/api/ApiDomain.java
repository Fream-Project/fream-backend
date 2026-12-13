package org.fream.api;

import com.fasterxml.jackson.annotation.JsonCreator;

import java.util.List;

/**
 * Kind of an external API provider
 * Core values are constants, plugins use plugin.<id>.<name>
 */
public final class ApiDomain extends OpenValue {

    private static final Registry<ApiDomain> REGISTRY = new Registry<>("ApiDomain", true, name -> new ApiDomain(name, false));

    public static final ApiDomain GAME = REGISTRY.core(new ApiDomain("GAME", true));
    public static final ApiDomain GIF = REGISTRY.core(new ApiDomain("GIF", true));
    public static final ApiDomain RUNTIME = REGISTRY.core(new ApiDomain("RUNTIME", true));

    private ApiDomain(String name, boolean core) {
        super(name, core);
    }

    /**
     * Value of a name
     * @param name: String core constant or plugin value name
     * @return ApiDomain instance for the name
     * @throws IllegalArgumentException unknown core name or no plugin form
     */
    @JsonCreator
    public static ApiDomain of(String name) {
        return REGISTRY.of(name);
    }

    /**
     * All known values
     * @return List of core values, then plugin values used so far
     */
    public static List<ApiDomain> values() {
        return REGISTRY.values();
    }
}
