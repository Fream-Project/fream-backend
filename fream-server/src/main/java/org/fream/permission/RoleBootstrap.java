package org.fream.permission;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Start of the role system: the admin role always exists, at the very first start, no admin role yet the role USER
 * is created, follows defaults and is given to new users
 */
@Slf4j
@Component
@Order(-10)
public class RoleBootstrap implements ApplicationRunner {

    private final RoleRepository roles;
    private final PermissionService permissions;

    public RoleBootstrap(RoleRepository roles, PermissionService permissions) {
        this.roles = roles;
        this.permissions = permissions;
    }

    /**
     * Creates admin and user roles on first start
     * @param args: ApplicationArguments of the program
     */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        boolean firstStart = roles.findByAdminRoleTrue().isEmpty();
        RoleEntity admin = roles.findByAdminRoleTrue().orElseGet(() -> {
            RoleEntity role = new RoleEntity();
            role.setName(RoleService.ADMIN_ROLE_NAME);
            role.setDescription("Every right, no limits. Cannot be changed.");
            role.setPriority(RoleService.ADMIN_PRIORITY);
            role.setAdminRole(true);
            return roles.save(role);
        });
        if (firstStart) {
            RoleEntity user = roles.findByNameIgnoreCase(RoleService.USER_ROLE_NAME).orElseGet(() -> {
                RoleEntity role = new RoleEntity();
                role.setName(RoleService.USER_ROLE_NAME);
                role.setDescription("Normal users: every right that is granted by default.");
                role.setPriority(100);
                role.setFollowsDefaults(true);
                role.setAssignToNewUsers(true);
                return roles.save(role);
            });
            log.info("[Roles] created the roles {} and {}", admin.getName(), user.getName());
        }
        permissions.invalidateAll();
    }
}
