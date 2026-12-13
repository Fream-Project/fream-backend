package org.fream.features.multiplayer;

import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Open signaling sessions by identity and their lobby registration
 */
@Component
public class SignalingSessionManager {

    /**
     * Identity and lobby a session registered for
     * @param identity: UUID user or Remote Play identity
     * @param networkId: UUID lobby, null outside a lobby
     */
    public record Registration(UUID identity, UUID networkId) {}

    private final Map<UUID, Set<WebSocketSession>> sessionsByIdentity = new ConcurrentHashMap<>();
    private final Map<String, Registration> registrationBySessionId = new ConcurrentHashMap<>();

    /**
     * Registers a session for an identity and lobby
     * @param identity: UUID sender identity
     * @param networkId: UUID lobby
     * @param session: WebSocketSession to register
     * @return Optional previous registration of the session
     */
    public Optional<Registration> registerSession(UUID identity, UUID networkId, WebSocketSession session) {
        if (identity == null || session == null) return Optional.empty();
        Registration previous = registrationBySessionId.put(session.getId(), new Registration(identity, networkId));
        if (previous != null && !previous.identity().equals(identity)) {
            removeFromIdentity(previous.identity(), session);
        }
        Set<WebSocketSession> sessions = sessionsByIdentity.computeIfAbsent(identity, k -> ConcurrentHashMap.newKeySet());
        sessions.removeIf(s -> !s.isOpen() || s.getId().equals(session.getId()));
        sessions.add(session);
        return Optional.ofNullable(previous);
    }

    /**
     * Removes a closed session
     * @param session: WebSocketSession closed
     * @return Optional registration it had
     */
    public Optional<Registration> removeSession(WebSocketSession session) {
        if (session == null) return Optional.empty();
        Registration registration = registrationBySessionId.remove(session.getId());
        if (registration != null) {
            removeFromIdentity(registration.identity(), session);
        }
        return Optional.ofNullable(registration);
    }

    /**
     * Helper Method: Drops the session and closed ones from an identity
     * @param identity: UUID of the session
     * @param session: WebSocketSession to drop
     */
    private void removeFromIdentity(UUID identity, WebSocketSession session) {
        sessionsByIdentity.computeIfPresent(identity, (id, sessions) -> {
            sessions.removeIf(s -> s.getId().equals(session.getId()) || !s.isOpen());
            return sessions.isEmpty() ? null : sessions;
        });
    }

    /**
     * Registration of a session
     * @param session: WebSocketSession
     * @return Optional registration
     */
    public Optional<Registration> getRegistration(WebSocketSession session) {
        return Optional.ofNullable(registrationBySessionId.get(session.getId()));
    }

    /**
     * Open sessions of an identity in the same lobby, without the sender
     * @param identity: UUID receiver
     * @param networkId: UUID lobby of the sender
     * @param senderSession: WebSocketSession left out
     * @return List of sessions
     */
    public List<WebSocketSession> getTargetSessions(UUID identity, UUID networkId, WebSocketSession senderSession) {
        Set<WebSocketSession> sessions = sessionsByIdentity.get(identity);
        if (sessions == null || sessions.isEmpty()) {
            return List.of();
        }
        String senderSessionId = senderSession != null ? senderSession.getId() : "";
        return sessions.stream()
                .filter(s -> s.isOpen() && !s.getId().equals(senderSessionId))
                .filter(s -> networkId == null || Optional.ofNullable(registrationBySessionId.get(s.getId()))
                        .map(r -> networkId.equals(r.networkId()))
                        .orElse(false))
                .toList();
    }

    /**
     * All open sessions of an identity
     * @param identity: UUID receiver
     * @return List of sessions
     */
    public List<WebSocketSession> getAllSessions(UUID identity) {
        return getTargetSessions(identity, null, null);
    }

    /**
     * Identity has an open session in the lobby
     * @param identity: UUID to check
     * @param networkId: UUID lobby
     * @return true if online there
     */
    public boolean isOnlineIn(UUID identity, UUID networkId) {
        return !getTargetSessions(identity, networkId, null).isEmpty();
    }
}
