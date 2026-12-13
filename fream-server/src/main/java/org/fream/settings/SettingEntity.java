package org.fream.settings;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * Entity representing a Setting
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "settings")
public class SettingEntity implements Setting {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private String name;

    @Column(name = "setting_key", unique = true, nullable = false)
    private String key;

    @Column(name = "setting_value")
    private String value;

    /**
     * Stored by name, the former column "category" held the enum's position and is dropped on start
     */
    @Column(name = "category_key")
    private SettingCategory category;

    @Column(name = "default_value")
    private String defaultValue;

    /**
     * Key, token or password: never sent by the API, readable only by the core and its own plugin
     */
    @Column(name = "secret")
    private Boolean secret = false;

    @Override
    public boolean isSecret() {
        return Boolean.TRUE.equals(secret);
    }

    public SettingEntity(String name, String key, SettingCategory category, String defaultValue) {
        this.name = name;
        this.key = key;
        this.category = category;
        this.value = defaultValue;
        this.defaultValue = defaultValue;
    }
}