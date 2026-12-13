package org.fream.gamemanagement;

import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Service managing real-time task progress tracking and SSE emitter streams
 * for background processes like library scans or runtime downloads
 */
@Service
@Slf4j
public class TaskProgressService implements TaskProgressServiceInternal {

    /**
     * Open SSE stream of a task
     * @param name: String task
     * @param emitter: SseEmitter of the client
     */
    public record NotificationEmitter(String name, SseEmitter emitter) {}

    private final List<NotificationEmitter> emitters = new CopyOnWriteArrayList<>();
    private final Map<String, String> activeTasks = new ConcurrentHashMap<>();
    private final Map<String, String> links = new ConcurrentHashMap<>();
    /**
     * A path inside the admin panel: one slash at the start, no scheme or host, no spaces or quotes
     */
    private static final java.util.regex.Pattern LINK = java.util.regex.Pattern.compile("/(?!/)[A-Za-z0-9._~/#?=&%:-]{0,300}");

    /**
     * Registers a new background task and sets its initial status message
     * @param name Unique task identifier
     * @param initialMessage Initial progress message
     */
    @Override
    public void startTask(String name, String initialMessage) {
        activeTasks.put(name, initialMessage != null ? initialMessage : "Task started...");
        sendUpdate(name, activeTasks.get(name));
    }

    /**
     * Starts a task whose entry in the admin task list opens a page
     * @param name: String task
     * @param initialMessage: String first message
     * @param link: String admin path starting with one slash, else ignored
     */
    @Override
    public void startTask(String name, String initialMessage, String link) {
        if (validLink(link)) links.put(name, link);
        else links.remove(name);
        startTask(name, initialMessage);
    }

    /**
     * Links of running tasks
     * @return Map task to admin path
     */
    @Override
    public Map<String, String> links() {
        Map<String, String> out = new java.util.HashMap<>();
        links.forEach((name, link) -> {
            if (activeTasks.containsKey(name)) out.put(name, link);
        });
        return out;
    }

    /**
     * Whether a link of a task may be shown, a path inside the admin panel
     */
    static boolean validLink(String link) {
        return link != null && LINK.matcher(link).matches();
    }

    /**
     * Server sent events must reach the browser at once, reverse proxies buffer by default
     * With nginx the small init event never arrived and the admin UI stayed at Connecting
     * This header switches buffering off for the stream without proxy config
     * @param response Response of the SSE request
     */
    public static void disableProxyBuffering(HttpServletResponse response) {
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Cache-Control", "no-cache");
    }

    /**
     * Creates a new SSE emitter stream for a client listening to a specific task
     * @param name Task name
     * @return Configured SseEmitter instance
     */
    @Override
    public SseEmitter createEmitter(String name) {
        // infinite timeout
        SseEmitter emitter = new SseEmitter(0L);
        NotificationEmitter notificationEmitter = new NotificationEmitter(name, emitter);
        emitters.add(notificationEmitter);

        try {
            String currentStatus = activeTasks.getOrDefault(name, "Connected");
            emitter.send(SseEmitter.event().name("init").data(currentStatus));
        } catch (Exception e) {
            log.warn("[TaskProgressService] Could not send init event for task {}", name, e);
        }

        emitter.onCompletion(() -> emitters.remove(notificationEmitter));
        emitter.onTimeout(() -> emitters.remove(notificationEmitter));
        emitter.onError((_) -> emitters.remove(notificationEmitter));

        return emitter;
    }

    /**
     * Sends a progress update to all clients connected to the specified task
     * @param name Task identifier
     * @param message Updated progress message
     */
    @Override
    public void sendUpdate(String name, String message) {
        activeTasks.put(name, message);
        for (NotificationEmitter emitter : emitters.stream().filter(e -> e.name().equals(name)).toList()) {
            try {
                emitter.emitter().send(SseEmitter.event().name("update").data(message));
            } catch (Exception e) {
                emitter.emitter().completeWithError(e);
                emitters.remove(emitter);
            }
        }
    }

    /**
     * Signals task completion, notifies clients with a final message, and cleans up streams
     * @param name Task identifier
     * @param finalMessage Final task completion message
     */
    @Override
    public void finishTask(String name, String finalMessage) {
        String msg = (finalMessage != null && !finalMessage.isBlank()) ? finalMessage : "Task finished!";
        List<NotificationEmitter> remove = new ArrayList<>();

        for (NotificationEmitter emitter : emitters.stream().filter(e -> e.name().equals(name)).toList()) {
            try {
                emitter.emitter().send(SseEmitter.event().name("complete").data(msg));
            } catch (Exception e) {
                log.warn("[TaskProgressService] Client disconnected before 'complete' could be sent for task {}", name);
            } finally {
                emitter.emitter().complete();
                remove.add(emitter);
            }
        }

        emitters.removeAll(remove);
        activeTasks.remove(name);
        links.remove(name);
    }

    /**
     * Backwards-compatibility helper for library scanning
     * @param name Task identifier
     */
    @Override
    public void finishScan(String name) {
        finishTask(name, "Scan finished!");
    }

    /**
     * Currently running tasks, pings every open stream, drops dead ones, keeps idle ones alive behind proxies
     * Only real tasks, a client listening to a finished task does not keep it running
     * @return List of active task names
     */
    @Override
    public List<String> getActiveEmitters() {
        // Clean up dead emitters
        List<NotificationEmitter> deadEmitters = new ArrayList<>();
        for (NotificationEmitter e : emitters) {
            try {
                e.emitter().send(SseEmitter.event().comment("ping"));
            } catch (Exception ex) {
                deadEmitters.add(e);
            }
        }
        emitters.removeAll(deadEmitters);

        return new ArrayList<>(activeTasks.keySet());
    }
}