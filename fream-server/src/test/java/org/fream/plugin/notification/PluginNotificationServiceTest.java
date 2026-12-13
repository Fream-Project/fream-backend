package org.fream.plugin.notification;

import org.fream.events.CoreEvents;
import org.fream.plugin.PluginNotification;
import org.fream.plugin.PluginNotifier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Notifications of plugins: checks, keeping them until confirmed, the cap per user, and deleting them
 */
@SpringBootTest
@ActiveProfiles({"test", "plugin-test"})
class PluginNotificationServiceTest {

    @Autowired private PluginNotificationService notifications;

    /**
     * Helper Method: Notification with a text
     * @param n: String number in the text
     * @return PluginNotification notification
     */
    private static PluginNotification hello(String n) {
        return PluginNotification.of(Map.of("en", "Hello " + n, "de", "Hallo " + n), Map.of("en", "Text " + n));
    }

    /**
     * Kept until the user confirms it
     */
    @Test
    void keptUntilTheUserConfirmsIt() {
        UUID user = UUID.randomUUID();
        notifications.notify("demo", user, hello("1").withLink("/screens/catalog/game/abc"));
        List<Map<String, Object>> pending = notifications.pending(user);
        assertEquals(1, pending.size());
        assertEquals(Map.of("en", "Hello 1", "de", "Hallo 1"), pending.get(0).get("title"));
        assertEquals("/screens/catalog/game/abc", pending.get(0).get("link"));
        assertEquals("demo", pending.get(0).get("pluginId"));
        UUID id = (UUID) pending.get(0).get("id");
        assertFalse(notifications.confirm(UUID.randomUUID(), id), "only the own ones");
        assertTrue(notifications.confirm(user, id));
        assertFalse(notifications.confirm(user, id), "gone");
        assertTrue(notifications.pending(user).isEmpty());
    }

    /**
     * The oldest go above the cap
     */
    @Test
    void theOldestGoAboveTheCap() {
        UUID user = UUID.randomUUID();
        for (int i = 0; i < PluginNotifier.MAX_PENDING_PER_USER + 2; i++) {
            notifications.notify("demo", user, hello(String.valueOf(i)));
        }
        List<Map<String, Object>> pending = notifications.pending(user);
        assertEquals(PluginNotifier.MAX_PENDING_PER_USER, pending.size());
        assertEquals("Hello 2", ((Map<?, ?>) pending.get(0).get("title")).get("en"), "0 and 1 were dropped");
    }

    /**
     * Invalid notifications are refused
     */
    @Test
    void invalidNotificationsAreRefused() {
        UUID user = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> notifications.notify("demo", null, hello("x")));
        assertThrows(IllegalArgumentException.class, () -> notifications.notify("demo", user, null));
        assertThrows(IllegalArgumentException.class, () -> notifications.notify("demo", user,
                PluginNotification.of(Map.of("en", " "), Map.of())), "no title");
        assertThrows(IllegalArgumentException.class, () -> notifications.notify("demo", user,
                PluginNotification.of(Map.of("en", "x".repeat(PluginNotifier.MAX_TITLE_CHARS + 1)), Map.of())));
        assertThrows(IllegalArgumentException.class, () -> notifications.notify("demo", user,
                PluginNotification.of(Map.of("english!", "x"), Map.of())), "language code");
        for (String link : List.of("https://evil.example", "/api/x", "/screens/../api", "/screens//x", "javascript:alert(1)")) {
            assertThrows(IllegalArgumentException.class, () -> notifications.notify("demo", user, hello("x").withLink(link)), link);
        }
        assertThrows(IllegalStateException.class, () -> notifications.notify("not-installed", user, hello("x")));
        assertTrue(notifications.pending(user).isEmpty());
    }

    /**
     * Deleted with the plugin data and with the user
     */
    @Test
    void deletedWithThePluginDataAndWithTheUser() {
        UUID user = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        notifications.notify("demo", user, hello("a"));
        notifications.notify("demo", other, hello("b"));
        notifications.userDeleted(new CoreEvents.UserDeleted(user));
        assertTrue(notifications.pending(user).isEmpty());
        assertEquals(1, notifications.pending(other).size());
        assertTrue(notifications.deleteOfPlugin("demo") >= 1);
        assertTrue(notifications.pending(other).isEmpty());
    }
}
