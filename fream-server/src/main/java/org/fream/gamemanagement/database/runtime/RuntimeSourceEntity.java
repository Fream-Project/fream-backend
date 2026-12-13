package org.fream.gamemanagement.database.runtime;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * JPA Entity representing a configured external runtime API source repository
 */
@Entity
@Table(name = "runtime_source")
@Getter
@Setter
@NoArgsConstructor
public class RuntimeSourceEntity implements RuntimeSource {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Column(name = "provider_name", nullable = false)
    private String providerName;

    @Column(name = "repo_identifier", nullable = false)
    private String repoIdentifier;

    @Column(nullable = false)
    private String category;

    @Column(nullable = false)
    private boolean enabled = true;

    /**
     * Constructor for creating a new runtime source
     * @param name Display name for the source
     * @param providerName API provider identifier, e.g. "GITHUB"
     * @param repoIdentifier Repository path, e.g. "GloriousEggroll/proton-ge-custom"
     * @param category Free-text category or type, e.g. "Proton", "Luxtorpeda"
     */
    public RuntimeSourceEntity(String name, String providerName, String repoIdentifier, String category) {
        this.name = name;
        this.providerName = providerName;
        this.repoIdentifier = repoIdentifier;
        this.category = category;
    }
}