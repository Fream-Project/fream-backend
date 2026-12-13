package org.fream.gamemanagement.database.executor;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import org.fream.gamemanagement.database.executor.operators.CompatibilityRuntimeOperator;
import org.fream.gamemanagement.database.executor.operators.NativeOperator;

/**
 * Execution strategy of an executor and the operating system of the client it runs on
 * Not the platform of the game, see Game getPlatformId
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = NativeOperator.class, name = "NativeOperator"),
        @JsonSubTypes.Type(value = CompatibilityRuntimeOperator.class, name = "CompatibilityRuntimeOperator")
})
@JsonIgnoreProperties(ignoreUnknown = true)
public interface Operator {

    /**
     * Operating system of the client
     */
    enum OperatingSystem {
        LINUX,
        WINDOWS,
        MAC_OS,
        CUSTOM;

        /**
         * Display name of the system
         * @return String name like Linux
         */
        @Override
        public String toString() {
            return switch (this) {
                case LINUX -> "Linux";
                case WINDOWS -> "Windows";
                case MAC_OS -> "MacOS";
                // not sure if needed, added for completeness
                case CUSTOM -> "Custom";
            };
        }
    }

    /**
     * Polymorphic type key used for Jackson serialization
     * @return String identifier
     */
    String getType();

    /**
     * Display tag for UI categorization
     * @return String tag name
     */
    String getTag();

    /**
     * Operating system of the client the executor runs on, e.g. LINUX for an emulator on a Linux client
     * @return OperatingSystem enum
     */
    OperatingSystem getHostOs();

    /**
     * Detailed info string used in game listings
     * @return Human readable name
     */
    @JsonIgnore
    default String getInfoName() {
        return getTag();
    }
}