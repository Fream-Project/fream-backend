package org.fream.user.sso;

import org.fream.user.sso.dto.SsoProviderForm;

import java.util.UUID;

/**
 * Creating / editing SSO providers with the admin form
 * Server-internal part of {@link SsoProviderServiceInterface}, not in the plugin API
 */
public interface SsoProviderServiceInternal extends SsoProviderServiceInterface {

    /**
     * Creates a provider
     * @param form: SsoProviderForm
     * @return SsoProvider created
     */
    SsoProvider createProvider(SsoProviderForm form);

    /**
     * Changes a provider
     * @param providerId: UUID
     * @param form: SsoProviderForm
     * @return SsoProvider changed
     */
    SsoProvider updateProvider(UUID providerId, SsoProviderForm form);
}
