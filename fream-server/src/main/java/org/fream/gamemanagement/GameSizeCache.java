package org.fream.gamemanagement;

import org.fream.gamemanagement.database.game.Game;
import org.fream.gamemanagement.database.game.GameServiceInterface;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Size of the game folders on disk. {@link Game#getSize()} walks the whole folder (games often have tens of
 * thousands of files), doing that for every game on every game list request made the list slow, sizes are kept for
 * {@link #TTL} and computed for all games once in the background after start-up
 */
@Slf4j
@Service
public class GameSizeCache {

    static final Duration TTL = Duration.ofMinutes(15);

    /**
     * Size of a game folder
     * @param sizeMb: float size
     * @param computedAt: Instant when measured
     */
    private record Entry(float sizeMb, Instant computedAt) {}

    private final Map<UUID, Entry> sizes = new ConcurrentHashMap<>();
    private final GameServiceInterface gameService;
    private final TransactionTemplate readOnlyTx;

    public GameSizeCache(GameServiceInterface gameService, PlatformTransactionManager transactionManager) {
        this.gameService = gameService;
        this.readOnlyTx = new TransactionTemplate(transactionManager);
        this.readOnlyTx.setReadOnly(true);
    }

    /**
     * Folder size in MiB, cached, computed now if unknown or older than {@link #TTL}.
     */
    public float sizeOf(Game game) {
        Entry entry = sizes.get(game.getId());
        if (entry != null && entry.computedAt().plus(TTL).isAfter(Instant.now())) {
            return entry.sizeMb();
        }
        float size = game.getSize();
        sizes.put(game.getId(), new Entry(size, Instant.now()));
        return size;
    }

    /**
     * After a library scan: sizes may have changed
     */
    public void invalidateAll() {
        sizes.clear();
    }

    /**
     * Fills the cache in the background so the first game list request does not walk every folder
     */
    @EventListener(ApplicationReadyEvent.class)
    public void warmUp() {
        Thread.ofVirtual().name("game-size-warmup").start(() -> {
            long started = System.nanoTime();
            try {
                int count = readOnlyTx.execute(status -> {
                    var games = gameService.findAll();
                    games.forEach(this::sizeOf);
                    return games.size();
                });
                log.info("Computed folder sizes of {} games in {} ms", count, (System.nanoTime() - started) / 1_000_000);
            } catch (Exception e) {
                log.warn("Could not pre-compute game folder sizes: {}", e.getMessage());
            }
        });
    }
}
