package org.fream.config;

import org.fream.settings.SettingCategory;
import org.fream.settings.SettingsServiceInterface;
import org.fream.social.messaging.MessageInterface;
import org.fream.social.messaging.MessageInterfaceConverter;
import org.fream.social.messaging.systemmessage.SystemMessage;
import org.fream.social.messaging.types.SystemMessageType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The extensible values in the database and in stored JSON
 */
@SpringBootTest
@ActiveProfiles("test")
class OpenValueStorageTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private SettingsServiceInterface settings;

    /**
     * System messages of plugins survive the JSON column
     */
    @Test
    void systemMessagesOfPluginsSurviveTheJsonColumn() {
        MessageInterfaceConverter converter = new MessageInterfaceConverter();
        for (SystemMessageType type : new SystemMessageType[]{SystemMessageType.ONLINE, SystemMessageType.of("plugin.shop.sale")}) {
            String json = converter.convertToDatabaseColumn(new SystemMessage(type, UUID.randomUUID()));
            assertTrue(json.contains("\"" + type.name() + "\""), json);
            MessageInterface back = converter.convertToEntityAttribute(json);
            assertSame(type, ((SystemMessage) back).getSystemMessageType());
        }
    }

    /**
     * Unknown category in the database falls back to general
     */
    @Test
    void unknownCategoryInTheDatabaseFallsBackToGeneral() {
        jdbc.update("INSERT INTO settings (id, name, setting_key, setting_value, category_key, default_value) VALUES (?, 'x', ?, 'v', 'NO_SUCH_CATEGORY', 'v')",
                UUID.randomUUID(), "test.unknown-category");
        assertEquals(SettingCategory.GENERAL, settings.findByKey("test.unknown-category").orElseThrow().getCategory());
        jdbc.update("DELETE FROM settings WHERE setting_key = 'test.unknown-category'");
    }
}
