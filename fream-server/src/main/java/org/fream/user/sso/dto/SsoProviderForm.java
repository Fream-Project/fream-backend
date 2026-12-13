package org.fream.user.sso.dto;

/**
 * Form DTO for creating or updating an SSO Provider
 */
public record SsoProviderForm(
        String name,
        Boolean enabled,
        String openIdEndpoint,
        String clientId,
        String clientSecret,
        Boolean allowNewUsers,
        Boolean assignDefaultRoles,
        Boolean requireMappedGroup,
        java.util.List<org.fream.user.sso.SsoRoleMapping> roleMappings,
        String roleClaim,
        String additionalScopes,
        Boolean disableHttpsDiscovery,
        Boolean disablePushedAuthorization,
        Boolean doNotValidateEndpoints,
        Boolean doNotValidateIssuer,
        Boolean doNotLoadProfile,
        String schemeOverride,
        Integer portOverride
) {}