package org.fream.social.messaging.types;

import com.fasterxml.jackson.annotation.JsonCreator;
import org.fream.api.OpenValue;

import java.util.List;

/**
 * Kind of a system message to a user
 * Core values are constants, plugins use plugin.<id>.<name>
 */
public final class SystemMessageType extends OpenValue {

    private static final Registry<SystemMessageType> REGISTRY = new Registry<>("SystemMessageType", true, name -> new SystemMessageType(name, false));

    public static final SystemMessageType FRIEND_REQUEST = REGISTRY.core(new SystemMessageType("FRIEND_REQUEST", true));
    public static final SystemMessageType FRIEND_REQUEST_ACCEPTED = REGISTRY.core(new SystemMessageType("FRIEND_REQUEST_ACCEPTED", true));
    public static final SystemMessageType FRIEND_REQUEST_DECLINED = REGISTRY.core(new SystemMessageType("FRIEND_REQUEST_DECLINED", true));
    public static final SystemMessageType MULTIPLAYER_INVITE = REGISTRY.core(new SystemMessageType("MULTIPLAYER_INVITE", true));
    public static final SystemMessageType ONLINE = REGISTRY.core(new SystemMessageType("ONLINE", true));
    public static final SystemMessageType OFFLINE = REGISTRY.core(new SystemMessageType("OFFLINE", true));
    public static final SystemMessageType COMMENT_RECEIVED = REGISTRY.core(new SystemMessageType("COMMENT_RECEIVED", true));
    public static final SystemMessageType GAME_STARTED = REGISTRY.core(new SystemMessageType("GAME_STARTED", true));
    public static final SystemMessageType GAME_ENDED = REGISTRY.core(new SystemMessageType("GAME_ENDED", true));
    public static final SystemMessageType USER_LEFT = REGISTRY.core(new SystemMessageType("USER_LEFT", true));
    /**
     * Notification of a plugin, payload see PluginNotifier, client shows and confirms it
     */
    public static final SystemMessageType NOTIFICATION = REGISTRY.core(new SystemMessageType("NOTIFICATION", true));

    private SystemMessageType(String name, boolean core) {
        super(name, core);
    }

    /**
     * Value of a name
     * @param name: String core constant or plugin value name
     * @return SystemMessageType instance for the name
     * @throws IllegalArgumentException unknown core name or no plugin form
     */
    @JsonCreator
    public static SystemMessageType of(String name) {
        return REGISTRY.of(name);
    }

    /**
     * All known values
     * @return List of core values, then plugin values used so far
     */
    public static List<SystemMessageType> values() {
        return REGISTRY.values();
    }
}
