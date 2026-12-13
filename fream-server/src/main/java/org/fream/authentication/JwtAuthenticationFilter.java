package org.fream.authentication;

import org.fream.permission.PermissionService;
import org.fream.user.UserRepository;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.springframework.context.annotation.Lazy;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

/**
 * Authentication Filter Component
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtUtils jwtUtils;
    private final UserRepository userRepository;
    private final PermissionService permissions;

    public JwtAuthenticationFilter(JwtUtils jwtUtils, UserRepository userRepository, @Lazy PermissionService permissions) {
        this.jwtUtils = jwtUtils;
        this.userRepository = userRepository;
        this.permissions = permissions;
    }

    /**
     * Helper Method to get current authenticated Username
     * @return Username String
     * @throws IllegalStateException if no Logged-In User is found
     */
    public String getCurrentUsername() throws IllegalStateException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();

        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())) {
            return auth.getName();
        }

        throw new IllegalStateException("No logged in user Found!");
    }

    /**
     * Request attribute holding the user id this filter verified for the request
     */
    private static final String VERIFIED_USER_ID_ATTRIBUTE = JwtAuthenticationFilter.class.getName() + ".userId";

    /**
     * Helper Method to get current authenticated UUID
     * @param request: HttpServletRequest
     * @return UUID
     * @throws IllegalStateException if no Logged-In User is found
     */
    public UUID getCurrentUserUUID(HttpServletRequest request) throws IllegalStateException {
        // already checked for this request, token valid and user exists
        if (request.getAttribute(VERIFIED_USER_ID_ATTRIBUTE) instanceof UUID verified) {
            return verified;
        }
        String token = extractToken(request);

        if (token != null && jwtUtils.validateToken(token)) {
            UUID userId = jwtUtils.extractUserId(token);

            if (userRepository.existsById(userId) && !permissions.effective(userId).locked()) {
                return userId;
            }
        }

        throw new IllegalStateException("Invalid or missing token!");
    }

    /**
     * Internal Filter Method for checking authentication state
     * @param request: HttpServletRequest
     * @param response: HttpServletResponse
     * @param filterChain: FilterChain
     * @throws ServletException: on error while filter
     * @throws IOException: on error while filter
     */
    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain)
            throws ServletException, IOException {

        // Get token from Request
        String token = extractToken(request);

        // Check if token is present
        if (token != null) {
            try {
                // Validate token
                if (jwtUtils.validateToken(token)) {
                    // Token still valid
                    // Get UUID from token
                    UUID userId = jwtUtils.extractUserId(token);

                    // rights looked up now, not from the token, changes and locks apply at once
                    PermissionService.Effective effective = permissions.effective(userId);
                    if (!effective.exists()) {
                        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                        return;
                    }
                    if (effective.locked()) {
                        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                        response.setContentType("application/json");
                        response.getWriter().write("{\"status\":403,\"error\":\"" + effective.lockCode()
                                + "\",\"message\":\"" + effective.lockMessage() + "\"}");
                        return;
                    }

                    request.setAttribute(VERIFIED_USER_ID_ATTRIBUTE, userId);

                    String username = jwtUtils.extractUsername(token);
                    List<SimpleGrantedAuthority> authorities = new java.util.ArrayList<>();
                    effective.allowed().forEach(p -> authorities.add(new SimpleGrantedAuthority(p)));
                    if (effective.admin()) {
                        authorities.add(new SimpleGrantedAuthority("ADMIN"));
                    }

                    UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                            username, null, authorities);

                    // Set Security Context to Authentication Object
                    SecurityContextHolder.getContext().setAuthentication(auth);
                }
            } catch (JwtException e) {
                // Set Status to Unauthorized if something went wrong
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    /**
     * Helper Method for extracting the Token from HttpServletRequest
     * @param request: HttpServletRequest
     * @return token as String
     */
    private String extractToken(HttpServletRequest request) {
        // Get Authentication Header String
        String authHeader = request.getHeader("Authorization");

        // Default Case: "Bearer <token>"
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            // Return authHeader without "Bearer "
            return authHeader.substring(7);
        // Fallback for Streams or Sockets: Look for token from URL Parameters
        } else if (request.getParameterMap().containsKey("token")) {
            return request.getParameter("token");
        }

        // Returns null if no token was found
        return null;
    }
}