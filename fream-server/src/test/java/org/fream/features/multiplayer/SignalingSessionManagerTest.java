package org.fream.features.multiplayer;

import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests of SignalingSessionManager
 */
class SignalingSessionManagerTest {

    /**
     * Helper Method: Mocked open session
     * @param id: String session id
     * @return WebSocketSession mock
     */
    private static WebSocketSession session(String id) {
        WebSocketSession s = mock(WebSocketSession.class);
        when(s.getId()).thenReturn(id);
        when(s.isOpen()).thenReturn(true);
        return s;
    }

    /**
     * Routes only within the same network
     */
    @Test
    void routesOnlyWithinTheSameNetwork() {
        SignalingSessionManager manager = new SignalingSessionManager();
        UUID user = UUID.randomUUID();
        UUID lobby = UUID.randomUUID();
        UUID remotePlay = UUID.randomUUID();
        WebSocketSession lobbySession = session("a");
        WebSocketSession rpSession = session("b");
        manager.registerSession(user, lobby, lobbySession);
        manager.registerSession(user, remotePlay, rpSession);

        assertEquals(List.of(lobbySession), manager.getTargetSessions(user, lobby, null));
        assertEquals(List.of(rpSession), manager.getTargetSessions(user, remotePlay, null));
        assertEquals(2, manager.getAllSessions(user).size());
        assertTrue(manager.getTargetSessions(user, UUID.randomUUID(), null).isEmpty());
    }

    /**
     * Presence follows sessions
     */
    @Test
    void presenceFollowsSessions() {
        SignalingSessionManager manager = new SignalingSessionManager();
        UUID user = UUID.randomUUID();
        UUID lobby = UUID.randomUUID();
        WebSocketSession first = session("a");
        WebSocketSession second = session("b");
        manager.registerSession(user, lobby, first);
        manager.registerSession(user, lobby, second);

        // One of two sessions closes: still online
        assertEquals(new SignalingSessionManager.Registration(user, lobby), manager.removeSession(first).orElseThrow());
        assertTrue(manager.isOnlineIn(user, lobby));
        manager.removeSession(second);
        assertFalse(manager.isOnlineIn(user, lobby));
        // Removing twice, BYE, then close reports nothing the second time
        assertTrue(manager.removeSession(second).isEmpty());
    }

    /**
     * Re registering moves the session
     */
    @Test
    void reRegisteringMovesTheSession() {
        SignalingSessionManager manager = new SignalingSessionManager();
        UUID user = UUID.randomUUID();
        UUID lobbyA = UUID.randomUUID();
        UUID lobbyB = UUID.randomUUID();
        WebSocketSession s = session("a");
        manager.registerSession(user, lobbyA, s);
        assertEquals(new SignalingSessionManager.Registration(user, lobbyA),
                manager.registerSession(user, lobbyB, s).orElseThrow());
        assertFalse(manager.isOnlineIn(user, lobbyA));
        assertTrue(manager.isOnlineIn(user, lobbyB));
    }
}
