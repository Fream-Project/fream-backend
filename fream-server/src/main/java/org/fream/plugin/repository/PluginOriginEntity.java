package org.fream.plugin.repository;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Where an installed plugin came from: the repository it was installed from and whether newer versions from there
 * are staged automatically, plugins uploaded by hand have none
 */
@Entity
@Table(name = "plugin_origins")
@Getter
@Setter
@NoArgsConstructor
public class PluginOriginEntity {

    @Id
    @Column(length = 40)
    private String pluginId;

    @Column(nullable = false, length = 2000)
    private String repositoryUrl;

    @Column(nullable = false, columnDefinition = "boolean default true")
    private boolean autoUpdate = true;
}
