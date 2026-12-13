package org.fream.user.sso.dto;

import java.util.UUID;

/**
 * Public DTO for displaying active SSO Providers on the login page
 */
public record SsoProviderPublicDto(
        UUID id,
        String name,
        UUID bannerMediaId
) {}