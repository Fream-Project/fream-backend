package org.fream.events;

/**
 * Something that happened in the core, for plugins and the core itself
 * Events carry ids, not entities, load the rest through the service interfaces
 * Delivered to FreamEventListener after commit, on a background thread, only while the plugin runs
 * Exceptions in a listener are logged and never reach the core
 */
public interface FreamEvent {
}
