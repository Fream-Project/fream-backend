package org.fream.permission;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Rights of the user of the current request: the authentication filter put his effective rights into the security
 * context, the admin role additionally as "ADMIN".
 */
public final class CurrentUser {

    private CurrentUser() {
    }

    /**
     * Logged in user of the request has a right
     * @param permission: String key of the right
     * @return false without login
     */
    public static boolean has(String permission) {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a == null || !a.isAuthenticated() || a instanceof AnonymousAuthenticationToken) {
            return false;
        }
        for (GrantedAuthority authority : a.getAuthorities()) {
            if ("ADMIN".equals(authority.getAuthority()) || permission.equals(authority.getAuthority())) {
                return true;
            }
        }
        return false;
    }

    public static boolean isAdmin() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getAuthorities().stream().anyMatch(x -> "ADMIN".equals(x.getAuthority()));
    }

    /**
     * @throws PermissionException with the right's key if the current user does not have it
     */
    public static void require(String permission, String name) {
        if (!has(permission)) {
            throw new PermissionException("PERMISSION_DENIED", "You are missing the permission: " + name, permission);
        }
    }
}
