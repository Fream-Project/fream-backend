package org.fream.features.multiplayer;

import org.fream.social.tracker.OnlineTrackerInterface;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * WebSocket handler for P2P signaling, lobby presence, Remote Play tunneling and fallback packet relaying
 * <p>
 * Message types, client -> server: REGISTER, BYE, OFFER, ANSWER, ICE_CANDIDATE, RELAY_PACKET, BROADCAST_CHAT
 * Server -> client in addition: PEER_ONLINE, PEER_OFFLINE, MEMBERS_CHANGED, NETWORK_RECONFIGURED
 * <p>
 * Sender of every message is the identity its session registered as, checked against the handshake JWT
 * Never the senderId the client writes, messages only go to sessions of the same lobby or Remote Play session
 */
@Slf4j
@Component
public class SignalingWebSocketHandler extends TextWebSocketHandler {

    private final org.fream.permission.PermissionService permissions;

    /**
     * PEER_OFFLINE payload: the peer left on purpose, BYE / its connection to the server was lost
     */
    private static final String OFFLINE_BYE = "bye";
    private static final String OFFLINE_LOST = "lost";

    private final SignalingSessionManager sessionManager;
    private final VirtualNetworkServiceInterface networkService;
    private final ObjectMapper objectMapper;
    private final MultiplayerSettings multiplayerSettings;
    private final OnlineTrackerInterface onlineTracker;

    public SignalingWebSocketHandler(SignalingSessionManager sessionManager,
                                     VirtualNetworkServiceInterface networkService,
                                     ObjectMapper objectMapper, MultiplayerSettings multiplayerSettings,
                                     OnlineTrackerInterface onlineTracker,
            @org.springframework.context.annotation.Lazy org.fream.permission.PermissionService permissions) {
        this.permissions = permissions;
        this.sessionManager = sessionManager;
        this.networkService = networkService;
        this.objectMapper = objectMapper;
        this.multiplayerSettings = multiplayerSettings;
        this.onlineTracker = onlineTracker;
    }

    /**
     * Logs a new connection
     * @param session: WebSocketSession opened
     */
    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        log.info("Signaling WebSocket established: {} (user {})", session.getId(), authenticatedUser(session));
    }

    /**
     * Parses a message and handles it by type
     * @param session: WebSocketSession of the sender
     * @param message: TextMessage JSON signaling message
     */
    @Override
    protected void handleTextMessage(@NonNull WebSocketSession session, TextMessage message) {
        SignalingMessage sigMsg;
        try {
            sigMsg = objectMapper.readValue(message.getPayload(), SignalingMessage.class);
        } catch (RuntimeException e) {
            log.warn("Unreadable signaling message on {}: {}", session.getId(), e.getMessage());
            return;
        }
        if (sigMsg.getType() == null) return;
        // Locked while connected: the connection ends with the next message, the token is still valid
        UUID sender = authenticatedUser(session);
        if (sender != null && permissions.effective(sender).locked()) {
            log.info("Closing signaling of locked user {}", sender);
            closeQuietly(session, CloseStatus.POLICY_VIOLATION);
            return;
        }

        switch (sigMsg.getType()) {
            case "REGISTER" -> handleRegister(session, sigMsg);
            case "BYE" -> handleBye(session);
            case "OFFER", "ANSWER", "ICE_CANDIDATE" -> {
                if (multiplayerSettings.forceRelay()) {
                    log.debug("Dropped {} to force Relay mode", sigMsg.getType());
                } else {
                    handlePeerToPeerRouting(session, sigMsg);
                }
            }
            case "RELAY_PACKET" -> handlePeerToPeerRouting(session, sigMsg);
            case "BROADCAST_CHAT" -> handleLobbyBroadcast(session, sigMsg);
            default -> log.warn("Unknown signaling message type: {}", sigMsg.getType());
        }
    }

    /**
     * Removes the session and announces offline if it was the last
     * @param session: WebSocketSession closed
     * @param status: CloseStatus of the close
     */
    @Override
    public void afterConnectionClosed(@NonNull WebSocketSession session, @NonNull CloseStatus status) {
        sessionManager.removeSession(session).ifPresent(registration -> {
            log.info("{} disconnected from signaling (session {}, {}).", registration.identity(), session.getId(), status);
            announceOfflineIfGone(registration, OFFLINE_LOST);
        });
    }

    /**
     * Lobbies got new addresses: their connected members must reconnect to rebuild the virtual LAN
     */
    @EventListener
    public void onLobbySubnetChanged(LobbySubnetChangedEvent event) {
        event.membersByNetwork().forEach((networkId, memberIds) -> {
            SignalingMessage msg = serverMessage("NETWORK_RECONFIGURED", null, networkId, null);
            for (UUID memberId : memberIds) {
                sendAll(sessionManager.getTargetSessions(memberId, networkId, null), msg);
            }
        });
    }

    /**
     * A lobby's member list changed: its connected members reload it, new peers, removed peers
     */
    @TransactionalEventListener(fallbackExecution = true)
    public void onLobbyMembersChanged(LobbyMembersChangedEvent event) {
        SignalingMessage msg = serverMessage("MEMBERS_CHANGED", null, event.networkId(), null);
        for (UUID userId : event.affectedUserIds()) {
            sendAll(sessionManager.getTargetSessions(userId, event.networkId(), null), msg);
        }
    }


    /**
     * Helper Method: Registers a session for an identity and lobby after checking device and membership
     * @param session: WebSocketSession of the sender
     * @param msg: SignalingMessage REGISTER
     */
    private void handleRegister(WebSocketSession session, SignalingMessage msg) {
        UUID user = authenticatedUser(session);
        UUID identity = msg.getSenderId();
        if (user == null || identity == null) {
            closeQuietly(session, CloseStatus.POLICY_VIOLATION);
            return;
        }
        if (!identity.equals(user) && !isDeviceOf(user, identity.toString())) {
            log.warn("User {} tried to register as foreign signaling identity {}", user, identity);
            closeQuietly(session, CloseStatus.POLICY_VIOLATION);
            return;
        }

        UUID networkId = msg.getNetworkId();
        if (identity.equals(user) && networkId != null && !isMember(networkId, user)) {
            log.warn("User {} registered for lobby {} without being a member", user, networkId);
            closeQuietly(session, CloseStatus.POLICY_VIOLATION);
            return;
        }

        Optional<SignalingSessionManager.Registration> previous =
                sessionManager.registerSession(identity, networkId, session);
        log.info("{} registered for signaling (session {}, network {}).", identity, session.getId(), networkId);

        // Re-registration for another lobby: the old lobby sees us leave
        previous.filter(p -> !p.equals(new SignalingSessionManager.Registration(identity, networkId)))
                .ifPresent(p -> announceOfflineIfGone(p, OFFLINE_BYE));

        if (networkId != null && isLobbyRegistration(identity, networkId)) {
            announcePresence(session, identity, networkId, msg.getPayload());
        }
    }

    /**
     * Client leaves on purpose, before closing the socket: peers drop it at once instead of timing out
     */
    private void handleBye(WebSocketSession session) {
        sessionManager.removeSession(session).ifPresent(registration -> {
            log.info("{} left signaling (BYE, session {}).", registration.identity(), session.getId());
            announceOfflineIfGone(registration, OFFLINE_BYE);
        });
    }

    /**
     * Tells the other online members of the lobby that identity is online, and tells the new session
     * which members already are, sessionTag: the client's session id, passed on so peers can tell a
     * reconnect from the old session
     */
    private void announcePresence(WebSocketSession session, UUID identity, UUID networkId, String sessionTag) {
        SignalingMessage online = serverMessage("PEER_ONLINE", identity, networkId, sessionTag);
        for (VirtualNetworkMember member : networkService.getMembersOfNetwork(networkId)) {
            UUID memberId = member.getUserId();
            if (memberId.equals(identity)) continue;
            List<WebSocketSession> memberSessions = sessionManager.getTargetSessions(memberId, networkId, session);
            if (memberSessions.isEmpty()) continue;
            sendAll(memberSessions, online);
            send(session, serverMessage("PEER_ONLINE", memberId, networkId, null));
        }
    }

    /**
     * Tells the lobby that the identity has no session there any more
     * Reason OFFLINE_BYE or OFFLINE_LOST lets peers keep a working direct link when only the server connection dropped
     */
    private void announceOfflineIfGone(SignalingSessionManager.Registration registration, String reason) {
        UUID networkId = registration.networkId();
        UUID identity = registration.identity();
        if (networkId == null || sessionManager.isOnlineIn(identity, networkId)) return;
        if (!isLobbyRegistration(identity, networkId)) {
            // Remote Play session: the other device is the only peer
            return;
        }
        SignalingMessage offline = serverMessage("PEER_OFFLINE", identity, networkId, reason);
        for (VirtualNetworkMember member : networkService.getMembersOfNetwork(networkId)) {
            if (!member.getUserId().equals(identity)) {
                sendAll(sessionManager.getTargetSessions(member.getUserId(), networkId, null), offline);
            }
        }
    }


    /**
     * Routes signaling and relay packets to the target's sessions of the same lobby / Remote Play session,
     * excluding the sender's own session, Remote Play between two devices of one account
     */
    private void handlePeerToPeerRouting(WebSocketSession senderSession, SignalingMessage msg) {
        Optional<SignalingSessionManager.Registration> sender = sessionManager.getRegistration(senderSession);
        if (sender.isEmpty() || msg.getTargetId() == null) {
            return;
        }
        msg.setSenderId(sender.get().identity());
        msg.setNetworkId(sender.get().networkId());

        List<WebSocketSession> targetSessions =
                sessionManager.getTargetSessions(msg.getTargetId(), sender.get().networkId(), senderSession);
        sendAll(targetSessions, msg);
    }

    /**
     * Helper Method: Sends a chat message to all sessions of the lobby
     * @param senderSession: WebSocketSession of the sender
     * @param msg: SignalingMessage BROADCAST_CHAT
     */
    private void handleLobbyBroadcast(WebSocketSession senderSession, SignalingMessage msg) {
        Optional<SignalingSessionManager.Registration> sender = sessionManager.getRegistration(senderSession);
        if (sender.isEmpty() || sender.get().networkId() == null) {
            return;
        }
        UUID networkId = sender.get().networkId();
        msg.setSenderId(sender.get().identity());
        msg.setNetworkId(networkId);

        for (VirtualNetworkMember member : networkService.getMembersOfNetwork(networkId)) {
            if (!member.getUserId().equals(sender.get().identity())) {
                sendAll(sessionManager.getTargetSessions(member.getUserId(), networkId, senderSession), msg);
            }
        }
    }


    /**
     * Helper Method: User the handshake authenticated
     * @param session: WebSocketSession
     * @return UUID of the user, null if none
     */
    private static UUID authenticatedUser(WebSocketSession session) {
        Object user = session.getAttributes().get(SignalingAuthHandshakeInterceptor.USER_ID_ATTRIBUTE);
        return user instanceof UUID uuid ? uuid : null;
    }

    /**
     * Helper Method: Device id belongs to an online device of the user
     * @param user: UUID of the user
     * @param deviceId: String device id
     * @return true if it is one of the user
     */
    private boolean isDeviceOf(UUID user, String deviceId) {
        return onlineTracker.getOnlineDevices(user).stream().anyMatch(d -> deviceId.equals(d.deviceId()));
    }

    /**
     * Helper Method: User is member of the lobby
     * @param networkId: UUID lobby
     * @param user: UUID of the user
     * @return true if member
     */
    private boolean isMember(UUID networkId, UUID user) {
        return networkService.isMember(networkId, user);
    }

    /**
     * Lobby session, a user in one of its lobbies, as opposed to a Remote Play device session
     */
    private boolean isLobbyRegistration(UUID identity, UUID networkId) {
        return isMember(networkId, identity);
    }

    /**
     * Helper Method: Message the server sends itself
     * @param type: String message type
     * @param senderId: UUID sender shown
     * @param networkId: UUID lobby
     * @param payload: String content
     * @return SignalingMessage
     */
    private static SignalingMessage serverMessage(String type, UUID senderId, UUID networkId, String payload) {
        SignalingMessage msg = new SignalingMessage();
        msg.setType(type);
        msg.setSenderId(senderId);
        msg.setNetworkId(networkId);
        msg.setPayload(payload);
        return msg;
    }

    /**
     * Helper Method: Sends one message to many sessions
     * @param sessions: List of receivers
     * @param msg: SignalingMessage to send
     */
    private void sendAll(List<WebSocketSession> sessions, SignalingMessage msg) {
        if (sessions.isEmpty()) return;
        TextMessage text = new TextMessage(objectMapper.writeValueAsString(msg));
        for (WebSocketSession session : sessions) {
            send(session, text, msg.getType());
        }
    }

    /**
     * Helper Method: Sends a message to one session
     * @param session: WebSocketSession receiver
     * @param msg: SignalingMessage to send
     */
    private void send(WebSocketSession session, SignalingMessage msg) {
        send(session, new TextMessage(objectMapper.writeValueAsString(msg)), msg.getType());
    }

    /**
     * Helper Method: Writes a text frame, synchronized per session
     * @param session: WebSocketSession receiver
     * @param text: TextMessage to write
     * @param type: String message type for the log
     */
    private static void send(WebSocketSession session, TextMessage text, String type) {
        if (session == null || !session.isOpen()) return;
        try {
            // prevent concurrent write exceptions during heavy relay traffic
            synchronized (session) {
                session.sendMessage(text);
            }
        } catch (IOException | IllegalStateException e) {
            log.warn("Failed to send {} on session {}: {}", type, session.getId(), e.getMessage());
        }
    }

    /**
     * Helper Method: Closes a session, ignores errors
     * @param session: WebSocketSession to close
     * @param status: CloseStatus to send
     */
    private static void closeQuietly(WebSocketSession session, CloseStatus status) {
        try {
            session.close(status);
        } catch (IOException ignored) {
            // already closed
        }
    }
}
