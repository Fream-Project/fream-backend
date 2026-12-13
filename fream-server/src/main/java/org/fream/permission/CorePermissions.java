package org.fream.permission;

import org.fream.plugin.LimitDefinition;
import org.fream.plugin.PermissionContributor;
import org.fream.plugin.PermissionDefinition;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * The rights and limits of the core, new ones: add a constant and a line to {@link #PERMISSIONS} / {@link #LIMITS},
 * then use @RequiresPermission(CorePermissions.X) on the endpoint
 */
@Component
@Order(0)
public class CorePermissions implements PermissionContributor {

    // Account and profile
    public static final String ACCOUNT_LOGIN = "account.login";
    public static final String QUICKCONNECT_APPROVE = "account.quickconnect.approve";
    public static final String PROFILE_EDIT = "profile.edit";
    public static final String PROFILE_MEDIA_PICTURE = "profile.media.picture";
    public static final String PROFILE_MEDIA_FRAME = "profile.media.frame";
    public static final String PROFILE_MEDIA_BACKGROUND = "profile.media.background";
    public static final String PROFILE_MEDIA_CARD = "profile.media.card";
    public static final String DEVICES_MANAGE = "devices.manage";
    // Games
    public static final String STORE_VIEW = "store.view";
    public static final String GAME_ACQUIRE = "game.acquire";
    public static final String GAME_DOWNLOAD = "game.download";
    public static final String RUNTIME_DOWNLOAD = "runtime.download";
    public static final String SAVEGAME_SYNC = "savegame.sync";
    public static final String COMMENT_READ = "comment.read";
    public static final String COMMENT_WRITE = "comment.write";
    public static final String COMMENT_MEDIA = "comment.media";
    // Social
    public static final String FRIENDS_USE = "friends.use";
    public static final String USERS_SEARCH = "users.search";
    public static final String PROFILE_VIEW_OTHERS = "profile.view.others";
    public static final String CHAT_USE = "chat.use";
    public static final String CHAT_GROUP_CREATE = "chat.group.create";
    public static final String CHAT_ATTACHMENTS = "chat.attachments";
    public static final String CHAT_GIFS = "chat.gifs";
    public static final String CALL_VOICE = "call.voice";
    public static final String CALL_SCREENSHARE = "call.screenshare";
    // Multiplayer and Remote Play
    public static final String MULTIPLAYER_CREATE = "multiplayer.create";
    public static final String MULTIPLAYER_JOIN = "multiplayer.join";
    public static final String MULTIPLAYER_INVITE = "multiplayer.invite";
    public static final String REMOTEPLAY_OWN = "remoteplay.own";
    public static final String REMOTEPLAY_HOST = "remoteplay.host";
    public static final String REMOTEPLAY_JOIN = "remoteplay.join";
    // Moderation
    public static final String MODERATION_COMMENTS_DELETE = "moderation.comments.delete";
    public static final String MODERATION_USERS_LOCK = "moderation.users.lock";
    public static final String MODERATION_LOBBIES_DELETE = "moderation.lobbies.delete";
    // Administration
    public static final String ADMIN_PANEL = "admin.panel";
    public static final String ADMIN_GAMES = "admin.games.manage";
    public static final String ADMIN_LIBRARIES = "admin.libraries.manage";
    public static final String ADMIN_EXECUTORS = "admin.executors.manage";
    public static final String ADMIN_RUNTIMES = "admin.runtimes.manage";
    public static final String ADMIN_USERS_VIEW = "admin.users.view";
    public static final String ADMIN_USERS_MANAGE = "admin.users.manage";
    public static final String ADMIN_ROLES = "admin.roles.manage";
    public static final String ADMIN_SETTINGS = "admin.settings.manage";
    public static final String ADMIN_SSO = "admin.sso.manage";
    public static final String ADMIN_PLUGINS = "admin.plugins.manage";
    public static final String ADMIN_RESTART = "admin.system.restart";

    // Limits
    public static final String LIMIT_SAVEGAME_HISTORY = "savegame.history";
    public static final String LIMIT_CHAT_ATTACHMENT_MB = "chat.attachment_mb";
    public static final String LIMIT_COMMENT_ATTACHMENT_MB = "comment.attachment_mb";
    public static final String LIMIT_PROFILE_MEDIA_MB = "profile.media_mb";

    /**
     * Content rights: libraries and tags, one per library / tag, allowed for roles that follow the defaults
     */
    public static final String CONTENT_LIBRARY_PREFIX = "content.library.";
    public static final String CONTENT_TAG_PREFIX = "content.tag.";

    static final List<PermissionDefinition> PERMISSIONS = List.of(
            p(ACCOUNT_LOGIN, "Log in", "May log in at all; without it the account is locked (also open sessions)", true),
            p(QUICKCONNECT_APPROVE, "Approve device login", "Log another device in with a code", true),
            p(PROFILE_EDIT, "Edit profile", "Change name, description and other profile fields", true),
            p(PROFILE_MEDIA_PICTURE, "Profile picture", "Upload a profile picture", true),
            p(PROFILE_MEDIA_FRAME, "Profile frame", "Upload a frame around the profile picture", true),
            p(PROFILE_MEDIA_BACKGROUND, "Profile background", "Upload a profile page background", true),
            p(PROFILE_MEDIA_CARD, "Profile card background", "Upload a background of the user card", true),
            p(DEVICES_MANAGE, "Manage own devices", "See and remove own devices, send them commands", true),
            p(STORE_VIEW, "See the catalog", "See the games of the server", true),
            p(GAME_ACQUIRE, "Add games", "Add games to the own library", true),
            p(GAME_DOWNLOAD, "Download games", "Download games from the server", false),
            p(RUNTIME_DOWNLOAD, "Download runtimes", "Download runtimes and emulators", true),
            p(SAVEGAME_SYNC, "Cloud saves", "Upload, restore and delete own save games", true),
            p(COMMENT_READ, "Read comments", "Read comments on games and profiles", true),
            p(COMMENT_WRITE, "Write comments", "Write comments", true),
            p(COMMENT_MEDIA, "Comment attachments", "Attach pictures or videos to comments", true),
            p(FRIENDS_USE, "Friends", "Send and answer friend requests, remove friends", true),
            p(USERS_SEARCH, "Search users", "Search other users", true),
            p(PROFILE_VIEW_OTHERS, "See other profiles", "Open the profiles of other users", true),
            p(CHAT_USE, "Chat", "Chat with others", true),
            p(CHAT_GROUP_CREATE, "Create group chats", "Create group chats", true),
            p(CHAT_ATTACHMENTS, "Chat attachments", "Send files in chats", true),
            p(CHAT_GIFS, "GIF search", "Search and send GIFs", true),
            p(CALL_VOICE, "Voice chat", "Talk in the voice chat of lobbies (enforced by the clients)", true),
            p(CALL_SCREENSHARE, "Share screen", "Share the screen in the voice chat (enforced by the clients)", true),
            p(MULTIPLAYER_CREATE, "Create lobbies", "Create multiplayer lobbies", true),
            p(MULTIPLAYER_JOIN, "Join lobbies", "Join multiplayer lobbies", true),
            p(MULTIPLAYER_INVITE, "Invite", "Invite to lobbies and games", true),
            p(REMOTEPLAY_OWN, "Remote Play on own devices", "Stream between own devices", true),
            p(REMOTEPLAY_HOST, "Host Remote Play", "Let others play on this device (enforced by the clients)", true),
            p(REMOTEPLAY_JOIN, "Join Remote Play", "Play on the device of others (enforced by the clients)", true),
            p(MODERATION_COMMENTS_DELETE, "Delete any comment", "Delete comments of others", false),
            p(MODERATION_USERS_LOCK, "Lock users", "Lock and unlock accounts of users with lower roles", false),
            p(MODERATION_LOBBIES_DELETE, "Delete any lobby", "Delete lobbies of others", false),
            p(ADMIN_PANEL, "Admin panel", "Open the admin panel", false),
            p(ADMIN_GAMES, "Manage games", "Edit, identify, ignore games, change their media, tags and executors", false),
            p(ADMIN_LIBRARIES, "Manage libraries", "Add, scan and remove libraries", false),
            p(ADMIN_EXECUTORS, "Manage executors", "Edit executors and execution plans", false),
            p(ADMIN_RUNTIMES, "Manage runtimes", "Runtime sources, download, upload and remove runtimes", false),
            p(ADMIN_USERS_VIEW, "See users", "See the user list and user details", false),
            p(ADMIN_USERS_MANAGE, "Manage users", "Create, rename, delete users and set passwords", false),
            p(ADMIN_ROLES, "Manage roles", "Roles, their rights, tags and the roles and rights of users", false),
            p(ADMIN_SETTINGS, "Manage settings", "Change the server settings", false),
            p(ADMIN_SSO, "Manage SSO", "SSO providers and their role mappings", false),
            p(ADMIN_PLUGINS, "Manage plugins", "Plugin menu: install, switch, configure, delete data", false),
            p(ADMIN_RESTART, "Restart server", "Restart the server", false));

    static final List<LimitDefinition> LIMITS = List.of(
            new LimitDefinition(LIMIT_SAVEGAME_HISTORY, "Past saves per game", "Older cloud saves kept per game", 5, ""),
            new LimitDefinition(LIMIT_CHAT_ATTACHMENT_MB, "Chat attachment size", "Largest file in a chat", 25, "MB"),
            new LimitDefinition(LIMIT_COMMENT_ATTACHMENT_MB, "Comment attachment size", "Largest file on a comment", 25, "MB"),
            new LimitDefinition(LIMIT_PROFILE_MEDIA_MB, "Profile media size", "Largest profile picture / frame / background", 25, "MB"));

    /**
     * Helper Method: Short constructor of a right
     * @param key: String key
     * @param name: String display name
     * @param description: String what it allows
     * @param byDefault: boolean granted by default roles
     * @return PermissionDefinition
     */
    private static PermissionDefinition p(String key, String name, String description, boolean byDefault) {
        return new PermissionDefinition(key, name, description, byDefault);
    }

    @Override
    public List<PermissionDefinition> getPermissions() {
        return PERMISSIONS;
    }

    @Override
    public List<LimitDefinition> getLimits() {
        return LIMITS;
    }
}
