package org.fream.permission;

import org.fream.plugin.LimitDefinition;
import org.fream.plugin.PermissionDefinition;
import org.fream.user.UserEntity;
import org.fream.user.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Changes of roles and of the roles / rights of users, rules against escalation, the admin role may everything:
 * <ul>
 *   <li>a user who is not admin changes only roles BELOW his highest role, and only users whose highest role is
 *   below his, so never himself or equal users;</li>
 *   <li>he sets only rights he has himself, and limits only up to his own;</li>
 *   <li>the admin role cannot be changed or deleted, only admins give or take it, the last admin keeps it.</li>
 * </ul>
 */
@Service
public class RoleService {

    public static final String ADMIN_ROLE_NAME = "ADMIN";
    public static final String USER_ROLE_NAME = "USER";
    static final int ADMIN_PRIORITY = Integer.MAX_VALUE;
    static final int PRIORITY_STEP = 10;

    /**
     * Role as the admin UI sends it, null fields stay unchanged on update
     */
    public record RoleForm(String name, String description, Boolean followsDefaults, Boolean assignToNewUsers,
                           Map<String, Grant> grants, Map<String, Long> limits) {
    }

    private final RoleRepository roles;
    private final UserRepository users;
    private final PermissionService permissions;

    public RoleService(RoleRepository roles, UserRepository users, PermissionService permissions) {
        this.roles = roles;
        this.users = users;
        this.permissions = permissions;
    }

    /**
     * All roles, highest priority first
     * @return List of roles
     */
    public List<RoleEntity> findAll() {
        return roles.findAllByOrderByPriorityDesc();
    }

    /**
     * Admin role
     * @return RoleEntity
     * @throws IllegalStateException missing
     */
    public RoleEntity adminRole() {
        return roles.findByAdminRoleTrue().orElseThrow(() -> new IllegalStateException("The admin role is missing"));
    }


    /**
     * Creates a role below the actor, only with rights the actor has
     * @param actorId: UUID of the admin
     * @param form: RoleForm
     * @return RoleEntity created
     */
    @Transactional
    public RoleEntity create(UUID actorId, RoleForm form) {
        PermissionService.Effective actor = actor(actorId);
        String name = validName(form.name(), null);
        RoleEntity role = new RoleEntity();
        role.setName(name);
        role.setDescription(form.description());
        role.setFollowsDefaults(Boolean.TRUE.equals(form.followsDefaults()));
        role.setAssignToNewUsers(Boolean.TRUE.equals(form.assignToNewUsers()));
        // New roles start at the bottom: they cannot outrank anything before the admin moves them
        int lowest = roles.findAll().stream().filter(r -> !r.isAdminRole()).mapToInt(RoleEntity::getPriority).min()
                .orElse(100 + PRIORITY_STEP);
        role.setPriority(lowest - PRIORITY_STEP);
        applyEntries(actor, role, form.grants(), form.limits());
        RoleEntity saved = roles.save(role);
        permissions.invalidateAll();
        return saved;
    }

    /**
     * Changes a role below the actor
     * @param actorId: UUID of the admin
     * @param roleId: UUID of the role
     * @param form: RoleForm
     * @return RoleEntity changed
     */
    @Transactional
    public RoleEntity update(UUID actorId, UUID roleId, RoleForm form) {
        PermissionService.Effective actor = actor(actorId);
        RoleEntity role = role(roleId);
        requireEditable(actor, role);
        if (form.name() != null) role.setName(validName(form.name(), role.getId()));
        if (form.description() != null) role.setDescription(form.description());
        if (form.followsDefaults() != null) {
            // "follows defaults" gives rights: only someone who has all of them may switch it on
            if (form.followsDefaults() && !role.isFollowsDefaults() && !actor.admin()) {
                for (PermissionDefinition d : permissions.definitions()) {
                    if (d.grantedByDefault() && !actor.has(d.key())) {
                        throw denied(d.key());
                    }
                }
            }
            role.setFollowsDefaults(form.followsDefaults());
        }
        if (form.assignToNewUsers() != null) role.setAssignToNewUsers(form.assignToNewUsers());
        if (form.grants() != null || form.limits() != null) {
            applyEntries(actor, role, form.grants(), form.limits());
        }
        RoleEntity saved = roles.save(role);
        permissions.invalidateAll();
        return saved;
    }

    /**
     * Deletes a role below the actor
     * @param actorId: UUID of the admin
     * @param roleId: UUID of the role
     */
    @Transactional
    public void delete(UUID actorId, UUID roleId) {
        PermissionService.Effective actor = actor(actorId);
        RoleEntity role = role(roleId);
        requireEditable(actor, role);
        for (UserEntity user : users.findAll()) {
            if (user.getRoleAssignments().removeIf(a -> a.roleId().equals(roleId))) {
                users.save(user);
            }
        }
        roles.delete(role);
        permissions.invalidateAll();
    }

    /**
     * Swaps the role with its neighbour above, up or below, both must be below the actor's highest role
     */
    @Transactional
    public List<RoleEntity> move(UUID actorId, UUID roleId, boolean up) {
        PermissionService.Effective actor = actor(actorId);
        RoleEntity role = role(roleId);
        requireEditable(actor, role);
        List<RoleEntity> ordered = roles.findAllByOrderByPriorityDesc().stream().filter(r -> !r.isAdminRole()).toList();
        int index = ordered.indexOf(role);
        int other = up ? index - 1 : index + 1;
        if (other < 0 || other >= ordered.size()) {
            // already at the edge
            return findAll();
        }
        RoleEntity neighbour = ordered.get(other);
        requireEditable(actor, neighbour);
        int a = role.getPriority();
        int b = neighbour.getPriority();
        // unique column: swap through a free value
        role.setPriority(Integer.MIN_VALUE);
        roles.saveAndFlush(role);
        neighbour.setPriority(a);
        roles.saveAndFlush(neighbour);
        role.setPriority(b);
        roles.saveAndFlush(role);
        permissions.invalidateAll();
        return findAll();
    }

    /**
     * Helper Method: Sets checked grants and limits on a role
     * @param actor: Effective rights of the admin
     * @param role: RoleEntity to change
     * @param grants: Map new grants, null unchanged
     * @param limits: Map new limits, null unchanged
     */
    private void applyEntries(PermissionService.Effective actor, RoleEntity role, Map<String, Grant> grants,
                              Map<String, Long> limits) {
        if (grants != null) {
            role.setGrants(checkedGrants(actor, role.getGrants(), grants));
        }
        if (limits != null) {
            role.setLimits(checkedLimits(actor, role.getLimits(), limits));
        }
    }


    /**
     * Sets the MANUAL roles of a user, roles from SSO stay, roles added or removed must be below the actor's
     * highest role, the admin role only by admins
     */
    @Transactional
    public UserEntity setUserRoles(UUID actorId, UUID userId, Set<UUID> roleIds) {
        PermissionService.Effective actor = actor(actorId);
        UserEntity user = user(userId);
        requireManageable(actor, user);
        Set<UUID> wanted = new HashSet<>(roleIds == null ? Set.of() : roleIds);
        wanted.remove(null);
        Set<UUID> current = user.getRoleAssignments().stream().filter(RoleAssignment::manual)
                .map(RoleAssignment::roleId).collect(Collectors.toSet());
        Set<UUID> changed = new HashSet<>(wanted);
        changed.addAll(current);
        changed.removeIf(id -> wanted.contains(id) && current.contains(id));
        for (UUID id : changed) {
            RoleEntity role = roles.findById(id).orElseThrow(() -> new IllegalArgumentException("Unknown role " + id));
            requireAssignable(actor, role);
        }
        UUID adminRoleId = adminRole().getId();
        if (current.contains(adminRoleId) && !wanted.contains(adminRoleId) && !hasSsoAdmin(user) && isLastAdmin(user)) {
            throw new PermissionException("LAST_ADMIN", "The last admin cannot lose the admin role");
        }
        user.getRoleAssignments().removeIf(RoleAssignment::manual);
        wanted.forEach(id -> user.getRoleAssignments().add(new RoleAssignment(id, RoleAssignment.MANUAL)));
        UserEntity saved = users.save(user);
        permissions.invalidateAll();
        return saved;
    }

    /**
     * Sets the personal adjustments of a user, replaces all of them
     */
    @Transactional
    public UserEntity setPersonal(UUID actorId, UUID userId, Map<String, Grant> grants, Map<String, Long> limits) {
        PermissionService.Effective actor = actor(actorId);
        UserEntity user = user(userId);
        requireManageable(actor, user);
        if (grants != null) user.setPersonalGrants(checkedGrants(actor, user.getPersonalGrants(), grants));
        if (limits != null) user.setPersonalLimits(checkedLimits(actor, user.getPersonalLimits(), limits));
        UserEntity saved = users.save(user);
        permissions.invalidateAll();
        return saved;
    }

    /**
     * Locks, personal DENY of account.login or unlocks a user, open sessions end with the next request
     */
    @Transactional
    public UserEntity setLocked(UUID actorId, UUID userId, boolean locked) {
        PermissionService.Effective actor = actor(actorId);
        if (!actor.has(CorePermissions.MODERATION_USERS_LOCK) && !actor.has(CorePermissions.ADMIN_ROLES)) {
            throw denied(CorePermissions.MODERATION_USERS_LOCK);
        }
        UserEntity user = user(userId);
        if (actorId.equals(userId)) {
            throw new PermissionException("USER_TOO_HIGH", "You cannot lock yourself");
        }
        requireManageable(actor, user);
        if (locked) user.getPersonalGrants().put(CorePermissions.ACCOUNT_LOGIN, Grant.DENY);
        else user.getPersonalGrants().remove(CorePermissions.ACCOUNT_LOGIN);
        UserEntity saved = users.save(user);
        permissions.invalidateAll();
        return saved;
    }

    /**
     * New user, registration, admin, first SSO login: the roles marked "assign to new users".
     */
    @Transactional
    public void assignDefaultRoles(UserEntity user) {
        roles.findByAssignToNewUsersTrue().stream().filter(r -> !r.isAdminRole())
                .forEach(r -> user.getRoleAssignments().add(new RoleAssignment(r.getId(), RoleAssignment.MANUAL)));
        permissions.invalidateAll();
    }

    /**
     * A right that is gone, deleted tag / library: removed from every role and user
     */
    @Transactional
    public void forgetPermission(String key) {
        for (RoleEntity role : roles.findAll()) {
            if (role.getGrants().remove(key) != null) roles.save(role);
        }
        for (UserEntity user : users.findAll()) {
            if (user.getPersonalGrants().remove(key) != null) users.save(user);
        }
        permissions.invalidateAll();
    }

    /**
     * The actor may give or take each of these roles, SSO mappings, assignments
     */
    public void requireAssignable(UUID actorId, java.util.Collection<UUID> roleIds) {
        PermissionService.Effective actor = actor(actorId);
        for (UUID id : roleIds) {
            requireAssignable(actor, role(id));
        }
    }

    /**
     * Users holding the admin role, from any source
     */
    public List<UserEntity> admins() {
        UUID adminRoleId = adminRole().getId();
        return users.findAll().stream()
                .filter(u -> u.getRoleAssignments().stream().anyMatch(a -> a.roleId().equals(adminRoleId)))
                .toList();
    }

    /**
     * User is the only admin
     * @param user: UserEntity
     * @return true if last
     */
    public boolean isLastAdmin(UserEntity user) {
        List<UserEntity> admins = admins();
        return admins.size() == 1 && admins.getFirst().getId().equals(user.getId());
    }

    /**
     * Helper Method: User got the admin role through SSO
     * @param user: UserEntity
     * @return true if SSO assigned
     */
    private boolean hasSsoAdmin(UserEntity user) {
        UUID adminRoleId = adminRole().getId();
        return user.getRoleAssignments().stream().anyMatch(a -> !a.manual() && a.roleId().equals(adminRoleId));
    }

    /**
     * A user the actor may change: not an admin, unless the actor is, highest role below the actor's
     */
    public void requireManageable(PermissionService.Effective actor, UserEntity user) {
        if (actor.admin()) return;
        PermissionService.Effective target = permissions.effective(user.getId());
        if (target.admin() || target.topPriority() >= actor.topPriority()) {
            throw new PermissionException("USER_TOO_HIGH",
                    "You can only change users whose highest role is below your own highest role");
        }
    }


    /**
     * Helper Method: Rights of the acting admin
     * @param actorId: UUID of the admin
     * @return Effective rights
     * @throws PermissionException unknown user
     */
    private PermissionService.Effective actor(UUID actorId) {
        PermissionService.Effective actor = permissions.effective(actorId);
        if (!actor.exists()) {
            throw new PermissionException("PERMISSION_DENIED", "Unknown user");
        }
        return actor;
    }

    /**
     * Helper Method: Role is not the admin role and below the actor
     * @param actor: Effective rights
     * @param role: RoleEntity
     * @throws PermissionException not editable
     */
    private void requireEditable(PermissionService.Effective actor, RoleEntity role) {
        if (role.isAdminRole()) {
            throw new PermissionException("ADMIN_ROLE_PROTECTED", "The admin role has every right and cannot be changed");
        }
        if (!actor.admin() && role.getPriority() >= actor.topPriority()) {
            throw new PermissionException("ROLE_TOO_HIGH",
                    "You can only change roles below your own highest role (" + role.getName() + " is not)");
        }
    }

    /**
     * Helper Method: Role below the actor, admins may assign all
     * @param actor: Effective rights
     * @param role: RoleEntity
     * @throws PermissionException too high
     */
    private void requireAssignable(PermissionService.Effective actor, RoleEntity role) {
        if (actor.admin()) return;
        if (role.isAdminRole() || role.getPriority() >= actor.topPriority()) {
            throw new PermissionException("ROLE_TOO_HIGH",
                    "You can only give or take roles below your own highest role (" + role.getName() + " is not)");
        }
    }

    /**
     * Helper Method: Grants with known keys, changes only for rights the actor has
     * @param actor: Effective rights
     * @param before: Map old grants
     * @param after: Map new grants
     * @return Map checked grants
     */
    private Map<String, Grant> checkedGrants(PermissionService.Effective actor, Map<String, Grant> before,
                                             Map<String, Grant> after) {
        Set<String> known = permissions.definitions().stream().map(PermissionDefinition::key).collect(Collectors.toSet());
        Map<String, Grant> result = new HashMap<>();
        for (Map.Entry<String, Grant> e : after.entrySet()) {
            if (e.getKey() == null || !known.contains(e.getKey())) {
                throw new IllegalArgumentException("Unknown permission: " + e.getKey());
            }
            if (e.getValue() != null) result.put(e.getKey(), e.getValue());
        }
        Set<String> changed = new HashSet<>(before.keySet());
        changed.addAll(result.keySet());
        changed.removeIf(k -> Objects.equals(before.get(k), result.get(k)));
        for (String key : changed) {
            if (!actor.has(key)) throw denied(key);
        }
        return result;
    }

    /**
     * Helper Method: Limits with known keys, changes only within the actor's own limits
     * @param actor: Effective rights
     * @param before: Map old limits
     * @param after: Map new limits
     * @return Map checked limits
     */
    private Map<String, Long> checkedLimits(PermissionService.Effective actor, Map<String, Long> before,
                                            Map<String, Long> after) {
        Set<String> known = permissions.limitDefinitions().stream().map(LimitDefinition::key).collect(Collectors.toSet());
        Map<String, Long> result = new HashMap<>();
        for (Map.Entry<String, Long> e : after.entrySet()) {
            if (e.getKey() == null || !known.contains(e.getKey())) {
                throw new IllegalArgumentException("Unknown limit: " + e.getKey());
            }
            if (e.getValue() == null) continue;
            if (e.getValue() < LimitDefinition.UNLIMITED) {
                throw new IllegalArgumentException("Limit " + e.getKey() + " must be -1 (unlimited) or more");
            }
            result.put(e.getKey(), e.getValue());
        }
        if (!actor.admin()) {
            for (Map.Entry<String, Long> e : result.entrySet()) {
                if (Objects.equals(before.get(e.getKey()), e.getValue())) continue;
                long own = actor.limit(e.getKey());
                long value = e.getValue();
                boolean above = own != LimitDefinition.UNLIMITED && (value == LimitDefinition.UNLIMITED || value > own);
                if (above) {
                    throw new PermissionException("LIMIT_TOO_HIGH",
                            "You can only set " + e.getKey() + " up to your own limit (" + own + ")");
                }
            }
        }
        return result;
    }

    /**
     * Helper Method: Error for a right the actor lacks
     * @param key: String right
     * @return PermissionException
     */
    private PermissionException denied(String key) {
        String name = permissions.definition(key).map(PermissionDefinition::name).orElse(key);
        return new PermissionException("PERMISSION_DENIED",
                "You can only give or take rights you have yourself (missing: " + name + ")", key);
    }

    /**
     * Helper Method: Trimmed unique role name, 1 to 50 characters
     * @param name: String name
     * @param self: UUID of the role itself, null for new
     * @return String name
     */
    private String validName(String name, UUID self) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty() || clean.length() > 50) {
            throw new IllegalArgumentException("Role name must have 1 to 50 characters");
        }
        roles.findByNameIgnoreCase(clean).filter(r -> !r.getId().equals(self)).ifPresent(r -> {
            throw new IllegalArgumentException("A role named " + r.getName() + " exists already");
        });
        return clean;
    }

    /**
     * Helper Method: Role by id
     * @param id: UUID
     * @return RoleEntity
     * @throws IllegalArgumentException unknown
     */
    private RoleEntity role(UUID id) {
        return roles.findById(id).orElseThrow(() -> new IllegalArgumentException("Unknown role " + id));
    }

    /**
     * Helper Method: User by id
     * @param id: UUID
     * @return UserEntity
     * @throws IllegalArgumentException unknown
     */
    private UserEntity user(UUID id) {
        return users.findById(id).orElseThrow(() -> new IllegalArgumentException("Unknown user " + id));
    }

    /**
     * Roles sorted for the admin UI, highest first
     */
    public static List<RoleEntity> sorted(List<RoleEntity> list) {
        List<RoleEntity> copy = new ArrayList<>(list);
        copy.sort(Comparator.comparingInt(RoleEntity::getPriority).reversed());
        return copy;
    }
}
