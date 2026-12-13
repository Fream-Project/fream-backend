package org.fream.gamemanagement.database.platform;

import org.fream.gamemanagement.database.executor.GameExecutorRepository;
import org.fream.gamemanagement.database.game.GameRepository;
import org.fream.gamemanagement.database.library.LibraryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The platforms of the server, a used platform cannot be deleted
 */
@Service
public class PlatformService implements PlatformServiceInterface {

    private final PlatformRepository platforms;
    private final GameRepository games;
    private final LibraryRepository libraries;
    private final GameExecutorRepository executors;

    public PlatformService(PlatformRepository platforms, GameRepository games, LibraryRepository libraries,
                           GameExecutorRepository executors) {
        this.platforms = platforms;
        this.games = games;
        this.libraries = libraries;
        this.executors = executors;
    }

    /**
     * Every platform
     * @return List sorted by name, case ignored
     */
    @Override
    public List<PlatformEntity> findAll() {
        return platforms.findAll().stream()
                .sorted(Comparator.comparing(PlatformEntity::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /**
     * Platform by id
     * @param id: UUID of the platform, null gives empty
     * @return Optional platform
     */
    @Override
    public Optional<PlatformEntity> findById(UUID id) {
        return id == null ? Optional.empty() : platforms.findById(id);
    }

    /**
     * Creates a platform
     * @param name: String unique name
     * @return PlatformEntity created
     */
    @Override
    @Transactional
    public PlatformEntity create(String name) {
        return platforms.save(new PlatformEntity(checkedName(name, null)));
    }

    /**
     * Renames a platform
     * @param id: UUID of the platform
     * @param name: String new unique name
     * @return PlatformEntity renamed
     */
    @Override
    @Transactional
    public PlatformEntity rename(UUID id, String name) {
        PlatformEntity platform = findById(id).orElseThrow(() -> new IllegalArgumentException("Unknown platform"));
        platform.setName(checkedName(name, id));
        return platforms.save(platform);
    }

    /**
     * Deletes an unused platform
     * @param id: UUID of the platform
     * @throws PlatformInUseException still used
     */
    @Override
    @Transactional
    public void delete(UUID id) {
        PlatformEntity platform = findById(id).orElseThrow(() -> new IllegalArgumentException("Unknown platform"));
        PlatformUsage usage = usage(id);
        if (usage.used()) {
            throw new PlatformInUseException(usage);
        }
        platforms.delete(platform);
    }

    /**
     * Where a platform is used
     * @param id: UUID of the platform
     * @return PlatformUsage counts
     */
    @Override
    public PlatformUsage usage(UUID id) {
        return new PlatformUsage(games.countByPlatformId(id), libraries.countByDefaultPlatformId(id),
                executors.countSuitedFor(id));
    }

    /**
     * Trimmed name, not blank, not too long, not used by another platform, ignoring case
     */
    private String checkedName(String name, UUID self) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty() || n.length() > MAX_NAME) {
            throw new IllegalArgumentException("A platform needs a name of at most " + MAX_NAME + " characters");
        }
        platforms.findByNameIgnoreCase(n).filter(other -> !other.getId().equals(self)).ifPresent(other -> {
            throw new IllegalArgumentException("A platform with this name already exists");
        });
        return n;
    }
}
