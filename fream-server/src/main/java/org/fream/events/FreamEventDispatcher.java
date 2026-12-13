package org.fream.events;

import org.fream.plugin.PluginChecks;
import org.fream.plugin.PluginRegistryInterface;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.util.ClassUtils;

import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Hands core events to the FreamEventListeners after the commit, rolled back events never, without transaction at once
 * Each listener on its own virtual thread, plugin listeners only while the plugin runs, exceptions logged
 */
@Slf4j
@Component
public class FreamEventDispatcher implements DisposableBean {

    private final ObjectProvider<FreamEventListener<?>> listeners;
    private final ObjectProvider<PluginRegistryInterface> registry;
    private final ExecutorService executor = Executors.newThreadPerTaskExecutor(
            Thread.ofVirtual().name("fream-event-", 0).factory());

    public FreamEventDispatcher(ObjectProvider<FreamEventListener<?>> listeners, ObjectProvider<PluginRegistryInterface> registry) {
        this.listeners = listeners;
        this.registry = registry;
    }

    /**
     * Delivers an event to every matching listener
     * @param event: FreamEvent to deliver
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void dispatch(FreamEvent event) {
        for (FreamEventListener<?> listener : listeners.orderedStream().toList()) {
            if (!listener.eventType().isInstance(event)) {
                continue;
            }
            Optional<String> plugin = pluginOf(listener);
            if (plugin.isPresent() && !registry.getObject().isEnabled(plugin.get())) {
                continue;
            }
            executor.execute(() -> deliver(listener, event));
        }
    }

    /**
     * Helper Method: Calls one listener, logs its exception
     * @param listener: FreamEventListener to call
     * @param event: FreamEvent to deliver
     */
    @SuppressWarnings("unchecked")
    private static <E extends FreamEvent> void deliver(FreamEventListener<E> listener, FreamEvent event) {
        try {
            listener.onEvent((E) event);
        } catch (RuntimeException e) {
            log.warn("[Events] {} failed on {}", ClassUtils.getUserClass(listener).getName(), event, e);
        }
    }

    /**
     * Helper Method: Plugin id of a listener in a plugin package
     * @param listener: Object listener bean
     * @return Optional plugin id, empty for core listeners
     */
    static Optional<String> pluginOf(Object listener) {
        String name = ClassUtils.getUserClass(listener).getName();
        if (!name.startsWith(PluginChecks.PLUGIN_PACKAGE_ROOT)) {
            return Optional.empty();
        }
        String rest = name.substring(PluginChecks.PLUGIN_PACKAGE_ROOT.length());
        int dot = rest.indexOf('.');
        return Optional.of((dot < 0 ? rest : rest.substring(0, dot)).replace('_', '-'));
    }

    /**
     * Stops the delivery threads
     */
    @Override
    public void destroy() {
        executor.shutdown();
    }
}
