package org.fream.user.sso;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.util.UUID;

/**
 * A group of an SSO provider, compared ignoring case gives a Fream role
 */
@Embeddable
public record SsoRoleMapping(@Column(name = "group_name", nullable = false) String group,
                             @Column(name = "role_id", nullable = false) UUID roleId) {
}
