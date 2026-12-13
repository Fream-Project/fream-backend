package org.fream.user.sso;

import org.fream.permission.*;
import org.fream.user.User;
import org.fream.user.UserEntity;
import org.fream.user.UserRepository;
import org.fream.user.sso.dto.SsoExternalUserInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SSO logins: groups of the provider give Fream roles, synced at every login, new users and groups as gates
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SsoRoleSyncTest {

    @Autowired SsoAccountConverterInterface converter;
    @Autowired SsoProviderRepository providers;
    @Autowired SsoAccountLinkRepository links;
    @Autowired RoleRepository roles;
    @Autowired RoleService roleService;
    @Autowired UserRepository users;
    @Autowired PermissionService permissions;

    SsoProviderEntity provider;
    RoleEntity gamers;
    RoleEntity userRole;

    /**
     * Setup before each test
     */
    @BeforeEach
    void setUp() {
        provider = new SsoProviderEntity();
        provider.setName("idp-" + UUID.randomUUID().toString().substring(0, 6));
        provider.setOpenIdEndpoint("https://idp.example");
        provider.setClientId("c");
        provider.setClientSecret("s");
        gamers = new RoleEntity();
        gamers.setName("gamers-" + UUID.randomUUID().toString().substring(0, 6));
        gamers.setPriority(TestPriorities.block());
        gamers.getGrants().put("account.login", Grant.ALLOW);
        gamers = roles.save(gamers);
        provider.getRoleMappings().add(new SsoRoleMapping("Fream-Gamers", gamers.getId()));
        provider = providers.save(provider);
        userRole = roles.findByNameIgnoreCase(RoleService.USER_ROLE_NAME).orElseThrow();
    }

    /**
     * Helper Method: SSO login with groups
     * @param subject: String external subject
     * @param groups: String array groups of the account
     * @return UserEntity user
     */
    private UserEntity login(String subject, String... groups) {
        User u = converter.convertAndSyncUser(provider, new SsoExternalUserInfo(subject, "name-" + subject, Arrays.asList(groups)));
        return users.findById(u.getId()).orElseThrow();
    }

    /**
     * Helper Method: Sources of a role assignment
     * @param u: UserEntity user
     * @param role: RoleEntity role
     * @return Set of sources
     */
    private static Set<String> sources(UserEntity u, RoleEntity role) {
        return u.getRoleAssignments().stream().filter(a -> a.roleId().equals(role.getId()))
                .map(RoleAssignment::source).collect(Collectors.toSet());
    }

    /**
     * Groups give roles and the next login takes them away
     */
    @Test
    void groupsGiveRolesAndTheNextLoginTakesThemAway() {
        String sub = UUID.randomUUID().toString();
        UserEntity u = login(sub, "fream-gamers", "other");
        assertTrue(u.isSsoAccount());
        assertEquals(Set.of(RoleAssignment.sso(provider.getId())), sources(u, gamers), "case-insensitive group, SSO source");
        assertEquals(Set.of(RoleAssignment.MANUAL), sources(u, userRole), "default role of new users");

        u = login(sub, "other");
        assertTrue(sources(u, gamers).isEmpty(), "group gone: role gone");
        assertEquals(Set.of(RoleAssignment.MANUAL), sources(u, userRole), "manual roles stay");

        // the same role given by hand stays when the group goes
        u.getRoleAssignments().add(new RoleAssignment(gamers.getId(), RoleAssignment.MANUAL));
        users.save(u);
        login(sub, "fream-gamers");
        u = login(sub);
        assertEquals(Set.of(RoleAssignment.MANUAL), sources(u, gamers));
        assertEquals(1, links.findByInternalUserId(u.getId()).size(), "one link, one user");
    }

    /**
     * New users can be forbidden while known ones still log in
     */
    @Test
    void newUsersCanBeForbiddenWhileKnownOnesStillLogIn() {
        String known = UUID.randomUUID().toString();
        login(known, "fream-gamers");
        provider.setAllowNewUsers(false);
        providers.save(provider);

        long before = users.count();
        PermissionException e = assertThrows(PermissionException.class, () -> login(UUID.randomUUID().toString(), "fream-gamers"));
        assertEquals("NEW_USERS_DISABLED", e.getCode());
        assertEquals(before, users.count(), "nobody was created");
        login(known, "fream-gamers");
    }

    /**
     * A required group keeps everyone else out also known users
     */
    @Test
    void aRequiredGroupKeepsEveryoneElseOutAlsoKnownUsers() {
        String sub = UUID.randomUUID().toString();
        // known user without group
        login(sub);
        provider.setRequireMappedGroup(true);
        providers.save(provider);
        assertEquals("NO_MAPPED_GROUP", assertThrows(PermissionException.class, () -> login(sub)).getCode());
        assertEquals("NO_MAPPED_GROUP", assertThrows(PermissionException.class, () -> login(UUID.randomUUID().toString(), "random")).getCode());
        login(sub, "FREAM-GAMERS");
    }

    /**
     * Default roles are optional per provider
     */
    @Test
    void defaultRolesAreOptionalPerProvider() {
        provider.setAssignDefaultRoles(false);
        providers.save(provider);
        // no default roles and no group: no role at all, so no login, with a clear reason
        PermissionException e = assertThrows(PermissionException.class, () -> login(UUID.randomUUID().toString()));
        assertEquals("NO_ROLE", e.getCode());
        assertTrue(e.getMessage().contains("no role"), e.getMessage());
        // with a group: only that role, no USER
        UserEntity u = login(UUID.randomUUID().toString(), "fream-gamers");
        assertTrue(sources(u, userRole).isEmpty());
        assertEquals(1, u.getRoleAssignments().size());
    }

    /**
     * Locked SSO users are refused
     */
    @Test
    void lockedSsoUsersAreRefused() {
        String sub = UUID.randomUUID().toString();
        UserEntity u = login(sub, "fream-gamers");
        u.getPersonalGrants().put("account.login", Grant.DENY);
        users.save(u);
        permissions.invalidateAll();
        assertEquals("ACCOUNT_LOCKED", assertThrows(PermissionException.class, () -> login(sub, "fream-gamers")).getCode());
    }

    /**
     * Mappings to deleted roles and empty groups are harmless
     */
    @Test
    void mappingsToDeletedRolesAndEmptyGroupsAreHarmless() {
        provider.getRoleMappings().add(new SsoRoleMapping("ghosts", UUID.randomUUID()));
        providers.save(provider);
        UserEntity u = login(UUID.randomUUID().toString(), "ghosts", null, "  fream-gamers  ");
        assertEquals(Set.of(RoleAssignment.sso(provider.getId())), sources(u, gamers), "spaces around groups ignored");
        assertEquals(2, u.getRoleAssignments().size(), "USER + gamers, nothing for the deleted role");
        assertThrows(IllegalArgumentException.class, () -> converter.convertAndSyncUser(provider,
                new SsoExternalUserInfo(" ", "x", List.of())));
    }

    /**
     * The last admin does not lose the admin role through SSO
     */
    @Test
    void theLastAdminDoesNotLoseTheAdminRoleThroughSso() {
        RoleEntity adminRole = roleService.adminRole();
        provider.getRoleMappings().add(new SsoRoleMapping("fream-admins", adminRole.getId()));
        providers.save(provider);
        String sub = UUID.randomUUID().toString();
        UserEntity u = login(sub, "fream-admins");
        assertTrue(permissions.effective(u.getId()).admin());
        // every other admin goes
        for (UserEntity other : roleService.admins()) {
            if (!other.getId().equals(u.getId())) {
                other.getRoleAssignments().removeIf(a -> a.roleId().equals(adminRole.getId()));
                users.save(other);
            }
        }
        permissions.invalidateAll();
        u = login(sub);
        assertTrue(permissions.effective(u.getId()).admin(), "kept: otherwise nobody could log in to fix it");

        // with a second admin the sync removes it
        UserEntity second = new UserEntity();
        second.setUsername("adm-" + UUID.randomUUID().toString().substring(0, 6));
        second.getRoleAssignments().add(new RoleAssignment(adminRole.getId(), RoleAssignment.MANUAL));
        users.save(second);
        permissions.invalidateAll();
        u = login(sub);
        assertFalse(permissions.effective(u.getId()).admin());
    }

    @Autowired SsoProviderServiceInternal providerService;

    /**
     * Mappings need group and role in the provider form
     */
    @Test
    void mappingsNeedGroupAndRoleInTheProviderForm() {
        java.util.function.Function<List<SsoRoleMapping>, org.fream.user.sso.dto.SsoProviderForm> form = m ->
                new org.fream.user.sso.dto.SsoProviderForm(null, null, null, null, null, false, false, true, m,
                        null, null, null, null, null, null, null, null, null);
        assertThrows(IllegalArgumentException.class, () -> providerService.updateProvider(provider.getId(),
                form.apply(List.of(new SsoRoleMapping(" ", gamers.getId())))));
        assertThrows(IllegalArgumentException.class, () -> providerService.updateProvider(provider.getId(),
                form.apply(List.of(new SsoRoleMapping("g", null)))));
        java.util.ArrayList<SsoRoleMapping> withNull = new java.util.ArrayList<>();
        withNull.add(null);
        assertThrows(IllegalArgumentException.class, () -> providerService.updateProvider(provider.getId(), form.apply(withNull)));
        providerService.updateProvider(provider.getId(), form.apply(List.of(new SsoRoleMapping("  New-Group ", gamers.getId()))));
        SsoProviderEntity saved = providers.findById(provider.getId()).orElseThrow();
        assertEquals(Set.of(new SsoRoleMapping("New-Group", gamers.getId())), saved.getRoleMappings(), "replaced, trimmed");
        assertFalse(saved.isAllowNewUsers());
        assertFalse(saved.isAssignDefaultRoles());
        assertTrue(saved.isRequireMappedGroup());
    }
}
