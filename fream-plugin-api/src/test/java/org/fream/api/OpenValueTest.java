package org.fream.api;

import org.fream.mediamanagement.MediaCategory;
import org.fream.settings.SettingCategory;
import org.fream.social.messaging.types.SystemMessageType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of OpenValue and its registries
 */
class OpenValueTest {

    /**
     * Core constants are single instances like enums
     */
    @Test
    void coreConstantsBehaveLikeEnums() {
        assertSame(MediaCategory.GAME_COVER, MediaCategory.of("GAME_COVER"));
        assertEquals("GAME_COVER", MediaCategory.GAME_COVER.name());
        assertEquals("GAME_COVER", MediaCategory.GAME_COVER.toString());
        assertTrue(MediaCategory.GAME_COVER.isCore());
        assertEquals(Optional.empty(), MediaCategory.GAME_COVER.pluginId());
        assertEquals(14, MediaCategory.values().stream().filter(MediaCategory::isCore).count());
        assertEquals(MediaCategory.PROFILE_PICTURE, MediaCategory.values().getFirst(), "declaration order");
        assertSame(SettingCategory.PLUGINS, SettingCategory.of("PLUGINS"));
        assertSame(ApiDomain.GAME, ApiDomain.of("GAME"));
        assertSame(SystemMessageType.ONLINE, SystemMessageType.of("ONLINE"));
    }

    /**
     * Plugin values created once and know their plugin id
     */
    @Test
    void pluginValuesAreCreatedOnceAndKnowTheirPlugin() {
        MediaCategory covers = MediaCategory.forPlugin("steam-shop", "covers");
        assertSame(covers, MediaCategory.of("plugin.steam-shop.covers"));
        assertFalse(covers.isCore());
        assertEquals(Optional.of("steam-shop"), covers.pluginId());
        assertTrue(MediaCategory.values().contains(covers));
        assertEquals(Optional.of("steam-shop"), SettingCategory.forPlugin("steam-shop").pluginId());
        assertEquals("plugin.steam-shop", SettingCategory.forPlugin("steam-shop").name());
    }

    /**
     * Invalid media category names are refused
     * @param name: String invalid name
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "game_cover", "GAME COVER", "UNKNOWN_CORE", "plugin", "plugin.", "plugin.Shop.x",
            "plugin.shop.", "plugin.shop.X", "plugin.shop..x", "plugin.shop.x.y", "plugin.s.x", "plugin.shop/../x",
            "../plugin.shop.x", "plugin.shop.x ", " plugin.shop.x", "plugin.shop.ä"})
    void invalidMediaCategories(String name) {
        assertThrows(IllegalArgumentException.class, () -> MediaCategory.of(name));
    }

    /**
     * Setting categories allow plugin.<id>, media categories need a name
     */
    @Test
    void settingCategoriesAllowThePluginItselfMediaCategoriesNeedAName() {
        assertEquals("plugin.shop", SettingCategory.of("plugin.shop").name());
        assertThrows(IllegalArgumentException.class, () -> MediaCategory.of("plugin.shop"));
        assertThrows(IllegalArgumentException.class, () -> SystemMessageType.of("plugin.shop"));
        assertThrows(IllegalArgumentException.class, () -> MediaCategory.of(null));
    }

    /**
     * Same name in two types gives two objects
     */
    @Test
    void typesDoNotMix() {
        // same name, different types, different objects
        assertFalse(((Object) ApiDomain.of("RUNTIME")).equals(MediaCategory.of("RUNTIME")));
    }
}
