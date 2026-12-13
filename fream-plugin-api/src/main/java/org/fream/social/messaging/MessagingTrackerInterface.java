package org.fream.social.messaging;

import java.util.Set;
import java.util.UUID;

/**
 * Public operations of {@link MessagingTracker} for controllers, services and plugins
 */
public interface MessagingTrackerInterface {

    /**
     * Track a Message for a User
     * @param receiverId UUID of the receiving User
     * @param messageId UUID of the Message
     */
    void trackMessage(UUID receiverId, UUID messageId);

    /**
     * Pull all Messages for a User
     * @param meId UUID of the User
     * @return Set of Message UUIDs
     */
    Set<UUID> pullMessages(UUID meId);
}
