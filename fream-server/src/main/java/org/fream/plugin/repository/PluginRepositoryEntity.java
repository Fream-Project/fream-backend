package org.fream.plugin.repository;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A plugin repository, URL of its JSON catalog added by an admin in the plugin menu, with the signing key the admin
 * confirmed when adding it, pinned: a catalog with another key is refused until the admin confirms the new one
 */
@Entity
@Table(name = "plugin_repositories")
@Getter
@Setter
@NoArgsConstructor
public class PluginRepositoryEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 2000)
    private String url;

    @Column(nullable = false)
    private LocalDateTime addedAt = LocalDateTime.now();

    /**
     * The public key of the catalog the admin confirmed, base64, X.509, null for a repository without a key
     */
    @Column(length = 200)
    private String publicKey;

    /**
     * Fingerprint of {@link #publicKey}.
     */
    @Column(length = 64)
    private String keyFingerprint;
}
