package org.fream.user.sso;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Entity class for linking an external SSO subject to an internal User
 * Implements SsoAccountLink interface
 */
@Entity
@Table(name = "sso_account_links", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"provider_id", "external_subject_id"})
})
@Getter
@Setter
@NoArgsConstructor
public class SsoAccountLinkEntity implements SsoAccountLink {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "provider_id", nullable = false)
    private UUID providerId;

    @Column(name = "internal_user_id", nullable = false)
    private UUID internalUserId;

    @Column(name = "external_subject_id", nullable = false)
    private String externalSubjectId;

    @Column(nullable = false, updatable = false)
    private LocalDateTime linkedAt = LocalDateTime.now();
}