package org.fream.plugins.demo;

import org.fream.events.CoreEvents;
import org.fream.events.FreamEventListener;
import org.fream.plugins.PluginCalls;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * The demo test plugin listens for users coming online
 */
@Component
@Profile("plugin-test")
public class DemoEventListener implements FreamEventListener<CoreEvents.UserOnline> {

    /**
     * Event type listened to
     * @return Class UserOnline
     */
    @Override
    public Class<CoreEvents.UserOnline> eventType() {
        return CoreEvents.UserOnline.class;
    }

    /**
     * Records the event
     * @param event: UserOnline user online
     */
    @Override
    public void onEvent(CoreEvents.UserOnline event) {
        PluginCalls.record("demo:online:" + event.userId());
    }
}
