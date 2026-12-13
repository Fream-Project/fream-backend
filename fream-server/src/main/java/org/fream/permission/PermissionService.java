package org.fream.permission;

import org.fream.gamemanagement.database.game.GameRepository;
import org.fream.gamemanagement.database.library.LibraryRepository;
import org.fream.gamemanagement.database.tag.TagRepository;
import org.fream.plugin.LimitDefinition;
import org.fream.plugin.PermissionCheck;
import org.fream.plugin.PermissionDefinition;
import org.fream.plugin.PluginRegistry;
import org.fream.user.UserEntity;
import org.fream.user.UserRepository;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What users may do, for each right: the admin role allows everything, else a personal adjustment of the user
 * decides, else the user's role with the highest priority that sets the right, a role that "follows defaults" allows
 * rights granted by default, otherwise denied, limits likewise, personal, highest role setting it, else the default
 * Results are cached per user, every change of roles, users, tags or libraries clears the cache
 */
@Service
public class PermissionService implements PermissionCheck {

    /**
     * Safety net: a cached result is recomputed after this time even without a change notice
     */
    private static final long MAX_AGE_MILLIS = 30_000;

    /**
     * What a user may do, topPriority: highest priority of the user's roles, MIN_VALUE: none
     */
    public record Effective(UUID userId, boolean exists, boolean admin, Set<String> allowed, Map<String, Long> limits,
                            Set<UUID> deniedLibraries, Set<UUID> deniedTags, int topPriority, long computedAt) {

        /**
         * User has a right, admins all
         * @param permission: String key
         * @return true if allowed
         */
        public boolean has(String permission) {
            return admin || allowed.contains(permission);
        }

        /**
         * User may not log in
         * @return true without ACCOUNT_LOGIN
         */
        public boolean locked() {
            return !has(CorePermissions.ACCOUNT_LOGIN);
        }

        /**
         * Why the user cannot log in, NO_ROLE without role or ACCOUNT_LOCKED, null if allowed
         */
        public String lockCode() {
            if (!locked()) return null;
            return topPriority == Integer.MIN_VALUE ? "NO_ROLE" : "ACCOUNT_LOCKED";
        }

        /**
         * Message for a locked login
         * @return String text for the client
         */
        public String lockMessage() {
            return "NO_ROLE".equals(lockCode())
                    ? "Your account has no role on this server yet. Ask an administrator."
                    : "This account is locked";
        }

        /**
         * Limit of the user, admins unlimited
         * @param key: String limit key
         * @return long value, UNLIMITED if none
         */
        public long limit(String key) {
            return admin ? LimitDefinition.UNLIMITED : limits.getOrDefault(key, LimitDefinition.UNLIMITED);
        }
    }

    /**
     * Where a right of a user comes from, admin UI: "why may he?".
     */
    public record Source(String key, boolean allowed, String decidedBy) {
    }

    private final RoleRepository roles;
    private final UserRepository users;
    private final PluginRegistry registry;
    private final TagRepository tags;
    private final LibraryRepository libraries;
    private final GameRepository games;
    private final Map<UUID, Effective> cache = new ConcurrentHashMap<>();

    public PermissionService(RoleRepository roles, UserRepository users, @Lazy PluginRegistry registry,
                             TagRepository tags, LibraryRepository libraries, GameRepository games) {
        this.roles = roles;
        this.users = users;
        this.registry = registry;
        this.tags = tags;
        this.libraries = libraries;
        this.games = games;
    }

    /**
     * Every change of roles, user rights, tags, libraries or plugins calls this
     */
    public void invalidateAll() {
        cache.clear();
    }

    /**
     * All rights with their defaults: core, plugins, and one per library and tag, allowed by default
     */
    public List<PermissionDefinition> definitions() {
        Map<String, PermissionDefinition> all = new LinkedHashMap<>();
        for (PermissionDefinition p : registry.allPermissions()) {
            all.putIfAbsent(p.key(), p);
        }
        libraries.findAll().forEach(l -> all.putIfAbsent(CorePermissions.CONTENT_LIBRARY_PREFIX + l.getId(),
                new PermissionDefinition(CorePermissions.CONTENT_LIBRARY_PREFIX + l.getId(), "Library " + l.getName(),
                        "See the games of the library " + l.getName(), true)));
        tags.findAll().forEach(t -> all.putIfAbsent(CorePermissions.CONTENT_TAG_PREFIX + t.getId(),
                new PermissionDefinition(CorePermissions.CONTENT_TAG_PREFIX + t.getId(), "Tag " + t.getName(),
                        "See games with the tag " + t.getName(), true)));
        return List.copyOf(all.values());
    }

    /**
     * All limits of core and plugins
     * @return List of limits
     */
    public List<LimitDefinition> limitDefinitions() {
        return registry.allLimits();
    }

    /**
     * Right by key
     * @param key: String key
     * @return Optional definition
     */
    public Optional<PermissionDefinition> definition(String key) {
        return definitions().stream().filter(d -> d.key().equals(key)).findFirst();
    }

    /**
     * Cached rights of a user
     * @param userId: UUID of the user, null for none
     * @return Effective rights
     */
    @Transactional(readOnly = true)
    public Effective effective(UUID userId) {
        if (userId == null) {
            return none(null);
        }
        Effective cached = cache.get(userId);
        if (cached != null && System.currentTimeMillis() - cached.computedAt() < MAX_AGE_MILLIS) {
            return cached;
        }
        Effective computed = users.findById(userId).map(this::compute).orElseGet(() -> none(userId));
        cache.put(userId, computed);
        return computed;
    }

    /**
     * Helper Method: Rights of an unknown user
     * @param userId: UUID or null
     * @return Effective without anything
     */
    private static Effective none(UUID userId) {
        return new Effective(userId, false, false, Set.of(), Map.of(), Set.of(), Set.of(), Integer.MIN_VALUE,
                System.currentTimeMillis());
    }

    /**
     * The user's roles, highest priority first, assignments to deleted roles are ignored
     */
    public List<RoleEntity> rolesOf(UserEntity user) {
        Set<UUID> ids = new HashSet<>();
        user.getRoleAssignments().forEach(a -> ids.add(a.roleId()));
        return roles.findAllById(ids).stream()
                .sorted(Comparator.comparingInt(RoleEntity::getPriority).reversed())
                .toList();
    }

    /**
     * Helper Method: Rights from roles and personal adjustments
     * @param user: UserEntity
     * @return Effective rights
     */
    private Effective compute(UserEntity user) {
        List<RoleEntity> userRoles = rolesOf(user);
        boolean admin = userRoles.stream().anyMatch(RoleEntity::isAdminRole);
        int top = userRoles.isEmpty() ? Integer.MIN_VALUE : userRoles.getFirst().getPriority();
        Set<String> allowed = new HashSet<>();
        Set<UUID> deniedLibraries = new HashSet<>();
        Set<UUID> deniedTags = new HashSet<>();
        for (PermissionDefinition d : definitions()) {
            boolean ok = admin || decide(d, user, userRoles).allowed();
            if (ok) {
                allowed.add(d.key());
            } else if (d.key().startsWith(CorePermissions.CONTENT_LIBRARY_PREFIX)) {
                deniedLibraries.add(UUID.fromString(d.key().substring(CorePermissions.CONTENT_LIBRARY_PREFIX.length())));
            } else if (d.key().startsWith(CorePermissions.CONTENT_TAG_PREFIX)) {
                deniedTags.add(UUID.fromString(d.key().substring(CorePermissions.CONTENT_TAG_PREFIX.length())));
            }
        }
        Map<String, Long> limits = new HashMap<>();
        for (LimitDefinition l : limitDefinitions()) {
            limits.put(l.key(), admin ? LimitDefinition.UNLIMITED : limitValue(l, user, userRoles));
        }
        return new Effective(user.getId(), true, admin, Set.copyOf(allowed), Map.copyOf(limits),
                Set.copyOf(deniedLibraries), Set.copyOf(deniedTags), top, System.currentTimeMillis());
    }

    /**
     * Helper Method: Who decides a right, personal first, then roles by priority, then the default
     * @param d: PermissionDefinition right
     * @param user: UserEntity
     * @param userRoles: List of roles, highest first
     * @return Source with result and origin
     */
    private static Source decide(PermissionDefinition d, UserEntity user, List<RoleEntity> userRoles) {
        Grant personal = user.getPersonalGrants().get(d.key());
        if (personal != null) {
            return new Source(d.key(), personal == Grant.ALLOW, "personal");
        }
        for (RoleEntity role : userRoles) {
            Grant grant = role.getGrants().get(d.key());
            if (grant != null) {
                return new Source(d.key(), grant == Grant.ALLOW, "role:" + role.getName());
            }
            if (role.isFollowsDefaults() && d.grantedByDefault()) {
                return new Source(d.key(), true, "role:" + role.getName() + " (default)");
            }
        }
        return new Source(d.key(), false, "none");
    }

    /**
     * Helper Method: Limit from personal value, else first role with a value, else default
     * @param l: LimitDefinition limit
     * @param user: UserEntity
     * @param userRoles: List of roles, highest first
     * @return long value
     */
    private static long limitValue(LimitDefinition l, UserEntity user, List<RoleEntity> userRoles) {
        Long personal = user.getPersonalLimits().get(l.key());
        if (personal != null) return personal;
        for (RoleEntity role : userRoles) {
            Long value = role.getLimits().get(l.key());
            if (value != null) return value;
        }
        return l.defaultValue();
    }

    /**
     * For the admin UI: every right of the user and what decided it
     */
    @Transactional(readOnly = true)
    public List<Source> explain(UUID userId) {
        Optional<UserEntity> user = users.findById(userId);
        if (user.isEmpty()) return List.of();
        List<RoleEntity> userRoles = rolesOf(user.get());
        boolean admin = userRoles.stream().anyMatch(RoleEntity::isAdminRole);
        List<Source> result = new ArrayList<>();
        for (PermissionDefinition d : definitions()) {
            result.add(admin ? new Source(d.key(), true, "role:" + userRoles.getFirst().getName() + " (admin)")
                    : decide(d, user.get(), userRoles));
        }
        return result;
    }


    /**
     * User has a right
     * @param userId: UUID of the user
     * @param permission: String key
     * @return true if allowed, false for unknown users
     */
    @Override
    public boolean has(UUID userId, String permission) {
        return effective(userId).has(permission);
    }

    /**
     * Limit of a user
     * @param userId: UUID of the user
     * @param limit: String key
     * @return long value, default of the definition for unknown users
     */
    @Override
    public long limit(UUID userId, String limit) {
        Effective e = effective(userId);
        if (!e.exists() || (!e.admin() && !e.limits().containsKey(limit))) {
            // unknown user / limit: the definition's default, unknown limit: none
            return limitDefinitions().stream().filter(l -> l.key().equals(limit)).findFirst()
                    .map(LimitDefinition::defaultValue).orElse(LimitDefinition.UNLIMITED);
        }
        return e.limit(limit);
    }

    /**
     * Limit in bytes for an "_mb" limit, Long.MAX_VALUE for unlimited
     */
    public long limitBytes(UUID userId, String limitMb) {
        long mb = limit(userId, limitMb);
        return mb == LimitDefinition.UNLIMITED ? Long.MAX_VALUE : mb * 1024L * 1024L;
    }

    /**
     * User may see the game, library and tags allowed
     * @param userId: UUID of the user
     * @param gameId: UUID of the game
     * @return true if visible
     */
    @Override
    @Transactional(readOnly = true)
    public boolean canSeeGame(UUID userId, UUID gameId) {
        Effective e = effective(userId);
        if (!e.exists()) return false;
        if (e.admin()) return true;
        return games.findById(gameId).map(g -> canSee(e, g.getLibraryId(), g.getTagIds())).orElse(false);
    }

    /**
     * May the user see this game? Game managers see every game, others not those of a denied library or with a
     * denied tag, hidden games are answered like missing ones, 404
     */
    public boolean visible(UUID userId, org.fream.gamemanagement.database.game.Game game) {
        Effective e = effective(userId);
        return game != null && (e.has(CorePermissions.ADMIN_GAMES) || canSee(e, game.getLibraryId(), game.getTagIds()));
    }

    /**
     * A game with this library and these tags: visible for these effective rights, content rights only?
     */
    public static boolean canSee(Effective e, UUID libraryId, Collection<UUID> tagIds) {
        if (e.admin()) return true;
        if (!e.exists()) return false;
        if (libraryId != null && e.deniedLibraries().contains(libraryId)) return false;
        for (UUID tag : tagIds) {
            if (e.deniedTags().contains(tag)) return false;
        }
        return true;
    }
}
