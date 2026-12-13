package org.fream.user;

import org.fream.user.dto.UserAdminForm;
import org.fream.user.dto.UserForm;

/**
 * Registration and admin editing with the web forms
 * Server-internal part of {@link UserServiceInterface}, not in the plugin API
 */
public interface UserServiceInternal extends UserServiceInterface {

    /**
     * Register a new user in the system
     * @param form UserForm containing the user's registration details
     */
    void registerUser(UserForm form);

    /**
     * Create a new user in the system with admin privileges
     * @param form UserAdminForm containing the user's admin details
     */
    void createUser(UserAdminForm form);

    /**
     * Edit an existing user's details in the system
     * @param user: User representing the user to edit
     * @param form: UserAdminForm containing the user's updated details
     */
    void editUser(User user, UserAdminForm form);
}
