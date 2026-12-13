package org.fream.gamemanagement;

import java.util.List;

/**
 * Public operations of TaskProgressService for controllers, services and plugins
 */
public interface TaskProgressServiceInterface {

    /**
     * Registers a new background task and sets its initial status message
     * @param name: String unique task identifier
     * @param initialMessage: String initial progress message
     */
    void startTask(String name, String initialMessage);

    /**
     * Registers a new background task whose entry in the admin task list opens a page
     * E.g, the page of a plugin that shows the task in detail
     * @param name: String unique task identifier
     * @param initialMessage: String initial progress message
     * @param link: String admin panel path starting with one slash, e.g. /plugin/installer/installer#/activity, else
     * ignored
     */
    default void startTask(String name, String initialMessage, String link) {
        // without own link handling the link is ignored
        startTask(name, initialMessage);
    }

    /**
     * Sends a progress update to all clients connected to the task
     * @param name: String task identifier
     * @param message: String updated progress message
     */
    void sendUpdate(String name, String message);

    /**
     * Signals task completion, notifies clients with a final message and cleans up streams
     * @param name: String task identifier
     * @param finalMessage: String final task completion message
     */
    void finishTask(String name, String finalMessage);

    /**
     * Finishes a library scan task
     * @param name: String task identifier
     */
    void finishScan(String name);

    /**
     * Currently running tasks
     * Pings every open stream, removes dead ones and keeps idle ones alive behind proxies
     * Only real tasks, a client listening to a finished task does not keep it running
     * @return List of active task names
     */
    List<String> getActiveEmitters();
}
