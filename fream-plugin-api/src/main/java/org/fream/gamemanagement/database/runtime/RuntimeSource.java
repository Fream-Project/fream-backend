package org.fream.gamemanagement.database.runtime;

import java.util.UUID;

/**
 * Interface representing a configured external runtime release source
 */
public interface RuntimeSource {

    /**
     * Unique identifier of the runtime source
     * @return UUID of the source
     */
    UUID getId();

    /**
     * Display name of the runtime source, e.g. "GE-Proton Official Releases"
     * @return Display name string
     */
    String getName();

    /**
     * Target API provider name, e.g. "GITHUB"
     * @return API provider name string
     */
    String getProviderName();

    /**
     * Target repository identifier, e.g. "GloriousEggroll/proton-ge-custom"
     * @return Repository identifier string
     */
    String getRepoIdentifier();

    /**
     * Category or type name of runtime provided by this source, e.g. "Proton", "Luxtorpeda", "DOSBox"
     * @return Category name string
     */
    String getCategory();

    /**
     * Indicates whether this runtime source is active for fetching updates
     * @return true if enabled, false otherwise
     */
    boolean isEnabled();
}