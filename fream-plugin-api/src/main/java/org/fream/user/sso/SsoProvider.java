package org.fream.user.sso;

import java.util.UUID;

/**
 * Interface for SsoProvider entity
 */
public interface SsoProvider {
    UUID getId();

    String getName();
    void setName(String name);

    boolean isEnabled();
    void setEnabled(boolean enabled);

    UUID getBannerMediaId();
    void setBannerMediaId(UUID bannerMediaId);

    String getOpenIdEndpoint();
    void setOpenIdEndpoint(String openIdEndpoint);

    String getClientId();
    void setClientId(String clientId);

    String getClientSecret();
    void setClientSecret(String clientSecret);

    /**
     * Users unknown so far may log in and get created
     */
    boolean isAllowNewUsers();
    void setAllowNewUsers(boolean allowNewUsers);

    /**
     * New users of this provider get the roles marked assign to new users
     */
    boolean isAssignDefaultRoles();
    void setAssignDefaultRoles(boolean assignDefaultRoles);

    /**
     * Only users with at least one mapped group may log in
     */
    boolean isRequireMappedGroup();
    void setRequireMappedGroup(boolean requireMappedGroup);

    /**
     * Claim path in the OpenID response holding the roles, e.g. groups or realm_access.roles
     * @return String role claim path
     */
    String getRoleClaim();

    /**
     * Set the claim path in the OpenID response to check for roles
     * @param roleClaim New role claim path string
     */
    void setRoleClaim(String roleClaim);

    /**
     * Additional scopes for the OIDC request, one per line
     * @return String scopes separated by newline
     */
    String getAdditionalScopes();

    /**
     * Additional scopes for the OIDC request, one per line
     * @param additionalScopes: String scopes separated by newline
     */
    void setAdditionalScopes(String additionalScopes);

    boolean isDisableHttpsDiscovery();
    void setDisableHttpsDiscovery(boolean disableHttpsDiscovery);

    boolean isDisablePushedAuthorization();
    void setDisablePushedAuthorization(boolean disablePushedAuthorization);

    boolean isDoNotValidateEndpoints();
    void setDoNotValidateEndpoints(boolean doNotValidateEndpoints);

    boolean isDoNotValidateIssuer();
    void setDoNotValidateIssuer(boolean doNotValidateIssuer);

    boolean isDoNotLoadProfile();
    void setDoNotLoadProfile(boolean doNotLoadProfile);

    String getSchemeOverride();
    void setSchemeOverride(String schemeOverride);

    Integer getPortOverride();
    void setPortOverride(Integer portOverride);
}