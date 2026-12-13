package org.fream.user.dto;

/**
 * Form for creating or updating a user on admin side, roles and rights: RoleController
 * @param username: Username of the user
 * @param password: Unencrypted Password of the user
 */
public record UserAdminForm(String username, String password) { }
