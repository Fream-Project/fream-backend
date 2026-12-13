package org.fream.config;

import org.fream.features.multiplayer.SignalingAuthHandshakeInterceptor;
import org.fream.features.multiplayer.SignalingWebSocketHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

/**
 * WebSocket of the multiplayer signaling
 */
@Configuration
@EnableWebSocket
public class SignalingWebSocketConfig implements WebSocketConfigurer {

    private final SignalingWebSocketHandler signalingWebSocketHandler;
    private final SignalingAuthHandshakeInterceptor signalingAuthHandshakeInterceptor;

    /**
     * Browser origins allowed to open the socket, app.cors.allowed-origins, the native client sends no origin
     */
    private final String[] allowedOrigins;

    public SignalingWebSocketConfig(SignalingWebSocketHandler signalingWebSocketHandler,
                                    SignalingAuthHandshakeInterceptor signalingAuthHandshakeInterceptor,
                                    @Value("${app.cors.allowed-origins}") String[] allowedOrigins) {
        this.signalingWebSocketHandler = signalingWebSocketHandler;
        this.signalingAuthHandshakeInterceptor = signalingAuthHandshakeInterceptor;
        this.allowedOrigins = allowedOrigins;
    }

    /**
     * Registers the signaling socket with auth handshake
     * @param registry: WebSocketHandlerRegistry of Spring
     */
    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(signalingWebSocketHandler, "/api/ws/signaling")
                .addInterceptors(signalingAuthHandshakeInterceptor)
                .setAllowedOriginPatterns(allowedOrigins);
    }

    /**
     * Socket container with larger buffers
     * @return ServletServerContainerFactoryBean
     */
    @Bean
    @Profile("!test")
    public ServletServerContainerFactoryBean createWebSocketContainer() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        // large buffer for layer 2 MTU frames and voice packets
        container.setMaxTextMessageBufferSize(65536);
        container.setMaxBinaryMessageBufferSize(65536);
        return container;
    }
}