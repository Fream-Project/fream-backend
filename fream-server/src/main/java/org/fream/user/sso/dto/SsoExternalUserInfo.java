package org.fream.user.sso.dto;

import java.util.List;

/**
 * DTO holding extracted user claims from an external OpenID provider
 */
public record SsoExternalUserInfo(
        String subjectId,
        String preferredUsername,
        List<String> roles
) {}