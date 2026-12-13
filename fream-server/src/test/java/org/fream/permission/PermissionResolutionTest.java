package org.fream.permission;

import org.fream.gamemanagement.database.game.GameEntity;
import org.fream.gamemanagement.database.game.GameRepository;
import org.fream.gamemanagement.database.library.LibraryEntity;
import org.fream.gamemanagement.database.library.LibraryRepository;
import org.fream.gamemanagement.database.tag.TagEntity;
import org.fream.gamemanagement.database.tag.TagRepository;
import org.fream.plugin.LimitDefinition;
import org.fream.plugin.PermissionDefinition;
import org.fream.user.UserEntity;
import org.fream.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

import static org.fream.permission.CorePermissions.*;
import static org.fream.permission.Grant.ALLOW;
import static org.fream.permission.Grant.DENY;
import static org.fream.permission.PermissionTestSupport.prio;
import static org.junit.jupiter.api.Assertions.*;

/**
 * How the rights of a user come about: roles by priority, defaults, personal adjustments, admin, limits, content
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class PermissionResolutionTest {

    @Autowired RoleRepository roles;
    @Autowired UserRepository users;
    @Autowired PermissionService permissions;
    @Autowired TagRepository tags;
    @Autowired LibraryRepository libraries;
    @Autowired GameRepository games;

    PermissionTestSupport t;

    /**
     * Setup before each test
     */
    @BeforeEach
    void setUp() {
        t = new PermissionTestSupport(roles, users, permissions);
    }

    /**
     * The standard roles exist and user gives the defaults but not downloads
     */
    @Test
    void theStandardRolesExistAndUserGivesTheDefaultsButNotDownloads() {
        RoleEntity admin = t.adminRole();
        RoleEntity user = t.userRole();
        assertTrue(admin.isAdminRole());
        assertTrue(user.isFollowsDefaults() && user.isAssignToNewUsers());
        assertTrue(admin.getPriority() > user.getPriority());

        UserEntity normal = t.user(user);
        for (PermissionDefinition d : CorePermissions.PERMISSIONS) {
            assertEquals(d.grantedByDefault(), t.allowed(normal).contains(d.key()), d.key());
        }
        assertFalse(t.allowed(normal).contains(GAME_DOWNLOAD), "no downloads by default (no piracy)");
        assertFalse(t.allowed(normal).contains(ADMIN_PANEL));
    }

    /**
     * Without roles and adjustments a user has nothing and cannot log in
     */
    @Test
    void withoutRolesAndAdjustmentsAUserHasNothingAndCannotLogIn() {
        UserEntity nobody = t.user();
        PermissionService.Effective e = permissions.effective(nobody.getId());
        assertTrue(e.exists());
        assertTrue(e.allowed().isEmpty());
        assertTrue(e.locked());
        assertEquals(Integer.MIN_VALUE, e.topPriority());
        // limits: the definitions' defaults
        assertEquals(5, permissions.limit(nobody.getId(), LIMIT_SAVEGAME_HISTORY));
    }

    /**
     * Unknown users and null have no rights
     */
    @Test
    void unknownUsersAndNullHaveNoRights() {
        assertFalse(permissions.effective(UUID.randomUUID()).exists());
        assertFalse(permissions.has(UUID.randomUUID(), ACCOUNT_LOGIN));
        assertFalse(permissions.has(null, ACCOUNT_LOGIN));
        assertFalse(permissions.canSeeGame(UUID.randomUUID(), UUID.randomUUID()));
    }

    /**
     * The highest role that says something decides
     */
    @Test
    void theHighestRoleThatSaysSomethingDecides() {
        int base = prio();
        RoleEntity low = t.role("low", base, false, Map.of(CHAT_USE, ALLOW, GAME_DOWNLOAD, ALLOW), Map.of());
        RoleEntity high = t.role("high", base + 1, false, Map.of(CHAT_USE, DENY), Map.of());
        UserEntity u = t.user(low, high, t.userRole());
        assertFalse(t.allowed(u).contains(CHAT_USE), "high denies, low allows: high wins");
        assertTrue(t.allowed(u).contains(GAME_DOWNLOAD), "only low says something about downloads");

        // the other way round: an explicit ALLOW above a DENY
        RoleEntity top = t.role("top", base + 2, false, Map.of(CHAT_USE, ALLOW), Map.of());
        u.getRoleAssignments().add(new RoleAssignment(top.getId(), RoleAssignment.MANUAL));
        users.save(u);
        permissions.invalidateAll();
        assertTrue(t.allowed(u).contains(CHAT_USE));
    }

    /**
     * A role following defaults decides for default rights it does not set
     */
    @Test
    void aRoleFollowingDefaultsDecidesForDefaultRightsItDoesNotSet() {
        // "kids" below USER denies chat: USER, follows defaults, higher allows it again
        RoleEntity kidsBelow = t.role("kids", t.belowUser(), false,
                Map.of(CHAT_USE, DENY), Map.of());
        assertTrue(t.allowed(t.user(t.userRole(), kidsBelow)).contains(CHAT_USE));
        // above USER the denial wins
        RoleEntity kidsAbove = t.role("kids", t.aboveUser(), false,
                Map.of(CHAT_USE, DENY), Map.of());
        assertFalse(t.allowed(t.user(t.userRole(), kidsAbove)).contains(CHAT_USE));
        // a non-default right is not given by "follows defaults"
        RoleEntity follower = t.role("f", prio(), true, Map.of(), Map.of());
        assertFalse(t.allowed(t.user(follower)).contains(MODERATION_COMMENTS_DELETE));
    }

    /**
     * Personal adjustments beat every role in both directions
     */
    @Test
    void personalAdjustmentsBeatEveryRoleInBothDirections() {
        RoleEntity strong = t.role("strong", prio(), false, Map.of(CHAT_USE, ALLOW, GAME_DOWNLOAD, DENY), Map.of());
        UserEntity u = t.user(strong, t.userRole());
        t.personal(u, Map.of(CHAT_USE, DENY, GAME_DOWNLOAD, ALLOW), Map.of());
        assertFalse(t.allowed(u).contains(CHAT_USE));
        assertTrue(t.allowed(u).contains(GAME_DOWNLOAD));

        // without any role: personal rights alone
        UserEntity bare = t.personal(t.user(), Map.of(ACCOUNT_LOGIN, ALLOW, CHAT_USE, ALLOW), Map.of());
        assertEquals(java.util.Set.of(ACCOUNT_LOGIN, CHAT_USE), t.allowed(bare));
    }

    /**
     * Admins have everything no limits and cannot be locked personally
     */
    @Test
    void adminsHaveEverythingNoLimitsAndCannotBeLockedPersonally() {
        UserEntity admin = t.personal(t.user(t.adminRole()), Map.of(ACCOUNT_LOGIN, DENY, CHAT_USE, DENY),
                Map.of(LIMIT_CHAT_ATTACHMENT_MB, 1L));
        PermissionService.Effective e = permissions.effective(admin.getId());
        assertTrue(e.admin());
        assertFalse(e.locked(), "the admin role cannot be locked by a personal adjustment");
        assertTrue(e.has(CHAT_USE));
        assertTrue(e.has("plugin.whatever.use"), "even rights nobody declared");
        assertEquals(LimitDefinition.UNLIMITED, permissions.limit(admin.getId(), LIMIT_CHAT_ATTACHMENT_MB));
        assertEquals(Integer.MAX_VALUE, e.topPriority());
        assertTrue(permissions.limitBytes(admin.getId(), LIMIT_CHAT_ATTACHMENT_MB) == Long.MAX_VALUE);
    }

    /**
     * Limits come from personal then the highest role then the default
     */
    @Test
    void limitsComeFromPersonalThenTheHighestRoleThenTheDefault() {
        int base = prio();
        RoleEntity low = t.role("low", base, false, Map.of(), Map.of(LIMIT_CHAT_ATTACHMENT_MB, 100L));
        RoleEntity high = t.role("high", base + 1, false, Map.of(), Map.of(LIMIT_CHAT_ATTACHMENT_MB, 10L));
        UserEntity u = t.user(low, high);
        assertEquals(10, permissions.limit(u.getId(), LIMIT_CHAT_ATTACHMENT_MB));
        assertEquals(10L * 1024 * 1024, permissions.limitBytes(u.getId(), LIMIT_CHAT_ATTACHMENT_MB));
        assertEquals(25, permissions.limit(u.getId(), LIMIT_COMMENT_ATTACHMENT_MB), "nobody sets it: default");
        t.personal(u, Map.of(), Map.of(LIMIT_CHAT_ATTACHMENT_MB, LimitDefinition.UNLIMITED));
        assertEquals(LimitDefinition.UNLIMITED, permissions.limit(u.getId(), LIMIT_CHAT_ATTACHMENT_MB));
        assertEquals(Long.MAX_VALUE, permissions.limitBytes(u.getId(), LIMIT_CHAT_ATTACHMENT_MB));
        assertEquals(LimitDefinition.UNLIMITED, permissions.limit(u.getId(), "no.such.limit"));
    }

    /**
     * Denied tags and libraries hide games unless a personal adjustment allows them
     */
    @Test
    void deniedTagsAndLibrariesHideGamesUnlessAPersonalAdjustmentAllowsThem() {
        TagEntity fsk18 = tag("FSK 18");
        TagEntity coop = tag("Coop");
        LibraryEntity hiddenLibrary = library("hidden");
        GameEntity adult = game(null, fsk18, coop);
        GameEntity family = game(null, coop);
        GameEntity inHidden = game(hiddenLibrary);
        permissions.invalidateAll();

        RoleEntity kids = t.role("kids", t.aboveUser(), false,
                Map.of(CONTENT_TAG_PREFIX + fsk18.getId(), DENY, CONTENT_LIBRARY_PREFIX + hiddenLibrary.getId(), DENY), Map.of());
        UserEntity child = t.user(t.userRole(), kids);
        assertFalse(permissions.canSeeGame(child.getId(), adult.getId()), "one denied tag is enough");
        assertTrue(permissions.canSeeGame(child.getId(), family.getId()));
        assertFalse(permissions.canSeeGame(child.getId(), inHidden.getId()));
        assertFalse(permissions.canSeeGame(child.getId(), UUID.randomUUID()), "unknown game");

        UserEntity grownUp = t.user(t.userRole());
        assertTrue(permissions.canSeeGame(grownUp.getId(), adult.getId()), "USER follows defaults: tags allowed");
        assertTrue(permissions.canSeeGame(grownUp.getId(), inHidden.getId()));

        t.personal(child, Map.of(CONTENT_TAG_PREFIX + fsk18.getId(), ALLOW), Map.of());
        assertTrue(permissions.canSeeGame(child.getId(), adult.getId()), "personal exception for one tag");
        assertFalse(permissions.canSeeGame(child.getId(), inHidden.getId()));

        // game managers see everything, they must be able to edit it
        RoleEntity manager = t.role("mgr", prio(), false, Map.of(ADMIN_GAMES, ALLOW), Map.of());
        UserEntity m = t.user(kids, manager);
        assertTrue(permissions.visible(m.getId(), adult));

        // without any role nothing is visible
        assertFalse(permissions.canSeeGame(t.user().getId(), family.getId()));
    }

    /**
     * New tags and libraries appear as rights and unknown role assignments are ignored
     */
    @Test
    void newTagsAndLibrariesAppearAsRightsAndUnknownRoleAssignmentsAreIgnored() {
        TagEntity tag = tag("new-tag");
        LibraryEntity lib = library("new-lib");
        permissions.invalidateAll();
        assertTrue(permissions.definition(CONTENT_TAG_PREFIX + tag.getId()).isPresent());
        assertTrue(permissions.definition(CONTENT_LIBRARY_PREFIX + lib.getId()).isPresent());

        UserEntity u = t.user(t.userRole());
        // deleted role
        u.getRoleAssignments().add(new RoleAssignment(UUID.randomUUID(), RoleAssignment.MANUAL));
        users.save(u);
        permissions.invalidateAll();
        assertTrue(t.allowed(u).contains(CHAT_USE), "a dangling assignment breaks nothing");
    }

    /**
     * The cache is cleared by changes
     */
    @Test
    void theCacheIsClearedByChanges() {
        RoleEntity r = t.role("c", prio(), false, Map.of(CHAT_USE, ALLOW, ACCOUNT_LOGIN, ALLOW), Map.of());
        UserEntity u = t.user(r);
        assertTrue(permissions.has(u.getId(), CHAT_USE));
        r.getGrants().put(CHAT_USE, DENY);
        roles.save(r);
        assertTrue(permissions.has(u.getId(), CHAT_USE), "cached until invalidated");
        permissions.invalidateAll();
        assertFalse(permissions.has(u.getId(), CHAT_USE));
    }

    /**
     * Explain names what decided
     */
    @Test
    void explainNamesWhatDecided() {
        RoleEntity r = t.role("why", prio(), false, Map.of(CHAT_USE, DENY), Map.of());
        UserEntity u = t.personal(t.user(r, t.userRole()), Map.of(GAME_DOWNLOAD, ALLOW), Map.of());
        Map<String, PermissionService.Source> by = new java.util.HashMap<>();
        permissions.explain(u.getId()).forEach(s -> by.put(s.key(), s));
        assertEquals("personal", by.get(GAME_DOWNLOAD).decidedBy());
        assertTrue(by.get(CHAT_USE).decidedBy().startsWith("role:why"));
        assertFalse(by.get(CHAT_USE).allowed());
        assertTrue(by.get(FRIENDS_USE).decidedBy().endsWith("(default)"));
        assertEquals("none", by.get(MODERATION_USERS_LOCK).decidedBy());
        assertTrue(permissions.explain(UUID.randomUUID()).isEmpty());
    }

    /**
     * Helper Method: Stored tag
     * @param name: String tag name
     * @return TagEntity tag
     */
    private TagEntity tag(String name) {
        TagEntity tag = new TagEntity();
        tag.setName(name + "-" + UUID.randomUUID().toString().substring(0, 6));
        return tags.save(tag);
    }

    /**
     * Helper Method: Stored library
     * @param name: String library name
     * @return LibraryEntity library
     */
    private LibraryEntity library(String name) {
        LibraryEntity lib = new LibraryEntity();
        lib.setName(name + "-" + UUID.randomUUID().toString().substring(0, 6));
        lib.setFolderPath("/tmp/" + UUID.randomUUID());
        return libraries.save(lib);
    }

    /**
     * Helper Method: Stored game in a library with tags
     * @param library: LibraryEntity library
     * @param gameTags: TagEntity array tags of the game
     * @return GameEntity game
     */
    private GameEntity game(LibraryEntity library, TagEntity... gameTags) {
        GameEntity game = new GameEntity();
        game.setTitle("g-" + UUID.randomUUID());
        game.setLibrary(library);
        game.setFolderName("f-" + UUID.randomUUID());
        for (TagEntity tag : gameTags) game.getTagIds().add(tag.getId());
        return games.save(game);
    }
}
