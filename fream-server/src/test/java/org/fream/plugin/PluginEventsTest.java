package org.fream.plugin;

import org.fream.events.PluginEvent;
import org.fream.plugins.secret_probe.SecretProbe;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Events of plugins: the core sets the sender, type and data are checked and copied
 */
@SpringBootTest
@ActiveProfiles("test")
@RecordApplicationEvents
class PluginEventsTest {

    @Autowired private PluginEvents pluginEvents;
    @Autowired private ApplicationEvents events;

    /**
     * The sender is the plugin whose code calls
     */
    @Test
    void theSenderIsThePluginWhoseCodeCalls() {
        List<Object> list = new ArrayList<>(List.of("a", 1));
        Map<String, Object> data = new HashMap<>(Map.of("externalId", "100", "platformId", "p1", "tags", list));
        SecretProbe.publish(pluginEvents, "request.accepted", data);
        list.add("later");

        PluginEvent event = events.stream(PluginEvent.class).findFirst().orElseThrow();
        assertEquals("secret-probe", event.pluginId());
        assertEquals("request.accepted", event.type());
        assertEquals(List.of("a", 1), event.data().get("tags"), "a copy, later changes do not reach it");
        assertThrows(UnsupportedOperationException.class, () -> event.data().put("x", 1));
    }

    /**
     * The core cannot send in the name of a plugin
     */
    @Test
    void theCoreCannotSendInTheNameOfAPlugin() {
        assertThrows(IllegalStateException.class, () -> pluginEvents.publish("x", Map.of()));
    }

    /**
     * Type and data are checked
     */
    @Test
    void typeAndDataAreChecked() {
        assertThrows(IllegalArgumentException.class, () -> PluginEventsService.event("p", "Bad Type", Map.of()));
        assertThrows(IllegalArgumentException.class, () -> PluginEventsService.event("p", "", Map.of()));
        assertThrows(IllegalArgumentException.class, () -> PluginEventsService.event("p", "x".repeat(65), Map.of()));
        assertThrows(IllegalArgumentException.class, () -> PluginEventsService.event("p", "ok", Map.of("o", new Object())));
        assertThrows(IllegalArgumentException.class, () -> PluginEventsService.event("p", "ok", Map.of("big", "x".repeat(20_000))));
        Map<Object, Object> numberKey = new HashMap<>(Map.of(1, "x"));
        assertThrows(IllegalArgumentException.class, () -> PluginEventsService.event("p", "ok", Map.of("m", numberKey)));
        Map<String, Object> withNull = new HashMap<>();
        withNull.put("gone", null);
        assertNull(PluginEventsService.event("p", "game.removed", withNull).data().get("gone"));
        assertEquals(Map.of(), PluginEventsService.event("p", "ok", null).data());
    }
}
