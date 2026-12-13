package org.fream.plugin.notification;

import org.fream.events.CoreEvents;
import org.fream.plugin.PluginNotification;
import org.fream.plugin.PluginNotifier;
import org.fream.plugin.PluginRegistryInterface;
import org.fream.social.messaging.MessagingTrackerInterface;
import org.fream.social.messaging.RawMessage;
import org.fream.social.messaging.RawMessageEntity;
import org.fream.social.messaging.RawMessageServiceInterface;
import org.fream.social.messaging.systemmessage.SystemMessage;
import org.fream.social.messaging.types.SystemMessageType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Keeps notifications of plugins until a client of the user confirms them, and announces each new one to the clients
 * that are online with a system message of type NOTIFICATION, those expire after a minute, the stored copy stays
 */
@Service
@Slf4j
public class PluginNotificationService implements PluginNotifier {

    /**
     * A page of the client: /screens/ followed by path characters, no "..", no scheme, no "//".
     */
    static final Pattern LINK = Pattern.compile("/screens/[A-Za-z0-9._~/?=&%-]{0,480}");
    static final Pattern LANGUAGE = Pattern.compile("[a-z]{2,3}(-[A-Za-z0-9]{2,8})?");

    private final PluginNotificationRepository repository;
    /**
     * Looked up when used: plugin classes may depend on this service while the registry creates them
     */
    private final ObjectProvider<PluginRegistryInterface> registry;
    private final RawMessageServiceInterface rawMessages;
    private final MessagingTrackerInterface tracker;
    private final ObjectMapper json;

    public PluginNotificationService(PluginNotificationRepository repository, ObjectProvider<PluginRegistryInterface> registry,
                                     RawMessageServiceInterface rawMessages, MessagingTrackerInterface tracker,
                                     ObjectMapper json) {
        this.repository = repository;
        this.registry = registry;
        this.rawMessages = rawMessages;
        this.tracker = tracker;
        this.json = json;
    }

    /**
     * Stores a notification of a plugin and pushes it to the user
     * @param pluginId: String plugin
     * @param userId: UUID user
     * @param notification: PluginNotification texts and link
     */
    @Override
    @Transactional
    public void notify(String pluginId, UUID userId, PluginNotification notification) {
        if (userId == null) {
            throw new IllegalArgumentException("Receiver is missing");
        }
        if (notification == null) {
            throw new IllegalArgumentException("Notification is missing");
        }
        checkTexts("Title", notification.title(), MAX_TITLE_CHARS, true);
        checkTexts("Text", notification.text(), MAX_TEXT_CHARS, false);
        String link = notification.link();
        if (link != null && (!LINK.matcher(link).matches() || link.contains("..") || link.contains("//"))) {
            throw new IllegalArgumentException("Link must be a page of the client below /screens/: " + link);
        }
        if (pluginId == null || !registry.getObject().isEnabled(pluginId)) {
            throw new IllegalStateException("Plugin " + pluginId + " does not run");
        }

        PluginNotificationEntity entity = new PluginNotificationEntity();
        entity.setId(UUID.randomUUID());
        entity.setPluginId(pluginId);
        entity.setUserId(userId);
        entity.setTitle(new LinkedHashMap<>(notification.title()));
        entity.setText(new LinkedHashMap<>(notification.text()));
        entity.setLink(link);
        entity.setCreatedAt(Instant.now());
        repository.save(entity);

        List<PluginNotificationEntity> pending = repository.findByUserIdOrderByCreatedAtAsc(userId);
        if (pending.size() > MAX_PENDING_PER_USER) {
            repository.deleteAll(pending.subList(0, pending.size() - MAX_PENDING_PER_USER));
        }

        RawMessage message = new RawMessageEntity();
        message.setChatIds(null);
        message.setMessage(new SystemMessage(SystemMessageType.NOTIFICATION, null, json.writeValueAsString(view(entity))));
        message = rawMessages.save(message);
        tracker.trackMessage(userId, message.getId());
    }

    /**
     * Notifications of the user no client has confirmed yet, oldest first
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> pending(UUID userId) {
        return repository.findByUserIdOrderByCreatedAtAsc(userId).stream().map(PluginNotificationService::view).toList();
    }

    /**
     * A client of the user has shown it. @return false if it was not, or no longer there
     */
    @Transactional
    public boolean confirm(UUID userId, UUID id) {
        return repository.findById(id).filter(n -> n.getUserId().equals(userId)).map(n -> {
            repository.delete(n);
            return true;
        }).orElse(false);
    }

    /**
     * Deletes every notification of the plugin, its data is deleted. @return how many
     */
    @Transactional
    public int deleteOfPlugin(String pluginId) {
        List<PluginNotificationEntity> all = repository.findByPluginId(pluginId);
        repository.deleteAll(all);
        return all.size();
    }

    /**
     * The notifications of a deleted user are deleted too, a Spring listener, not a FreamEventListener: that interface is for
     * plugins, a core bean implementing it would count as replaced by every plugin listener
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void userDeleted(CoreEvents.UserDeleted event) {
        repository.deleteAll(repository.findByUserId(event.userId()));
    }

    /**
     * Helper Method: Notification as JSON map
     * @param n: PluginNotificationEntity
     * @return Map of data
     */
    static Map<String, Object> view(PluginNotificationEntity n) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", n.getId());
        m.put("pluginId", n.getPluginId());
        m.put("title", n.getTitle());
        m.put("text", n.getText());
        m.put("link", n.getLink());
        m.put("createdAt", n.getCreatedAt().toString());
        return m;
    }

    /**
     * Helper Method: Texts per language within a length
     * @param what: String name for the message
     * @param texts: Map language to text
     * @param max: int maximum length
     * @param required: boolean one text needed
     */
    private static void checkTexts(String what, Map<String, String> texts, int max, boolean required) {
        if (required && texts.values().stream().noneMatch(t -> t != null && !t.isBlank())) {
            throw new IllegalArgumentException(what + " is missing");
        }
        for (Map.Entry<String, String> e : texts.entrySet()) {
            if (e.getKey() == null || !LANGUAGE.matcher(e.getKey()).matches()) {
                throw new IllegalArgumentException(what + ": invalid language " + e.getKey());
            }
            if (e.getValue() == null || e.getValue().length() > max) {
                throw new IllegalArgumentException(what + " (" + e.getKey() + ") is missing or longer than " + max + " characters");
            }
        }
    }
}
