package org.fream.features.multiplayer;

import org.fream.authentication.JwtAuthenticationFilter;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.util.Map;
import java.util.UUID;

/**
 * Authenticates the signaling WebSocket at the handshake, JWT as Bearer header or token parameter
 * User id stored in the session attributes under USER_ID_ATTRIBUTE
 * Handler derives every sender identity from it instead of trusting ids inside the messages
 */
@Slf4j
@Component
public class SignalingAuthHandshakeInterceptor implements HandshakeInterceptor {

    public static final String USER_ID_ATTRIBUTE = "fream.signaling.userId";

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public SignalingAuthHandshakeInterceptor(JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    /**
     * Checks the JWT and stores the user id
     * @param request: ServerHttpRequest of the handshake
     * @param response: ServerHttpResponse of the handshake
     * @param wsHandler: WebSocketHandler target
     * @param attributes: Map session attributes
     * @return true if authenticated
     */
    @Override
    public boolean beforeHandshake(@NonNull ServerHttpRequest request, @NonNull ServerHttpResponse response,
                                   @NonNull WebSocketHandler wsHandler, @NonNull Map<String, Object> attributes) {
        if (request instanceof ServletServerHttpRequest servletRequest) {
            try {
                UUID userId = jwtAuthenticationFilter.getCurrentUserUUID(servletRequest.getServletRequest());
                attributes.put(USER_ID_ATTRIBUTE, userId);
                return true;
            } catch (IllegalStateException e) {
                log.info("Rejected signaling WebSocket from {}: {}", request.getRemoteAddress(), e.getMessage());
            }
        }
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        return false;
    }

    /**
     * Nothing to do after the handshake
     */
    @Override
    public void afterHandshake(@NonNull ServerHttpRequest request, @NonNull ServerHttpResponse response,
                               @NonNull WebSocketHandler wsHandler, @Nullable Exception exception) {
    }
}
