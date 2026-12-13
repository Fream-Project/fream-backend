package org.fream.authentication;

import org.fream.user.User;
import org.fream.user.UserServiceInternal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * --resetAdmin: a forgotten admin password can be replaced from the command line
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AdminSetupTest {

    @Autowired private AdminSetup adminSetup;
    @Autowired private UserServiceInternal userService;
    @Autowired private PasswordEncoder passwordEncoder;

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private PrintStream original;

    /**
     * Setup before each test
     */
    @BeforeEach
    void captureTerminal() {
        original = System.out;
        System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
    }

    /**
     * Cleanup after each test
     */
    @AfterEach
    void restoreTerminal() {
        System.setOut(original);
    }

    /**
     * Helper Method: Admin password printed in the log
     * @return String password
     */
    private String printedPassword() {
        Matcher m = Pattern.compile(">>> Password: (\\S+)").matcher(out.toString(StandardCharsets.UTF_8));
        assertTrue(m.find(), "no password printed: " + out);
        return m.group(1);
    }

    @Autowired private org.fream.permission.RoleService roleService;
    @Autowired private org.fream.permission.PermissionService permissions;
    @Autowired private org.fream.user.UserRepository users;

    /**
     * Helper Method: Admin user
     * @return UserEntity admin
     */
    private org.fream.user.UserEntity admin() {
        return users.findAll().stream().filter(u -> u.getUsername().equals("admin")).findFirst().orElseThrow();
    }

    /**
     * Helper Method: User has the admin role
     * @param user: User to check
     * @return boolean true if admin
     */
    private boolean isAdmin(User user) {
        permissions.invalidateAll();
        return permissions.effective(user.getId()).admin();
    }

    /**
     * Helper Method: Id of the admin role
     * @return UUID role id
     */
    private java.util.UUID adminRole() {
        return roleService.adminRole().getId();
    }

    /**
     * Takes the admin role from "admin", directly: the role service keeps the last admin
     */
    private void dropAdminRole() {
        org.fream.user.UserEntity admin = admin();
        admin.getRoleAssignments().removeIf(a -> a.roleId().equals(adminRole()));
        users.save(admin);
        permissions.invalidateAll();
    }

    /**
     * Reset option sets a new password that works
     */
    @Test
    void resetOptionSetsANewPasswordThatWorks() {
        String oldHash = admin().getEncPassword();
        adminSetup.run(new DefaultApplicationArguments("--resetAdmin"));

        String password = printedPassword();
        assertEquals(16, password.length());
        assertTrue(passwordEncoder.matches(password, admin().getEncPassword()));
        assertFalse(admin().getEncPassword().equals(oldHash));
        assertTrue(isAdmin(admin()));
    }

    /**
     * Without the option an existing admin is left alone
     */
    @Test
    void withoutTheOptionAnExistingAdminIsLeftAlone() {
        String hash = admin().getEncPassword();
        adminSetup.run(new DefaultApplicationArguments());
        adminSetup.run(new DefaultApplicationArguments("-resetAdmin", "resetAdmin", "--resetadmin"));
        assertEquals(hash, admin().getEncPassword(), "only exactly --resetAdmin resets");
        assertEquals("", out.toString(StandardCharsets.UTF_8));
    }

    /**
     * Reset gives the admin role back keeps other roles and unlocks
     */
    @Test
    void resetGivesTheAdminRoleBackKeepsOtherRolesAndUnlocks() {
        java.util.UUID userRole = roleService.findAll().stream().filter(r -> r.getName().equals("USER")).findFirst().orElseThrow().getId();
        org.fream.user.UserEntity admin = admin();
        admin.getRoleAssignments().add(new org.fream.permission.RoleAssignment(userRole, "MANUAL"));
        admin.getPersonalGrants().put("account.login", org.fream.permission.Grant.DENY);
        admin.setSsoAccount(true);
        users.save(admin);
        dropAdminRole();
        assertFalse(isAdmin(admin()));

        adminSetup.run(new DefaultApplicationArguments("--resetAdmin"));
        assertTrue(isAdmin(admin()));
        assertTrue(admin().getRoleAssignments().stream().anyMatch(a -> a.roleId().equals(userRole)), "other roles stay");
        assertFalse(permissions.effective(admin().getId()).locked(), "a locked admin is unlocked");
        assertFalse(admin().isSsoAccount(), "password login works again");
        assertTrue(passwordEncoder.matches(printedPassword(), admin().getEncPassword()));
    }

    /**
     * Without any admin one is created even without the option
     */
    @Test
    void withoutAnyAdminOneIsCreatedEvenWithoutTheOption() {
        dropAdminRole();
        assertTrue(roleService.admins().isEmpty());

        adminSetup.run(new DefaultApplicationArguments());
        assertTrue(isAdmin(admin()));
        assertTrue(passwordEncoder.matches(printedPassword(), admin().getEncPassword()));
    }
}
