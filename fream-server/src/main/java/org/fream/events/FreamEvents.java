package org.fream.events;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Publishes core events, delivery in FreamEventDispatcher
 */
@Component
public class FreamEvents {

    private final ApplicationEventPublisher publisher;

    public FreamEvents(ApplicationEventPublisher publisher) {
        this.publisher = publisher;
    }

    /**
     * Publishes a core event
     * @param event: FreamEvent that happened
     */
    public void publish(FreamEvent event) {
        publisher.publishEvent(event);
    }
}
