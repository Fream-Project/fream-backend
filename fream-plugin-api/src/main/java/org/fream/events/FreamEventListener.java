package org.fream.events;

/**
 * Receives core events of one type, Spring bean of the plugin
 * @param <E> event type, subtypes too
 */
public interface FreamEventListener<E extends FreamEvent> {

    /**
     * Type of events to receive
     * @return Class of the event
     */
    Class<E> eventType();

    /**
     * Called for every event of the type
     * @param event: E event that happened
     */
    void onEvent(E event);
}
