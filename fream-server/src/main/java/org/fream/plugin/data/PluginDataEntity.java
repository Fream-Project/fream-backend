package org.fream.plugin.data;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * One entry of a plugin's key-value store, core table, rows belong to the plugin by plugin_id
 */
@Entity
@Table(name = "plugin_data", uniqueConstraints = @UniqueConstraint(columnNames = {"plugin_id", "collection_name", "entry_key"}))
@Getter
@Setter
public class PluginDataEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "plugin_id", nullable = false, length = 40)
    private String pluginId;

    @Column(name = "collection_name", nullable = false, length = 100)
    private String collection;

    @Column(name = "entry_key", nullable = false, length = 200)
    private String key;

    @Lob
    @Column(name = "entry_value", nullable = false)
    private String value;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
