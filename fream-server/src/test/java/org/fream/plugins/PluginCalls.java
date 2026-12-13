package org.fream.plugins;

import java.util.ArrayList;
import java.util.List;

/**
 * Lifecycle calls of the test plugins, in order
 */
public final class PluginCalls {

    private static final List<String> CALLS = new ArrayList<>();

    private PluginCalls() {
    }

    /**
     * Records a call
     * @param call: String call text
     */
    public static synchronized void record(String call) {
        CALLS.add(call);
    }

    /**
     * Recorded calls
     * @return List of calls
     */
    public static synchronized List<String> all() {
        return List.copyOf(CALLS);
    }

    /**
     * Forgets all calls
     */
    public static synchronized void clear() {
        CALLS.clear();
    }
}
