package org.fream.user.sso;

import org.fream.mediamanagement.FileUpload;
import org.fream.mediamanagement.Media;
import org.fream.mediamanagement.MediaCategory;
import org.fream.mediamanagement.MediaServiceInterface;
import org.fream.user.sso.dto.SsoProviderForm;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Service implementation for managing SSO Providers
 */
@Slf4j
@Service
public class SsoProviderService implements SsoProviderServiceInternal {

    private final SsoProviderRepository providerRepository;
    private final SsoAccountLinkRepository accountLinkRepository;
    private final MediaServiceInterface mediaService;

    public SsoProviderService(SsoProviderRepository providerRepository,
                              SsoAccountLinkRepository accountLinkRepository,
                              MediaServiceInterface mediaService) {
        this.providerRepository = providerRepository;
        this.accountLinkRepository = accountLinkRepository;
        this.mediaService = mediaService;
    }

    /**
     * Creates a provider
     * @param form: SsoProviderForm
     * @return SsoProvider created
     */
    @Override
    @Transactional
    public SsoProvider createProvider(SsoProviderForm form) {
        if (form.name() == null || form.name().isBlank()) {
            throw new IllegalArgumentException("Provider name must not be empty");
        }
        if (providerRepository.existsByNameIgnoreCase(form.name())) {
            throw new IllegalStateException("SSO Provider with this name already exists");
        }

        // Create and populate new SsoProviderEntity
        SsoProviderEntity entity = new SsoProviderEntity();
        applyFormToEntity(entity, form, true);

        return providerRepository.save(entity);
    }

    /**
     * Changes a provider, empty secret keeps the old one
     * @param providerId: UUID
     * @param form: SsoProviderForm
     * @return SsoProvider changed
     */
    @Override
    @Transactional
    public SsoProvider updateProvider(UUID providerId, SsoProviderForm form) {
        SsoProviderEntity entity = providerRepository.findById(providerId)
                .orElseThrow(() -> new IllegalArgumentException("SSO Provider not found"));

        applyFormToEntity(entity, form, false);
        return providerRepository.save(entity);
    }

    /**
     * Deletes a provider with its account links
     * @param providerId: UUID
     */
    @Override
    @Transactional
    public void deleteProvider(UUID providerId) {
        // Delete all account links associated with this provider first
        accountLinkRepository.deleteByProviderId(providerId);
        // Delete provider entity
        providerRepository.deleteById(providerId);
    }

    /**
     * Provider by id
     * @param providerId: UUID
     * @return Optional provider
     */
    @Override
    @Transactional(readOnly = true)
    public Optional<? extends SsoProvider> findById(UUID providerId) {
        return providerRepository.findById(providerId);
    }

    /**
     * All providers
     * @return List of providers
     */
    @Override
    @Transactional(readOnly = true)
    public List<? extends SsoProvider> findAll() {
        return providerRepository.findAll();
    }

    /**
     * Enabled providers
     * @return List of providers
     */
    @Override
    @Transactional(readOnly = true)
    public List<? extends SsoProvider> findAllEnabled() {
        return providerRepository.findByEnabledTrue();
    }

    /**
     * Stores an upload as login banner, old one deleted
     * @param providerId: UUID
     * @param file: FileUpload
     * @param uploaderUserId: UUID owner of the media
     * @return UUID media id
     * @throws IOException storing failed
     */
    @Override
    @Transactional
    public UUID updateProviderBanner(UUID providerId, FileUpload file, UUID uploaderUserId) throws IOException {
        SsoProviderEntity entity = providerRepository.findById(providerId)
                .orElseThrow(() -> new IllegalArgumentException("SSO Provider not found"));

        // Upload banner to central MediaService using category OTHER
        Media savedMedia = mediaService.uploadMedia(file, MediaCategory.OTHER, uploaderUserId);
        entity.setBannerMediaId(savedMedia.getId());
        providerRepository.save(entity);

        return savedMedia.getId();
    }

    /**
     * Removes and deletes the login banner
     * @param providerId: UUID
     */
    @Override
    @Transactional
    public void removeProviderBanner(UUID providerId) {
        SsoProviderEntity entity = providerRepository.findById(providerId)
                .orElseThrow(() -> new IllegalArgumentException("SSO Provider not found"));

        entity.setBannerMediaId(null);
        providerRepository.save(entity);
    }

    /**
     * Helper method to map form fields to SsoProviderEntity
     */
    private void applyFormToEntity(SsoProviderEntity entity, SsoProviderForm form, boolean isNew) {
        if (form.name() != null && !form.name().isBlank()) {
            entity.setName(form.name().trim());
        }
        if (form.enabled() != null) {
            entity.setEnabled(form.enabled());
        } else if (isNew) {
            entity.setEnabled(true);
        }
        if (form.openIdEndpoint() != null && !form.openIdEndpoint().isBlank()) {
            entity.setOpenIdEndpoint(form.openIdEndpoint().trim());
        }
        if (form.clientId() != null && !form.clientId().isBlank()) {
            entity.setClientId(form.clientId().trim());
        }
        if (form.clientSecret() != null && !form.clientSecret().isBlank()) {
            entity.setClientSecret(form.clientSecret().trim());
        }
        if (form.allowNewUsers() != null) {
            entity.setAllowNewUsers(form.allowNewUsers());
        }
        if (form.assignDefaultRoles() != null) {
            entity.setAssignDefaultRoles(form.assignDefaultRoles());
        }
        if (form.requireMappedGroup() != null) {
            entity.setRequireMappedGroup(form.requireMappedGroup());
        }
        if (form.roleMappings() != null) {
            java.util.Set<SsoRoleMapping> mappings = new java.util.HashSet<>();
            for (SsoRoleMapping m : form.roleMappings()) {
                if (m == null || m.group() == null || m.group().isBlank() || m.roleId() == null) {
                    throw new IllegalArgumentException("A role mapping needs a group and a role");
                }
                mappings.add(new SsoRoleMapping(m.group().trim(), m.roleId()));
            }
            entity.getRoleMappings().clear();
            entity.getRoleMappings().addAll(mappings);
        }
        if (form.roleClaim() != null) {
            entity.setRoleClaim(form.roleClaim().isBlank() ? null : form.roleClaim().trim());
        }
        if (form.additionalScopes() != null) {
            entity.setAdditionalScopes(form.additionalScopes().isBlank() ? null : form.additionalScopes().trim());
        }
        if (form.disableHttpsDiscovery() != null) {
            entity.setDisableHttpsDiscovery(form.disableHttpsDiscovery());
        }
        if (form.disablePushedAuthorization() != null) {
            entity.setDisablePushedAuthorization(form.disablePushedAuthorization());
        }
        if (form.doNotValidateEndpoints() != null) {
            entity.setDoNotValidateEndpoints(form.doNotValidateEndpoints());
        }
        if (form.doNotValidateIssuer() != null) {
            entity.setDoNotValidateIssuer(form.doNotValidateIssuer());
        }
        if (form.doNotLoadProfile() != null) {
            entity.setDoNotLoadProfile(form.doNotLoadProfile());
        }
        if (form.schemeOverride() != null) {
            entity.setSchemeOverride(form.schemeOverride().isBlank() ? null : form.schemeOverride().trim());
        }
        // Allow clearing portOverride when null or <= 0
        if (form.portOverride() != null) {
            entity.setPortOverride(form.portOverride() > 0 ? form.portOverride() : null);
        } else if (!isNew) {
            entity.setPortOverride(null);
        }
    }
}