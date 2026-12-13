package org.fream.plugin;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Notification for one user, sent with PluginNotifier
 * Texts per language like de or en, client shows its language, else English, else the first one
 * @param title: Map short line per language, at most MAX_TITLE_CHARS each
 * @param text: Map message per language, at most MAX_TEXT_CHARS each
 * @param link: String client page below /screens/ opened on click, e.g. /screens/catalog/game/<id>, null for none
 */
public record PluginNotification(Map<String, String> title, Map<String, String> text, String link) {

    /**
     * Copies the maps, null becomes empty
     */
    public PluginNotification {
        title = title == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(title));
        text = text == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(text));
    }

    /**
     * Notification without link
     * @param title: Map title per language
     * @param text: Map text per language
     * @return PluginNotification without link
     */
    public static PluginNotification of(Map<String, String> title, Map<String, String> text) {
        return new PluginNotification(title, text, null);
    }

    /**
     * Same notification opening a link on click
     * @param link: String client page below /screens/
     * @return PluginNotification with link
     */
    public PluginNotification withLink(String link) {
        return new PluginNotification(title, text, link);
    }
}
