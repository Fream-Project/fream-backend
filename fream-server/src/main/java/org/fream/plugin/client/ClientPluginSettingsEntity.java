package org.fream.plugin.client;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * Settings of a client plugin for one user, same on all his devices, as JSON
 */
@Entity
@Table(name = "client_plugin_settings", uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "plugin_id"}))
@Getter
@Setter
@NoArgsConstructor
public class ClientPluginSettingsEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "plugin_id", nullable = false, length = 40)
    private String pluginId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String json;
}
