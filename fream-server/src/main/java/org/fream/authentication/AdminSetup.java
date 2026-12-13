package org.fream.authentication;

import org.fream.user.UserEntity;
import org.fream.user.UserServiceInterface;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.fream.user.UserService.generateRandomPassword;

/**
 * Creates an admin account on startup if none exists or the program runs with --resetAdmin
 * E.g, java -jar fream-0.7.0.jar --resetAdmin, in IntelliJ as program argument
 * New password printed to the terminal once
 */
@Slf4j
@Component
@org.springframework.core.annotation.Order(0)
public class AdminSetup implements ApplicationRunner {

    /**
     * Program option giving the user admin a new random password and the ADMIN role
     */
    public static final String RESET_OPTION = "resetAdmin";

    private final UserServiceInterface userService;
    private final PasswordEncoder passwordEncoder;
    private final org.fream.permission.RoleService roleService;
    private final org.fream.permission.PermissionService permissions;

    public AdminSetup(UserServiceInterface userService, PasswordEncoder passwordEncoder,
                      org.fream.permission.RoleService roleService,
                      org.fream.permission.PermissionService permissions) {
        this.userService = userService;
        this.passwordEncoder = passwordEncoder;
        this.roleService = roleService;
        this.permissions = permissions;
    }

    /**
     * Creates or resets the admin on startup
     * @param args: ApplicationArguments of the program
     */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        boolean reset = args.containsOption(RESET_OPTION);
        if (!reset && !roleService.admins().isEmpty()) {
            return;
        }
        String rawPassword = generateRandomPassword(16);

        // user admin gets the new password, created if missing
        UserEntity admin = userService.findByUsername("admin")
                .filter(UserEntity.class::isInstance)
                .map(UserEntity.class::cast)
                .orElseGet(UserEntity::new);
        admin.setUsername("admin");
        admin.setEncPassword(passwordEncoder.encode(rawPassword));
        // reset admin can log in again, manual admin role, no personal lock, password login
        UUID adminRoleId = roleService.adminRole().getId();
        if (admin.getRoleAssignments().stream().noneMatch(a -> a.roleId().equals(adminRoleId) && a.manual())) {
            admin.getRoleAssignments().add(new org.fream.permission.RoleAssignment(adminRoleId,
                    org.fream.permission.RoleAssignment.MANUAL));
        }
        admin.getPersonalGrants().remove(org.fream.permission.CorePermissions.ACCOUNT_LOGIN);
        admin.setSsoAccount(false);
        userService.save(admin);
        permissions.invalidateAll();

        // Printed to the terminal, not logged: the password must not stay in log files
        System.out.println("\n--- Admin Account " + (reset ? "Reset (--" + RESET_OPTION + ")" : "Created") + " ---");
        System.out.println(">>> User: admin");
        System.out.println(">>> Password: " + rawPassword);
        System.out.println("--- !!! You should change it !!! ---\n");
    }
}
