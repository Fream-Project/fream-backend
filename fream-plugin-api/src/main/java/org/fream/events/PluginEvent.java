package org.fream.events;

import java.util.Map;

/**
 * Event a plugin sends to other plugins through PluginEvents, e.g. a request was accepted
 * Plain data since plugins share no classes, listen with FreamEventListener<PluginEvent> and check pluginId and type
 * Events of a missing plugin simply never come
 * @param pluginId: String plugin that sent it, set by the core
 * @param type: String what happened, e.g. request.accepted
 * @param data: Map unmodifiable text, numbers, booleans, null, lists and maps of those
 */
public record PluginEvent(String pluginId, String type, Map<String, Object> data) implements FreamEvent {
}
