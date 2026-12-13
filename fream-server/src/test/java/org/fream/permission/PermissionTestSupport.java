package org.fream.permission;

import org.fream.user.UserEntity;
import org.fream.user.UserRepository;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Builds roles and users directly in the database, no escalation checks: the tests set the scene
 */
class PermissionTestSupport {

    final RoleRepository roles;
    final UserRepository users;
    final PermissionService permissions;

    PermissionTestSupport(RoleRepository roles, UserRepository users, PermissionService permissions) {
        this.roles = roles;
        this.users = users;
        this.permissions = permissions;
    }

    /**
     * Helper Method: Stored role
     * @param name: String role name
     * @param priority: int priority
     * @param followsDefaults: boolean uses the defaults of rights
     * @param grants: Map<String, Grant> grants of the role
     * @param limits: Map<String, Long> limits of the role
     * @return RoleEntity role
     */
    RoleEntity role(String name, int priority, boolean followsDefaults, Map<String, Grant> grants, Map<String, Long> limits) {
        RoleEntity role = new RoleEntity();
        role.setName(name + "-" + UUID.randomUUID().toString().substring(0, 6));
        role.setPriority(priority);
        role.setFollowsDefaults(followsDefaults);
        role.getGrants().putAll(grants);
        role.getLimits().putAll(limits);
        role = roles.save(role);
        permissions.invalidateAll();
        return role;
    }

    /**
     * Helper Method: Default user role
     * @return RoleEntity role
     */
    RoleEntity userRole() {
        return roles.findByNameIgnoreCase(RoleService.USER_ROLE_NAME).orElseThrow();
    }

    /**
     * Helper Method: Admin role
     * @return RoleEntity role
     */
    RoleEntity adminRole() {
        return roles.findByAdminRoleTrue().orElseThrow();
    }

    /**
     * Helper Method: Stored user with manual roles
     * @param userRoles: RoleEntity array roles
     * @return UserEntity user
     */
    UserEntity user(RoleEntity... userRoles) {
        UserEntity user = new UserEntity();
        user.setUsername("p-" + UUID.randomUUID().toString().substring(0, 8));
        for (RoleEntity r : userRoles) {
            user.getRoleAssignments().add(new RoleAssignment(r.getId(), RoleAssignment.MANUAL));
        }
        user = users.save(user);
        permissions.invalidateAll();
        return user;
    }

    /**
     * Helper Method: Sets personal adjustments
     * @param user: UserEntity user
     * @param grants: Map<String, Grant> personal grants
     * @param limits: Map<String, Long> personal limits
     * @return UserEntity saved user
     */
    UserEntity personal(UserEntity user, Map<String, Grant> grants, Map<String, Long> limits) {
        user.getPersonalGrants().putAll(grants);
        user.getPersonalLimits().putAll(limits);
        user = users.save(user);
        permissions.invalidateAll();
        return user;
    }

    /**
     * Helper Method: Allowed rights of a user
     * @param user: UserEntity user
     * @return Set of right keys
     */
    Set<String> allowed(UserEntity user) {
        return permissions.effective(user.getId()).allowed();
    }

    /**
     * Free priority, unique column, base up to base + 99 stay free
     * @return int priority
     */
    static int prio() {
        return TestPriorities.block();
    }

    /**
     * Helper Method: Free priority above the user role
     * @return int priority
     */
    int aboveUser() {
        return TestPriorities.freeAbove(roles, userRole().getPriority());
    }

    /**
     * Helper Method: Free priority below the user role
     * @return int priority
     */
    int belowUser() {
        return TestPriorities.freeBelow(roles, userRole().getPriority());
    }
}
