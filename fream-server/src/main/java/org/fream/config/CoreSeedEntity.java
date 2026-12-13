package org.fream.config;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Marks data the core created once, e.g. the first platforms
 * Admins may delete such data, the marker keeps it from being created again
 */
@Entity
@Table(name = "core_seed")
@Getter
@NoArgsConstructor
public class CoreSeedEntity {

    @Id
    private String name;

    public CoreSeedEntity(String name) {
        this.name = name;
    }
}
