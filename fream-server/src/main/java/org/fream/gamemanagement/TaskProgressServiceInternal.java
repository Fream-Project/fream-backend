package org.fream.gamemanagement;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Live progress stream, SSE for the admin UI
 * Server-internal part of {@link TaskProgressServiceInterface}, not in the plugin API
 */
public interface TaskProgressServiceInternal extends TaskProgressServiceInterface {

    /**
     * Creates a new SSE emitter stream for a client listening to a specific task
     * @param name Task name
     * @return Configured SseEmitter instance
     */
    SseEmitter createEmitter(String name);

    /**
     * The pages of the admin panel that running tasks open, task name to path, tasks without one are missing
     */
    java.util.Map<String, String> links();
}
