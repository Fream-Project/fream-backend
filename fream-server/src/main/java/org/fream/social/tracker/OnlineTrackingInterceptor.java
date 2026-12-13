package org.fream.social.tracker;

import org.fream.authentication.JwtAuthenticationFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Objects;
import java.util.UUID;

/**
 * Interceptor for tracking online users and active devices
 */
@Component
public class OnlineTrackingInterceptor implements HandlerInterceptor {

    private final OnlineTrackerInterface onlineTracker;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public OnlineTrackingInterceptor(OnlineTrackerInterface onlineTracker, JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.onlineTracker = onlineTracker;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    /**
     * Marks the user of the request as online
     * @param request: HttpServletRequest
     * @param response: HttpServletResponse
     * @param handler: Object endpoint
     * @return true always
     */
    @Override
    public boolean preHandle(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                             @NonNull Object handler) {

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();

        if (auth != null && auth.isAuthenticated() && !Objects.equals(auth.getPrincipal(), "anonymousUser")) {
            UUID userId = jwtAuthenticationFilter.getCurrentUserUUID(request);
            String deviceId = request.getHeader("X-Fream-Device-Id");
            String deviceName = request.getHeader("X-Fream-Device-Name");

            if (deviceId != null && !deviceId.isBlank()) {
                onlineTracker.touchDevice(userId, deviceId, deviceName);
            } else {
                onlineTracker.setOnline(userId);
            }
        }

        return true;
    }
}