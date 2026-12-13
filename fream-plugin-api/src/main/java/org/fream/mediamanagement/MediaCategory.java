package org.fream.mediamanagement;

import com.fasterxml.jackson.annotation.JsonCreator;
import org.fream.api.OpenValue;

import java.util.List;

/**
 * What a stored medium is for, also its folder in the media storage in lower case
 * Core values are constants, plugins use plugin.<id>.<name>
 */
public final class MediaCategory extends OpenValue {

    private static final Registry<MediaCategory> REGISTRY = new Registry<>("MediaCategory", true, name -> new MediaCategory(name, false));

    public static final MediaCategory PROFILE_PICTURE = REGISTRY.core(new MediaCategory("PROFILE_PICTURE", true));
    public static final MediaCategory GAME_COVER = REGISTRY.core(new MediaCategory("GAME_COVER", true));
    public static final MediaCategory GAME_BANNER = REGISTRY.core(new MediaCategory("GAME_BANNER", true));
    public static final MediaCategory GAME_LOGO = REGISTRY.core(new MediaCategory("GAME_LOGO", true));
    public static final MediaCategory GAME_SCREENSHOT = REGISTRY.core(new MediaCategory("GAME_SCREENSHOT", true));
    public static final MediaCategory GAME_TRAILER = REGISTRY.core(new MediaCategory("GAME_TRAILER", true));
    public static final MediaCategory COMMENT_ATTACHMENT = REGISTRY.core(new MediaCategory("COMMENT_ATTACHMENT", true));
    public static final MediaCategory CHAT_ATTACHMENT = REGISTRY.core(new MediaCategory("CHAT_ATTACHMENT", true));
    public static final MediaCategory SAVE_GAME = REGISTRY.core(new MediaCategory("SAVE_GAME", true));
    public static final MediaCategory RUNTIME = REGISTRY.core(new MediaCategory("RUNTIME", true));
    public static final MediaCategory OTHER = REGISTRY.core(new MediaCategory("OTHER", true));
    public static final MediaCategory PROFILE_FRAME = REGISTRY.core(new MediaCategory("PROFILE_FRAME", true));
    public static final MediaCategory PROFILE_BACKGROUND = REGISTRY.core(new MediaCategory("PROFILE_BACKGROUND", true));
    public static final MediaCategory PROFILE_CARD_BACKGROUND = REGISTRY.core(new MediaCategory("PROFILE_CARD_BACKGROUND", true));

    private MediaCategory(String name, boolean core) {
        super(name, core);
    }

    /**
     * Value of a name
     * @param name: String core constant or plugin value name
     * @return MediaCategory instance for the name
     * @throws IllegalArgumentException unknown core name or no plugin form
     */
    @JsonCreator
    public static MediaCategory of(String name) {
        return REGISTRY.of(name);
    }

    /**
     * Media category of a plugin, files deleted with the plugin data
     * @param pluginId: String id of the plugin
     * @param name: String name inside the plugin
     * @return MediaCategory plugin.<id>.<name>
     */
    public static MediaCategory forPlugin(String pluginId, String name) {
        return of("plugin." + pluginId + "." + name);
    }

    /**
     * All known values
     * @return List of core values, then plugin values used so far
     */
    public static List<MediaCategory> values() {
        return REGISTRY.values();
    }
}
