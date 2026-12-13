package org.fream.authentication;

import org.fream.user.User;
import org.fream.user.UserServiceInternal;
import org.fream.user.dto.UserForm;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

/**
 * Rest Controller for Authentication
 */
@RestController
@RequestMapping("/api")
public class AuthController {

    private final UserServiceInternal userService;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtils jwtUtils;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final org.fream.permission.PermissionService permissions;
    private final org.fream.settings.SettingsServiceInterface settings;

    /**
     * Setting, new users may register with name and password, SSO has its own switch per provider
     */
    public static final String REGISTRATION_ENABLED = "registration_enabled";

    public AuthController(UserServiceInternal userService,
                          PasswordEncoder passwordEncoder,
                          JwtUtils jwtUtils,
                          JwtAuthenticationFilter jwtAuthenticationFilter,
                          org.fream.permission.PermissionService permissions,
                          org.fream.settings.SettingsServiceInterface settings) {
        this.userService = userService;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtils = jwtUtils;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.permissions = permissions;
        this.settings = settings;
    }

    /**
     * Registration with name and password allowed
     * @return true unless the setting is false
     */
    public boolean registrationEnabled() {
        return !"false".equalsIgnoreCase(settings.getSettingValueByKeyOr(REGISTRATION_ENABLED, "true").trim());
    }

    /**
     * Endpoint for checking if a Server a Fream Instance
     *
     * @return ResponseEntity 200 with static String: "Valid Fream Backend Server"
     */
    @GetMapping("/valid")
    public ResponseEntity<?> validFream() {
        return ResponseEntity.ok("Valid Fream Backend Server");
    }

    /**
     * Endpoint for checking if a User Login is Valid
     *
     * @return Response Entity 200 with status: valid if isAuthenticated is passed
     */
    @GetMapping("/auth/validate")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> validate() {
        return ResponseEntity.ok(Map.of("status", "valid"));
    }

    /**
     * Endpoint for the login form of the client, whether a username is taken, the form then offers log in instead of register
     * @param username: String typed in the form
     * @return ResponseEntity 200 with exists true or false
     */
    @GetMapping("/auth/exists")
    public ResponseEntity<?> usernameExists(@RequestParam String username) {
        String name = username == null ? "" : username.trim();
        boolean exists = !name.isEmpty() && userService.findByUsername(name).isPresent();
        return ResponseEntity.ok(Map.of("exists", exists, "registrationEnabled", registrationEnabled()));
    }

    /**
     * Endpoint to register a new User
     *
     * @param userForm: contains Username and Password
     * @return ResponseEntity with Registration Status
     */
    @PostMapping("/auth/register")
    public ResponseEntity<?> register(@RequestBody UserForm userForm) {
        if (!registrationEnabled()) {
            return ResponseEntity.status(403).body(Map.of("error", "REGISTRATION_DISABLED",
                    "message", "Registration is disabled on this server"));
        }
        if (userForm == null || userForm.username() == null || userForm.username().isBlank()
                || userForm.password() == null || userForm.password().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "INVALID_FORM", "message", "Username and password are required"));
        }
        // Check if Username is already taken
        if (userService.findByUsername(userForm.username()).isEmpty()) {
            // Create new User
            userService.registerUser(userForm);
            return ResponseEntity.ok(Map.of("message", "Registration successfully"));
        } else {
            return ResponseEntity.status(401).body("Username already taken");
        }
    }

    /**
     * Endpoint to log in to an existing User
     *
     * @param userForm: contains Username and Password
     * @return ResponseEntity with log in state
     */
    @PostMapping("/auth/login")
    public ResponseEntity<?> login(@RequestBody UserForm userForm) {
        // Search for User by Username from UserForm
        Optional<? extends User> optUser = userService.findByUsername(userForm.username());
        String error = "Wrong password or username";

        // User exists?
        if (optUser.isEmpty()) {
            return ResponseEntity.status(401).body(error);
        }

        // Get User Object
        User user = optUser.get();

        // No SSO Accounts here
        if (user.isSsoAccount()) {
            return ResponseEntity.status(401).body(error);
        }

        // Check if Password is correct
        if (userForm.password() != null && passwordEncoder.matches(userForm.password(), user.getEncPassword())) {
            // locked, said only after the right password, no hint for guessers
            org.fream.permission.PermissionService.Effective effective = permissions.effective(user.getId());
            if (effective.locked()) {
                return ResponseEntity.status(403).body(Map.of("error", effective.lockCode(), "message", effective.lockMessage()));
            }
            // Valid Login Params
            // Create Log In Token
            long expiresAt = jwtUtils.getExpirationTime();
            String token = jwtUtils.generateToken(user.getId(), user.getUsername(), expiresAt);

            // Send Log In token to now authenticated User
            return ResponseEntity.ok(Map.of(
                    "token", token,
                    "expiresAt", expiresAt,
                    "userId", user.getId().toString()
            ));
        } else {
            // False Password
            return ResponseEntity.status(401).body(error);
        }
    }

    /**
     * Endpoint for User to get unique User ID
     *
     * @param request: HttpServletRequest Object
     * @return ResponseEntity with current UUID
     */
    @GetMapping("/auth/currentID")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> getCurrentID(HttpServletRequest request) {
        return ResponseEntity.ok(jwtAuthenticationFilter.getCurrentUserUUID(request));
    }
}
