package org.fream.permission;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.util.UUID;

/**
 * Role of a user and where it comes from, MANUAL for admin or new user or SSO:<provider id>
 * SSO ones synced at every login through that provider, only that sync removes them
 */
@Embeddable
public record RoleAssignment(@Column(name = "role_id", nullable = false) UUID roleId,
                             @Column(name = "source", nullable = false) String source) {

    public static final String MANUAL = "MANUAL";

    /**
     * Source of an SSO assigned role
     * @param providerId: UUID of the provider
     * @return String SSO:<id>
     */
    public static String sso(UUID providerId) {
        return "SSO:" + providerId;
    }

    /**
     * Assigned by hand
     * @return true for MANUAL
     */
    public boolean manual() {
        return MANUAL.equals(source);
    }
}
