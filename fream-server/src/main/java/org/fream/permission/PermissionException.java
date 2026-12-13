package org.fream.permission;

import lombok.Getter;

/**
 * Something the acting user may not do, answered with 403 and {@code {"error": code, "message": }}.
 * Codes: PERMISSION_DENIED, ROLE_TOO_HIGH, USER_TOO_HIGH, ADMIN_ROLE_PROTECTED, LAST_ADMIN, ACCOUNT_LOCKED,
 * REGISTRATION_DISABLED
 */
@Getter
public class PermissionException extends RuntimeException {

    private final String code;
    private final String permission;

    public PermissionException(String code, String message) {
        this(code, message, null);
    }

    public PermissionException(String code, String message, String permission) {
        super(message);
        this.code = code;
        this.permission = permission;
    }
}
