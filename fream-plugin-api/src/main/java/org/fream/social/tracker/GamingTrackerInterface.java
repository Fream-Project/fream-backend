package org.fream.social.tracker;

import java.util.UUID;

/**
 * Public operations of {@link GamingTracker} for controllers, services and plugins
 */
public interface GamingTrackerInterface {

    /**
     * Set User is Gaming rn its OwningGameId
     * @param owningGameId: UUID of the OwningGame
     */
    void setGaming(UUID owningGameId);

    /**
     * Set User is not Gaming anymore a specific OwningGameId
     * @param owningGameId: UUID of the OwningGame to stop gaming for
     */
    void stopGaming(UUID owningGameId);

    /**
     * Check if a User is currently gaming a specific OwningGame
     * @param owningGameId: UUID of the OwningGame
     * @return true if User is gaming the specified game, false otherwise
     */
    boolean isGaming(UUID owningGameId);
}
