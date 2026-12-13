package org.fream.permission;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A role: rights, allow / deny, limits and a priority, of a user's roles the one with the highest priority that says
 * something about a right decides, the admin role has every right, no limit, and cannot be changed or deleted
 */
@Entity
@Table(name = "roles")
@Getter
@Setter
@NoArgsConstructor
public class RoleEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(unique = true, nullable = false)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String description;

    /**
     * Higher wins, unique
     */
    @Column(nullable = false, unique = true)
    private int priority;

    /**
     * The admin role, exactly one
     */
    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean adminRole;

    /**
     * Rights this role does not set itself: allowed if the right is granted by default
     */
    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean followsDefaults;

    /**
     * New users, registration, admin get this role
     */
    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean assignToNewUsers;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "role_grants", joinColumns = @JoinColumn(name = "role_id"))
    @MapKeyColumn(name = "permission_key")
    @Enumerated(EnumType.STRING)
    @Column(name = "grant_value", nullable = false)
    private Map<String, Grant> grants = new HashMap<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "role_limits", joinColumns = @JoinColumn(name = "role_id"))
    @MapKeyColumn(name = "limit_key")
    @Column(name = "limit_value", nullable = false)
    private Map<String, Long> limits = new HashMap<>();
}
