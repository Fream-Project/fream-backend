package org.fream.plugin.client;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A user's answer to a client plugin: accepted or declined, for exactly one version, the jar's checksum, a new
 * version asks again
 */
@Entity
@Table(name = "client_plugin_consents", uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "plugin_id"}))
@Getter
@Setter
@NoArgsConstructor
public class ClientPluginConsentEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "plugin_id", nullable = false, length = 40)
    private String pluginId;

    @Column(nullable = false, length = 80)
    private String versionKey;

    @Column(nullable = false)
    private boolean accepted;

    @Column(nullable = false)
    private LocalDateTime decidedAt = LocalDateTime.now();
}
