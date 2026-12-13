package org.fream.gamemanagement.database.platform;

import java.util.UUID;

/**
 * Platform a game runs on natively, e.g. Windows or Linux
 * Admins create them freely, a game has at most one, see Game getPlatformId
 * Not the system an executor runs on, see Operator getHostOs
 */
public interface Platform {

    UUID getId();

    String getName();
}
