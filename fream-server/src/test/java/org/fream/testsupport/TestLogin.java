package org.fream.testsupport;

import org.fream.authentication.JwtUtils;
import org.fream.permission.PermissionService;
import org.fream.permission.RoleService;
import org.fream.user.UserEntity;
import org.fream.user.UserRepository;
import org.springframework.context.ApplicationContext;

import java.util.UUID;

/**
 * A real user with the default roles of new users and a real token, for tests against a running server
 */
public final class TestLogin {

    private TestLogin() {
    }

    /**
     * Logged in test user
     * @param userId: UUID user id
     * @param token: String JWT
     */
    public record Login(UUID userId, String token) {
        /**
         * Authorization header value
         * @return String Bearer token
         */
        public String header() {
            return "Bearer " + token;
        }
    }

    /**
     * Creates a user with default roles and a token
     * @param context: ApplicationContext server context
     * @return Login login
     */
    public static Login newUser(ApplicationContext context) {
        UserRepository users = context.getBean(UserRepository.class);
        UserEntity user = new UserEntity();
        user.setUsername("t-" + UUID.randomUUID().toString().substring(0, 8));
        context.getBean(RoleService.class).assignDefaultRoles(user);
        user = users.save(user);
        context.getBean(PermissionService.class).invalidateAll();
        JwtUtils jwt = context.getBean(JwtUtils.class);
        return new Login(user.getId(), jwt.generateToken(user.getId(), user.getUsername(), jwt.getExpirationTime()));
    }
}
