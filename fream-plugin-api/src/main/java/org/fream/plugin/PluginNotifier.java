package org.fream.plugin;

import java.util.UUID;

/**
 * Notifications of plugins for users
 * Unlike PluginMessenger kept until a client of the user showed them, offline users see them on next start
 * Client shows them as toast, click opens the link
 */
public interface PluginNotifier {

    /**
     * Maximal title length per language
     */
    int MAX_TITLE_CHARS = 200;
    /**
     * Maximal text length per language
     */
    int MAX_TEXT_CHARS = 2000;
    /**
     * Most notifications kept per user, oldest dropped above it
     */
    int MAX_PENDING_PER_USER = 100;

    /**
     * Keeps the notification and shows it right away on online clients
     * @param pluginId: String sending plugin
     * @param userId: UUID receiver
     * @param notification: PluginNotification to show
     * @throws IllegalArgumentException missing user, no title, texts too long or link outside /screens/
     * @throws IllegalStateException plugin does not run
     */
    void notify(String pluginId, UUID userId, PluginNotification notification);
}
