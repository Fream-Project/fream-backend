package org.fream.plugin.notification;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A notification of a plugin that no client of the user has shown yet
 */
@Entity
@Table(name = "plugin_notification", indexes = {
        @Index(name = "idx_plugin_notification_user", columnList = "userId"),
        @Index(name = "idx_plugin_notification_plugin", columnList = "pluginId")})
@Getter
@Setter
@NoArgsConstructor
public class PluginNotificationEntity {

    @Id
    private UUID id;

    @Column(nullable = false, length = 40)
    private String pluginId;

    @Column(nullable = false)
    private UUID userId;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "plugin_notification_title", joinColumns = @JoinColumn(name = "notification_id"))
    @MapKeyColumn(name = "language", length = 16)
    @Column(name = "content", length = 200, nullable = false)
    private Map<String, String> title = new LinkedHashMap<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "plugin_notification_text", joinColumns = @JoinColumn(name = "notification_id"))
    @MapKeyColumn(name = "language", length = 16)
    @Column(name = "content", length = 2000, nullable = false)
    private Map<String, String> text = new LinkedHashMap<>();

    @Column(length = 500)
    private String link;

    @Column(nullable = false)
    private Instant createdAt;
}
