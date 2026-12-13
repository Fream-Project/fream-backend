package org.fream.user.sso;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Interface for linking an external SSO account to an internal Fream User
 */
public interface SsoAccountLink {
    /**
     * Get UUID of the account link
     * @return UUID of link
     */
    UUID getId();

    /**
     * Get UUID of the SSO Provider
     * @return UUID of SsoProvider
     */
    UUID getProviderId();

    /**
     * Get UUID of the internal Fream User
     * @return UUID of User
     */
    UUID getInternalUserId();

    /**
     * Get external OpenID Subject ID
     * @return External subject identifier
     */
    String getExternalSubjectId();

    /**
     * Get timestamp when the link was created
     * @return Creation timestamp
     */
    LocalDateTime getLinkedAt();
}