package org.fream.gamemanagement.database.platform;

import org.fream.config.CoreSeedEntity;
import org.fream.config.CoreSeedRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Creates Windows and Linux once, deleted ones are not created again
 */
@Component
public class PlatformSeed implements CommandLineRunner {

    static final String SEED = "platforms";
    static final List<String> DEFAULTS = List.of("Windows", "Linux");

    private final CoreSeedRepository seeds;
    private final PlatformRepository platforms;

    public PlatformSeed(CoreSeedRepository seeds, PlatformRepository platforms) {
        this.seeds = seeds;
        this.platforms = platforms;
    }

    /**
     * Creates the default platforms once, deleted ones stay deleted
     * @param args: String array program arguments
     */
    @Override
    @Transactional
    public void run(String... args) {
        if (seeds.existsById(SEED)) return;
        for (String name : DEFAULTS) {
            if (platforms.findByNameIgnoreCase(name).isEmpty()) {
                platforms.save(new PlatformEntity(name));
            }
        }
        seeds.save(new CoreSeedEntity(SEED));
    }
}
