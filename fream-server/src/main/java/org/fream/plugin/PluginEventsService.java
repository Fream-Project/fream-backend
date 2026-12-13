package org.fream.plugin;

import org.fream.events.FreamEvents;
import org.fream.events.PluginEvent;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * {@link PluginEvents}: the sender is the plugin whose code calls, the data is checked and copied
 */
@Service
public class PluginEventsService implements PluginEvents {

    private static final Pattern TYPE = Pattern.compile("[a-z0-9][a-z0-9._-]{0," + (MAX_TYPE - 1) + "}");
    private static final int MAX_DEPTH = 8;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final FreamEvents events;

    public PluginEventsService(FreamEvents events) {
        this.events = events;
    }

    /**
     * Sends an event of the calling plugin to its client part
     * @param type: String event type
     * @param data: Map payload
     */
    @Override
    public void publish(String type, Map<String, ?> data) {
        String plugin = PluginCaller.of(Set.of(PluginEventsService.class))
                .orElseThrow(() -> new IllegalStateException("Plugin events are sent by plugins"));
        events.publish(event(plugin, type, data));
    }

    /**
     * The checked event of a plugin, separate from the caller check for tests
     */
    static PluginEvent event(String pluginId, String type, Map<String, ?> data) {
        if (type == null || !TYPE.matcher(type).matches()) {
            throw new IllegalArgumentException("Invalid event type: a-z, 0-9, '.', '_', '-', at most " + MAX_TYPE + " characters");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> copy = data == null ? Map.of() : (Map<String, Object>) copy(data, 0);
        if (JSON.writeValueAsString(copy).length() > MAX_DATA_CHARS) {
            throw new IllegalArgumentException("Event data larger than " + MAX_DATA_CHARS + " characters");
        }
        return new PluginEvent(pluginId, type, copy);
    }

    /**
     * An unmodifiable copy of plain data, anything else, objects of a plugin's classes is refused
     */
    private static Object copy(Object value, int depth) {
        if (depth > MAX_DEPTH) throw new IllegalArgumentException("Event data nested too deep");
        if (value == null || value instanceof String || value instanceof Boolean) return value;
        if (value instanceof Number n) {
            if (n instanceof Integer || n instanceof Long || n instanceof Double || n instanceof Float
                    || n instanceof Short || n instanceof Byte) return n;
            throw new IllegalArgumentException("Unsupported number type in event data: " + n.getClass().getSimpleName());
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (!(e.getKey() instanceof String key)) throw new IllegalArgumentException("Event data keys must be text");
                out.put(key, copy(e.getValue(), depth + 1));
            }
            return Collections.unmodifiableMap(out);
        }
        if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>();
            for (Object item : list) out.add(copy(item, depth + 1));
            return Collections.unmodifiableList(out);
        }
        throw new IllegalArgumentException("Unsupported value in event data: " + value.getClass().getSimpleName());
    }
}
