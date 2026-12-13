package org.fream.plugin;

import java.util.Optional;
import java.util.Set;

/**
 * Which plugin calls a core service
 * First stack frame outside the service, Spring proxies and the JDK decides
 * Code in org.fream.plugins.<id> is plugin <id>, the package rule of PluginCodeRules keeps plugins there
 * A core service called by a plugin that then reads something itself is the caller, not the plugin
 */
public final class PluginCaller {

    private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    private static final String[] PASSING = {"java.", "javax.", "jdk.", "sun.", "com.sun.", "org.springframework.",
            "jakarta.", "org.hibernate."};

    private PluginCaller() {
    }

    /**
     * The plugin whose code called a method of one of services, directly, or through Spring proxies
     * Empty for the core
     */
    public static Optional<String> of(Set<Class<?>> services) {
        return WALKER.walk(frames -> frames
                .map(StackWalker.StackFrame::getDeclaringClass)
                .filter(c -> c != PluginCaller.class && !belongsTo(c, services) && !passing(c))
                .findFirst())
                .flatMap(PluginCaller::pluginOf);
    }

    /**
     * Plugin id of a class in a plugin package, '_' in the package is '-' in the id
     */
    public static Optional<String> pluginOf(Class<?> type) {
        String name = type.getName();
        if (!name.startsWith(PluginChecks.PLUGIN_PACKAGE_ROOT)) return Optional.empty();
        String rest = name.substring(PluginChecks.PLUGIN_PACKAGE_ROOT.length());
        int dot = rest.indexOf('.');
        return dot <= 0 ? Optional.empty() : Optional.of(rest.substring(0, dot).replace('_', '-'));
    }

    /**
     * Helper Method: Class is one of the services or nested in one
     * @param c: Class of the frame
     * @param services: Set of service classes
     * @return true if it belongs to them
     */
    private static boolean belongsTo(Class<?> c, Set<Class<?>> services) {
        for (Class<?> s : services) {
            // Exactly the service, and its inner classes: a plugin class extending it stays a plugin
            if (c == s || c.getName().startsWith(s.getName() + "$")) return true;
        }
        return false;
    }

    /**
     * Helper Method: Frame of a proxy, Spring or the JDK
     * @param c: Class of the frame
     * @return true if skipped
     */
    private static boolean passing(Class<?> c) {
        String name = c.getName();
        // generated proxies
        if (name.contains("$$")) return true;
        for (String p : PASSING) {
            if (name.startsWith(p)) return true;
        }
        return false;
    }
}
