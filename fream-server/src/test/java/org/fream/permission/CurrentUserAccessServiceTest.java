package org.fream.permission;

import org.fream.authentication.JwtAuthenticationFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Plugins ask who is calling: only inside a request with a verified login
 */
class CurrentUserAccessServiceTest {

    private final JwtAuthenticationFilter auth = mock(JwtAuthenticationFilter.class);
    private final CurrentUserAccessService service = new CurrentUserAccessService(
            new org.springframework.beans.factory.support.StaticListableBeanFactory(java.util.Map.of("auth", auth))
                    .getBeanProvider(JwtAuthenticationFilter.class));

    /**
     * Cleanup after each test
     */
    @AfterEach
    void clear() {
        RequestContextHolder.resetRequestAttributes();
    }

    /**
     * Outside a request there is nobody
     */
    @Test
    void outsideARequestThereIsNobody() {
        assertEquals(Optional.empty(), service.currentUserId());
    }

    /**
     * Inside a request the verified user
     */
    @Test
    void insideARequestTheVerifiedUser() {
        UUID user = UUID.randomUUID();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
        when(auth.getCurrentUserUUID(any(HttpServletRequest.class))).thenReturn(user);
        assertEquals(Optional.of(user), service.currentUserId());
    }

    /**
     * Without login nobody
     */
    @Test
    void withoutLoginNobody() {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
        when(auth.getCurrentUserUUID(any(HttpServletRequest.class))).thenThrow(new IllegalStateException("no login"));
        assertEquals(Optional.empty(), service.currentUserId());
    }
}
