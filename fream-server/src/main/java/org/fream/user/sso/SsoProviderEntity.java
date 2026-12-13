package org.fream.user.sso;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * Entity class for SSO Provider configuration
 * Implements SsoProvider interface
 */
@Entity
@Table(name = "sso_providers")
@Getter
@Setter
@NoArgsConstructor
public class SsoProviderEntity implements SsoProvider {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true)
    private String name;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "banner_media_id")
    private UUID bannerMediaId;

    @Column(nullable = false)
    private String openIdEndpoint;

    @Column(nullable = false)
    private String clientId;

    /**
     * Never sent by the API (only {@link #isClientSecretSet()}), an empty value in a form keeps it
     */
    @JsonIgnore
    @Column(nullable = false)
    private String clientSecret;

    @JsonProperty("clientSecretSet")
    public boolean isClientSecretSet() {
        return clientSecret != null && !clientSecret.isBlank();
    }

    @Column(nullable = false, columnDefinition = "boolean default true")
    private boolean allowNewUsers = true;

    @Column(nullable = false, columnDefinition = "boolean default true")
    private boolean assignDefaultRoles = true;

    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean requireMappedGroup;

    /**
     * Group of the provider, from the role claim -> Fream role, synced at every login
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "sso_role_mappings", joinColumns = @JoinColumn(name = "provider_id"))
    private java.util.Set<SsoRoleMapping> roleMappings = new java.util.HashSet<>();

    // Claim path to extract roles, e.g. "groups" or "realm_access.roles"
    private String roleClaim;

    // Additional scopes, one per line
    @Column(columnDefinition = "TEXT")
    private String additionalScopes;

    // Insecure / compatibility flags
    private boolean disableHttpsDiscovery = false;
    private boolean disablePushedAuthorization = false;
    private boolean doNotValidateEndpoints = false;
    private boolean doNotValidateIssuer = false;
    private boolean doNotLoadProfile = false;

    // Network redirect overrides
    private String schemeOverride;
    private Integer portOverride;
}