package org.fream.user;

import org.fream.user.dto.UserAdminForm;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of UserEdit
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class UserEditTest {

    @Autowired private UserServiceInternal userService;
    @Autowired private PasswordEncoder passwordEncoder;

    /**
     * Helper Method: Stored user
     * @return User user
     */
    private User create() {
        String name = "u" + UUID.randomUUID().toString().substring(0, 8);
        userService.createUser(new UserAdminForm(name, "secret-1"));
        return userService.findByUsername(name).orElseThrow();
    }

    /**
     * Blank fields change nothing and a new password is hashed
     */
    @Test
    void blankFieldsChangeNothingAndANewPasswordIsHashed() {
        User user = create();
        String hash = user.getEncPassword();
        userService.editUser(user, new UserAdminForm("", ""));
        User same = userService.findById(user.getId()).orElseThrow();
        assertEquals(user.getUsername(), same.getUsername());
        assertEquals(hash, same.getEncPassword());

        userService.editUser(same, new UserAdminForm(null, "secret-2"));
        User changed = userService.findById(user.getId()).orElseThrow();
        assertTrue(passwordEncoder.matches("secret-2", changed.getEncPassword()));
        assertFalse(changed.getEncPassword().contains("secret-2"), "never stored in plain text");
    }

    /**
     * Deleted users are gone
     */
    @Test
    void deletedUsersAreGone() {
        User user = create();
        userService.deleteUser(user);
        assertTrue(userService.findById(user.getId()).isEmpty());
        assertFalse(userService.existsByUsername(user.getUsername()));
    }
}
