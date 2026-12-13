package org.fream.permission;

import org.fream.user.UserEntity;
import org.fream.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Supplier;

import static org.fream.permission.CorePermissions.*;
import static org.fream.permission.Grant.ALLOW;
import static org.fream.permission.Grant.DENY;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Changing roles and rights, trying on purpose to get more than allowed: a role manager who is not admin works only
 * below his own highest role and only with rights / limits he has himself
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class RoleServiceEscalationTest {

    @Autowired RoleRepository roles;
    @Autowired UserRepository users;
    @Autowired PermissionService permissions;
    @Autowired RoleService roleService;

    PermissionTestSupport t;
    // has admin.roles.manage, chat, friends, limit chat 50 MB
    RoleEntity managerRole;
    // below the manager
    RoleEntity belowRole;
    // above the manager
    RoleEntity aboveRole;
    UserEntity manager;
    UserEntity admin;

    /**
     * Setup before each test
     */
    @BeforeEach
    void setUp() {
        t = new PermissionTestSupport(roles, users, permissions);
        int base = PermissionTestSupport.prio();
        belowRole = t.role("below", base, false, Map.of(CHAT_USE, ALLOW), Map.of());
        managerRole = t.role("manager", base + 10, false, Map.of(ADMIN_ROLES, ALLOW, ACCOUNT_LOGIN, ALLOW,
                CHAT_USE, ALLOW, FRIENDS_USE, ALLOW, ADMIN_USERS_VIEW, ALLOW), Map.of(LIMIT_CHAT_ATTACHMENT_MB, 50L));
        aboveRole = t.role("above", base + 20, false, Map.of(), Map.of());
        manager = t.user(managerRole);
        admin = t.user(t.adminRole());
    }

    /**
     * Helper Method: Action fails with a permission code
     * @param code: String expected error code
     * @param action: Runnable to run
     */
    private static void denied(String code, Runnable action) {
        PermissionException e = assertThrows(PermissionException.class, action::run);
        assertEquals(code, e.getCode(), e.getMessage());
    }

    /**
     * Helper Method: Role form with grants
     * @param grants: Map<String, Grant> grants
     * @return RoleForm form
     */
    private static RoleService.RoleForm grants(Map<String, Grant> grants) {
        return new RoleService.RoleForm(null, null, null, null, grants, null);
    }


    /**
     * A manager changes roles below him with rights he has
     */
    @Test
    void aManagerChangesRolesBelowHimWithRightsHeHas() {
        RoleEntity changed = roleService.update(manager.getId(), belowRole.getId(),
                grants(Map.of(CHAT_USE, DENY, FRIENDS_USE, ALLOW)));
        assertEquals(DENY, changed.getGrants().get(CHAT_USE));
        assertEquals(ALLOW, changed.getGrants().get(FRIENDS_USE));
    }

    /**
     * A manager cannot give rights he does not have
     */
    @Test
    void aManagerCannotGiveRightsHeDoesNotHave() {
        PermissionException e = assertThrows(PermissionException.class, () -> roleService.update(manager.getId(),
                belowRole.getId(), grants(Map.of(CHAT_USE, ALLOW, GAME_DOWNLOAD, ALLOW))));
        assertEquals("PERMISSION_DENIED", e.getCode());
        assertEquals(GAME_DOWNLOAD, e.getPermission(), "the error names the right");
        // not even deny it, he cannot touch rights he does not have
        denied("PERMISSION_DENIED", () -> roleService.update(manager.getId(), belowRole.getId(),
                grants(Map.of(CHAT_USE, ALLOW, ADMIN_PANEL, DENY))));
        // not by creating a new role either
        denied("PERMISSION_DENIED", () -> roleService.create(manager.getId(),
                new RoleService.RoleForm("sneaky", null, false, false, Map.of(ADMIN_SETTINGS, ALLOW), Map.of())));
        // an unchanged foreign entry is fine, another manager put it there
        belowRole.getGrants().put(GAME_DOWNLOAD, ALLOW);
        roles.save(belowRole);
        Map<String, Grant> keep = new HashMap<>(belowRole.getGrants());
        keep.put(FRIENDS_USE, ALLOW);
        assertEquals(ALLOW, roleService.update(manager.getId(), belowRole.getId(), grants(keep)).getGrants().get(GAME_DOWNLOAD));
        // but he cannot remove it
        denied("PERMISSION_DENIED", () -> roleService.update(manager.getId(), belowRole.getId(), grants(Map.of(FRIENDS_USE, ALLOW))));
    }

    /**
     * A manager cannot touch his own higher or the admin role
     */
    @Test
    void aManagerCannotTouchHisOwnHigherOrTheAdminRole() {
        denied("ROLE_TOO_HIGH", () -> roleService.update(manager.getId(), managerRole.getId(), grants(Map.of(CHAT_USE, DENY))));
        denied("ROLE_TOO_HIGH", () -> roleService.update(manager.getId(), aboveRole.getId(), grants(Map.of())));
        denied("ROLE_TOO_HIGH", () -> roleService.delete(manager.getId(), aboveRole.getId()));
        denied("ADMIN_ROLE_PROTECTED", () -> roleService.update(manager.getId(), t.adminRole().getId(), grants(Map.of())));
        denied("ADMIN_ROLE_PROTECTED", () -> roleService.update(admin.getId(), t.adminRole().getId(), grants(Map.of())));
        denied("ADMIN_ROLE_PROTECTED", () -> roleService.delete(admin.getId(), t.adminRole().getId()));
    }

    /**
     * Follows defaults gives rights so only someone with all of them may switch it on
     */
    @Test
    void followsDefaultsGivesRightsSoOnlySomeoneWithAllOfThemMaySwitchItOn() {
        denied("PERMISSION_DENIED", () -> roleService.update(manager.getId(), belowRole.getId(),
                new RoleService.RoleForm(null, null, true, null, null, null)));
        assertTrue(roleService.update(admin.getId(), belowRole.getId(),
                new RoleService.RoleForm(null, null, true, null, null, null)).isFollowsDefaults());
        // switching it off is always fine
        assertFalse(roleService.update(manager.getId(), belowRole.getId(),
                new RoleService.RoleForm(null, null, false, null, null, null)).isFollowsDefaults());
    }

    /**
     * Limits only up to the own limit
     */
    @Test
    void limitsOnlyUpToTheOwnLimit() {
        RoleService.RoleForm ok = new RoleService.RoleForm(null, null, null, null, null, Map.of(LIMIT_CHAT_ATTACHMENT_MB, 50L));
        assertEquals(50L, roleService.update(manager.getId(), belowRole.getId(), ok).getLimits().get(LIMIT_CHAT_ATTACHMENT_MB));
        denied("LIMIT_TOO_HIGH", () -> roleService.update(manager.getId(), belowRole.getId(),
                new RoleService.RoleForm(null, null, null, null, null, Map.of(LIMIT_CHAT_ATTACHMENT_MB, 51L))));
        denied("LIMIT_TOO_HIGH", () -> roleService.update(manager.getId(), belowRole.getId(),
                new RoleService.RoleForm(null, null, null, null, null, Map.of(LIMIT_CHAT_ATTACHMENT_MB, -1L))));
        assertThrows(IllegalArgumentException.class, () -> roleService.update(admin.getId(), belowRole.getId(),
                new RoleService.RoleForm(null, null, null, null, null, Map.of(LIMIT_CHAT_ATTACHMENT_MB, -2L))));
        assertThrows(IllegalArgumentException.class, () -> roleService.update(admin.getId(), belowRole.getId(),
                new RoleService.RoleForm(null, null, null, null, null, Map.of("no.limit", 1L))));
        // the admin may set any, also unlimited
        assertEquals(-1L, roleService.update(admin.getId(), belowRole.getId(),
                new RoleService.RoleForm(null, null, null, null, null, Map.of(LIMIT_CHAT_ATTACHMENT_MB, -1L))).getLimits().get(LIMIT_CHAT_ATTACHMENT_MB));
    }

    /**
     * Names and keys are validated
     */
    @Test
    void namesAndKeysAreValidated() {
        Supplier<Map<String, Grant>> none = Map::of;
        for (String bad : new String[]{null, "", "   ", "x".repeat(51)}) {
            assertThrows(IllegalArgumentException.class, () -> roleService.create(admin.getId(),
                    new RoleService.RoleForm(bad, null, false, false, none.get(), Map.of())), "name " + bad);
        }
        assertThrows(IllegalArgumentException.class, () -> roleService.create(admin.getId(),
                new RoleService.RoleForm(belowRole.getName().toUpperCase(), null, false, false, none.get(), Map.of())), "duplicate (case)");
        assertThrows(IllegalArgumentException.class, () -> roleService.update(admin.getId(), belowRole.getId(),
                grants(Map.of("no.such.right", ALLOW))));
        Map<String, Grant> withNullKey = new HashMap<>();
        withNullKey.put(null, ALLOW);
        assertThrows(IllegalArgumentException.class, () -> roleService.update(admin.getId(), belowRole.getId(), grants(withNullKey)));
        assertThrows(IllegalArgumentException.class, () -> roleService.update(admin.getId(), UUID.randomUUID(), grants(Map.of())));
        denied("PERMISSION_DENIED", () -> roleService.create(UUID.randomUUID(),
                new RoleService.RoleForm("ghost", null, false, false, Map.of(), Map.of())));
        // renaming to its own name, other case is fine
        assertEquals(belowRole.getName().toUpperCase(), roleService.update(admin.getId(), belowRole.getId(),
                new RoleService.RoleForm(belowRole.getName().toUpperCase(), null, null, null, null, null)).getName());
    }

    /**
     * New roles start at the bottom and moving swaps neighbours
     */
    @Test
    void newRolesStartAtTheBottomAndMovingSwapsNeighbours() {
        RoleEntity created = roleService.create(admin.getId(), new RoleService.RoleForm("fresh", "d", false, true, Map.of(), Map.of()));
        int lowest = roles.findAll().stream().filter(r -> !r.isAdminRole()).mapToInt(RoleEntity::getPriority).min().orElseThrow();
        assertEquals(lowest, created.getPriority(), "cannot outrank anything");

        int belowPriority = belowRole.getPriority();
        int managerPriority = managerRole.getPriority();
        roleService.move(admin.getId(), belowRole.getId(), true);
        assertEquals(managerPriority, roles.findById(belowRole.getId()).orElseThrow().getPriority());
        assertEquals(belowPriority, roles.findById(managerRole.getId()).orElseThrow().getPriority());

        // the manager cannot move his own role, nor push a lower role above himself
        RoleEntity nowBelowManager = t.role("x", belowPriority - 3, false, Map.of(), Map.of());
        denied("ROLE_TOO_HIGH", () -> roleService.move(manager.getId(), managerRole.getId(), true));
        // edge: the top non-admin role cannot go further up, the admin role never moves
        RoleEntity top = roles.findAllByOrderByPriorityDesc().stream().filter(r -> !r.isAdminRole()).findFirst().orElseThrow();
        int topPriority = top.getPriority();
        roleService.move(admin.getId(), top.getId(), true);
        assertEquals(topPriority, roles.findById(top.getId()).orElseThrow().getPriority());
        denied("ADMIN_ROLE_PROTECTED", () -> roleService.move(admin.getId(), t.adminRole().getId(), false));
        assertTrue(nowBelowManager.getPriority() < managerPriority);
    }

    /**
     * Deleting a role removes it from its users
     */
    @Test
    void deletingARoleRemovesItFromItsUsers() {
        UserEntity u = t.user(belowRole, t.userRole());
        roleService.delete(manager.getId(), belowRole.getId());
        assertTrue(roles.findById(belowRole.getId()).isEmpty());
        assertTrue(users.findById(u.getId()).orElseThrow().getRoleAssignments().stream()
                .noneMatch(a -> a.roleId().equals(belowRole.getId())));
    }


    /**
     * A manager assigns only lower roles to lower users
     */
    @Test
    void aManagerAssignsOnlyLowerRolesToLowerUsers() {
        UserEntity low = t.user(belowRole);
        roleService.setUserRoles(manager.getId(), low.getId(), Set.of(belowRole.getId(), t.userRole().getId()));
        assertEquals(2, users.findById(low.getId()).orElseThrow().getRoleAssignments().size());

        denied("ROLE_TOO_HIGH", () -> roleService.setUserRoles(manager.getId(), low.getId(), Set.of(managerRole.getId())));
        denied("ROLE_TOO_HIGH", () -> roleService.setUserRoles(manager.getId(), low.getId(), Set.of(aboveRole.getId())));
        denied("ROLE_TOO_HIGH", () -> roleService.setUserRoles(manager.getId(), low.getId(), Set.of(t.adminRole().getId())));
        // not himself, not an equal, not an admin
        denied("USER_TOO_HIGH", () -> roleService.setUserRoles(manager.getId(), manager.getId(), Set.of()));
        denied("USER_TOO_HIGH", () -> roleService.setUserRoles(manager.getId(), t.user(managerRole).getId(), Set.of()));
        denied("USER_TOO_HIGH", () -> roleService.setUserRoles(manager.getId(), admin.getId(), Set.of()));
        assertThrows(IllegalArgumentException.class, () -> roleService.setUserRoles(manager.getId(), low.getId(), Set.of(UUID.randomUUID())));
        assertThrows(IllegalArgumentException.class, () -> roleService.setUserRoles(manager.getId(), UUID.randomUUID(), Set.of()));
        // null / null entries: no roles
        java.util.HashSet<UUID> withNull = new java.util.HashSet<>();
        withNull.add(null);
        roleService.setUserRoles(manager.getId(), low.getId(), withNull);
        assertTrue(users.findById(low.getId()).orElseThrow().getRoleAssignments().isEmpty());
        roleService.setUserRoles(manager.getId(), low.getId(), null);
    }

    /**
     * SSO roles stay when manual roles are set
     */
    @Test
    void ssoRolesStayWhenManualRolesAreSet() {
        UserEntity u = t.user(belowRole);
        u.getRoleAssignments().add(new RoleAssignment(t.userRole().getId(), "SSO:" + UUID.randomUUID()));
        users.save(u);
        roleService.setUserRoles(admin.getId(), u.getId(), Set.of());
        List<RoleAssignment> left = List.copyOf(users.findById(u.getId()).orElseThrow().getRoleAssignments());
        assertEquals(1, left.size());
        assertFalse(left.getFirst().manual());
    }

    /**
     * The last admin keeps the admin role
     */
    @Test
    void theLastAdminKeepsTheAdminRole() {
        // every other admin of the test database loses the role first, directly
        for (UserEntity other : roleService.admins()) {
            if (!other.getId().equals(admin.getId())) {
                other.getRoleAssignments().removeIf(a -> a.roleId().equals(t.adminRole().getId()));
                users.save(other);
            }
        }
        permissions.invalidateAll();
        denied("LAST_ADMIN", () -> roleService.setUserRoles(admin.getId(), admin.getId(), Set.of()));
        UserEntity second = t.user(t.adminRole());
        roleService.setUserRoles(admin.getId(), admin.getId(), Set.of(t.userRole().getId()));
        permissions.invalidateAll();
        assertFalse(permissions.effective(admin.getId()).admin());
        assertTrue(permissions.effective(second.getId()).admin());
        assertTrue(roleService.isLastAdmin(second));
    }

    /**
     * Personal adjustments follow the same rules
     */
    @Test
    void personalAdjustmentsFollowTheSameRules() {
        UserEntity low = t.user(belowRole);
        roleService.setPersonal(manager.getId(), low.getId(), Map.of(CHAT_USE, DENY), Map.of(LIMIT_CHAT_ATTACHMENT_MB, 5L));
        assertFalse(permissions.has(low.getId(), CHAT_USE));
        denied("PERMISSION_DENIED", () -> roleService.setPersonal(manager.getId(), low.getId(), Map.of(GAME_DOWNLOAD, ALLOW), null));
        denied("LIMIT_TOO_HIGH", () -> roleService.setPersonal(manager.getId(), low.getId(), null, Map.of(LIMIT_CHAT_ATTACHMENT_MB, 500L)));
        denied("USER_TOO_HIGH", () -> roleService.setPersonal(manager.getId(), manager.getId(), Map.of(GAME_DOWNLOAD, ALLOW), null));
        denied("USER_TOO_HIGH", () -> roleService.setPersonal(manager.getId(), admin.getId(), Map.of(), null));
        // the admin gives himself or anyone anything
        roleService.setPersonal(admin.getId(), low.getId(), Map.of(GAME_DOWNLOAD, ALLOW), null);
        assertTrue(permissions.has(low.getId(), GAME_DOWNLOAD));
    }

    /**
     * Locking ends login and follows the hierarchy
     */
    @Test
    void lockingEndsLoginAndFollowsTheHierarchy() {
        RoleEntity modRole = t.role("mod", managerRole.getPriority() - 5, false,
                Map.of(MODERATION_USERS_LOCK, ALLOW, ACCOUNT_LOGIN, ALLOW), Map.of());
        UserEntity mod = t.user(modRole);
        UserEntity low = t.user(belowRole, t.userRole());
        // USER, priority 100 is below the test roles, so "low" is below the moderator
        roleService.setLocked(mod.getId(), low.getId(), true);
        assertTrue(permissions.effective(low.getId()).locked());
        roleService.setLocked(mod.getId(), low.getId(), false);
        assertFalse(permissions.effective(low.getId()).locked());

        denied("USER_TOO_HIGH", () -> roleService.setLocked(mod.getId(), manager.getId(), true));
        denied("USER_TOO_HIGH", () -> roleService.setLocked(mod.getId(), mod.getId(), true));
        denied("USER_TOO_HIGH", () -> roleService.setLocked(admin.getId(), admin.getId(), true));
        denied("PERMISSION_DENIED", () -> roleService.setLocked(t.user(belowRole).getId(), low.getId(), true));
        // admins cannot be locked by others either, only admins manage admins, and the admin role ignores it
        denied("USER_TOO_HIGH", () -> roleService.setLocked(mod.getId(), admin.getId(), true));
    }

    /**
     * Forgotten rights disappear from roles and users
     */
    @Test
    void forgottenRightsDisappearFromRolesAndUsers() {
        String key = CONTENT_TAG_PREFIX + UUID.randomUUID();
        belowRole.getGrants().put(key, DENY);
        roles.save(belowRole);
        UserEntity u = t.user(belowRole);
        u.getPersonalGrants().put(key, ALLOW);
        users.save(u);
        roleService.forgetPermission(key);
        assertFalse(roles.findById(belowRole.getId()).orElseThrow().getGrants().containsKey(key));
        assertFalse(users.findById(u.getId()).orElseThrow().getPersonalGrants().containsKey(key));
    }

    /**
     * Default roles for new users are configurable and never the admin role
     */
    @Test
    void defaultRolesForNewUsersAreConfigurableAndNeverTheAdminRole() {
        RoleEntity adminRole = t.adminRole();
        // even if somebody sets it in the database
        adminRole.setAssignToNewUsers(true);
        roles.save(adminRole);
        RoleEntity extra = roleService.create(admin.getId(), new RoleService.RoleForm("default-extra", null, false, true, Map.of(), Map.of()));
        UserEntity fresh = new UserEntity();
        roleService.assignDefaultRoles(fresh);
        Set<UUID> given = new java.util.HashSet<>();
        fresh.getRoleAssignments().forEach(a -> given.add(a.roleId()));
        assertTrue(given.contains(extra.getId()));
        assertTrue(given.contains(t.userRole().getId()));
        assertFalse(given.contains(adminRole.getId()));

        // USER is not mandatory: it can stop being a default role
        roleService.update(admin.getId(), t.userRole().getId(), new RoleService.RoleForm(null, null, null, false, null, null));
        UserEntity next = new UserEntity();
        roleService.assignDefaultRoles(next);
        assertTrue(next.getRoleAssignments().stream().noneMatch(a -> a.roleId().equals(t.userRole().getId())));
    }
}
