package org.fream.user.sso;

import org.fream.user.User;
import org.fream.user.sso.dto.SsoExternalUserInfo;

import java.util.List;
import java.util.UUID;

/**
 * Interface for OIDC authentication and converting external SSO accounts to internal Fream Users
 */
public interface SsoAccountConverterInterface {
    /**
     * Build the OpenID Connect authorization redirect URL for a provider
     * @param providerId UUID of the SSO Provider
     * @param redirectUri Callback redirect URI
     * @param state CSRF state token
     * @return Authorization URL string
     */
    String buildAuthorizationUrl(UUID providerId, String redirectUri, String state);

    /**
     * Exchange OIDC authorization code for tokens and authenticate/create internal User
     * @param providerId UUID of the SSO Provider
     * @param code Authorization code from callback
     * @param redirectUri Callback redirect URI used in authorization request
     * @return Authenticated internal Fream User
     */
    User authenticateWithCode(UUID providerId, String code, String redirectUri);

    /**
     * Convert external user claims into internal User
     * @param provider SsoProvider instance
     * @param externalUserInfo Extracted claims from SSO provider
     * @return Internal Fream User
     */
    User convertAndSyncUser(SsoProvider provider, SsoExternalUserInfo externalUserInfo);

    /**
     * Get all SSO links for internal User
     * @param internalUserId UUID of internal User
     * @return List of SsoAccountLink
     */
    List<? extends SsoAccountLink> getLinksForUser(UUID internalUserId);
}