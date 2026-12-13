package org.fream.features.multiplayer;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests of MultiplayerSettings
 */
class MultiplayerSettingsTest {

    /**
     * Parses and normalizes stun servers
     */
    @Test
    void parsesAndNormalizesStunServers() {
        assertEquals(List.of("stun.example.org:19302", "1.2.3.4:3478", "stun.other.net:3478"),
                MultiplayerSettings.parseStunServers(
                        " stun.example.org:19302 , 1.2.3.4, stun:Stun.Other.net:3478,, 1.2.3.4:3478"));
        assertEquals(List.of(), MultiplayerSettings.parseStunServers("  "));
        assertEquals(3, MultiplayerSettings.parseStunServers(MultiplayerSettings.DEFAULT_STUN_SERVERS).size());
    }

    /**
     * Rejects invalid stun servers
     */
    @Test
    void rejectsInvalidStunServers() {
        assertThrows(IllegalArgumentException.class, () -> MultiplayerSettings.parseStunServers("host:abc"));
        assertThrows(IllegalArgumentException.class, () -> MultiplayerSettings.parseStunServers("host:70000"));
        assertThrows(IllegalArgumentException.class, () -> MultiplayerSettings.parseStunServers("bad host:3478"));
        assertThrows(IllegalArgumentException.class, () -> MultiplayerSettings.parseStunServers(":3478"));
    }
}
