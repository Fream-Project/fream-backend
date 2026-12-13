package org.fream.user.dto;

/**
 * Form for creating or updating a user
 * @param username: Username of the user
 * @param password: Unencrypted Password of the user
 */
public record UserForm(String username, String password) {}
