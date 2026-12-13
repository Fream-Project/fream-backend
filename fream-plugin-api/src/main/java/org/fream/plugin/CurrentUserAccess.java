package org.fream.plugin;

import java.util.Optional;
import java.util.UUID;

/**
 * Logged in user of the current request in plugin endpoints
 */
public interface CurrentUserAccess {

    /**
     * Id of the logged in user
     * @return Optional user id, empty outside a request or without login
     */
    Optional<UUID> currentUserId();
}
