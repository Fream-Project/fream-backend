package org.fream.permission;

import org.fream.authentication.JwtAuthenticationFilter;
import org.fream.plugin.CurrentUserAccess;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Optional;
import java.util.UUID;

/**
 * {@link CurrentUserAccess} for plugins: the user the authentication filter verified for this request
 */
@Service
public class CurrentUserAccessService implements CurrentUserAccess {

    private final org.springframework.beans.factory.ObjectProvider<JwtAuthenticationFilter> auth;

    public CurrentUserAccessService(org.springframework.beans.factory.ObjectProvider<JwtAuthenticationFilter> auth) {
        this.auth = auth;
    }

    /**
     * Logged in user of the current request
     * @return Optional user id, empty outside a request or without login
     */
    @Override
    public Optional<UUID> currentUserId() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs)) {
            return Optional.empty();
        }
        try {
            return Optional.of(auth.getObject().getCurrentUserUUID(attrs.getRequest()));
        } catch (IllegalStateException e) {
            return Optional.empty();
        }
    }
}
