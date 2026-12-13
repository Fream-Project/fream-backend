package org.fream.user;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * OwningGame as the rest of the backend sees it, stored as OwningGameEntity
 */
public interface OwningGame {

    UUID getId();

    UUID getUserUUID();

    void setUserUUID(UUID userUUID);

    UUID getGameUUID();

    void setGameUUID(UUID gameUUID);

    double getPlaytimeMinutes();

    void setPlaytimeMinutes(double playtimeMinutes);

    LocalDateTime getLastPlayed();

    void setLastPlayed(LocalDateTime lastPlayed);

    LocalDateTime getBoughtDateTime();
}
