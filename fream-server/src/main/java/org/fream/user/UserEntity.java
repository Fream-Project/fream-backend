package org.fream.user;

import org.fream.permission.Grant;
import org.fream.permission.RoleAssignment;
import org.fream.social.comment.CommentableObject;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.*;

/**
 * Entity class for User
 * Implements User interface and extends CommentableObject for comment functionality
 */
@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
public class UserEntity extends CommentableObject implements User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(unique = true, nullable = false)
    private String username;

    @Column(columnDefinition = "TEXT")
    private String description;

    private String encPassword;

    private String profilePictureId;

    /**
     * Media id of the frame drawn around the profile picture, null: none
     */
    private String profileFrameId;

    /**
     * Media id of the profile page background, null: none
     */
    private String profileBackgroundId;

    /**
     * Media id of the background of the hover user card, null: none
     */
    private String cardBackgroundId;

    /**
     * Roles of the user and where each comes from, manual / SSO provider
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_role_assignments", joinColumns = @JoinColumn(name = "user_id"))
    private Set<RoleAssignment> roleAssignments = new HashSet<>();

    /**
     * Personal adjustments of rights: above every role
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_grants", joinColumns = @JoinColumn(name = "user_id"))
    @MapKeyColumn(name = "permission_key")
    @Enumerated(EnumType.STRING)
    @Column(name = "grant_value", nullable = false)
    private Map<String, Grant> personalGrants = new HashMap<>();

    /**
     * Personal limits: above every role
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_limits", joinColumns = @JoinColumn(name = "user_id"))
    @MapKeyColumn(name = "limit_key")
    @Column(name = "limit_value", nullable = false)
    private Map<String, Long> personalLimits = new HashMap<>();

    /**
     * Created by an SSO login: no password login
     */
    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean ssoAccount;

    @ElementCollection
    @CollectionTable(name = "user_incoming_friend_requests", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "requester_id")
    private Set<UUID> incomingFriendRequest = new HashSet<>();

    @ElementCollection
    @CollectionTable(name = "user_outgoing_friend_requests", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "requested_id")
    private Set<UUID> outgoingFriendRequest = new HashSet<>();

    private LocalDateTime lastOnline;

    @Override
    public String getCommentableType() {
        return "USER";
    }
}
