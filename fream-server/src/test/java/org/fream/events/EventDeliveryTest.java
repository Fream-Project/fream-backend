package org.fream.events;

import org.fream.user.User;
import org.fream.user.UserServiceInternal;
import org.fream.user.dto.UserAdminForm;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * How events reach listeners: after commit, not after rollback, on another thread, a failing listener harms no one
 */
@SpringBootTest
@ActiveProfiles("test")
class EventDeliveryTest {

    /**
     * Event a listener got
     * @param event: FreamEvent received
     * @param thread: String name of the listener thread
     */
    record Received(FreamEvent event, String thread) {
    }

    static final BlockingQueue<Received> RECEIVED = new LinkedBlockingQueue<>();

    /**
     * Test listeners
     */
    @TestConfiguration
    static class Listeners {
        /**
         * Listener recording UserCreated
         * @return FreamEventListener listener
         */
        @Bean
        FreamEventListener<CoreEvents.UserCreated> recording() {
            return new FreamEventListener<>() {
                public Class<CoreEvents.UserCreated> eventType() {
                    return CoreEvents.UserCreated.class;
                }

                public void onEvent(CoreEvents.UserCreated event) {
                    RECEIVED.add(new Received(event, Thread.currentThread().getName()));
                }
            };
        }

        /**
         * Listener that always throws
         * @return FreamEventListener listener
         */
        @Bean
        FreamEventListener<FreamEvent> exploding() {
            return new FreamEventListener<>() {
                public Class<FreamEvent> eventType() {
                    // all events
                    return FreamEvent.class;
                }

                public void onEvent(FreamEvent event) {
                    throw new IllegalStateException("listener bug");
                }
            };
        }
    }

    @Autowired private UserServiceInternal users;
    @Autowired private TransactionTemplate transaction;

    /**
     * Setup before each test
     */
    @BeforeEach
    void clear() {
        RECEIVED.clear();
    }

    /**
     * Helper Method: Creates a user in a transaction
     * @return String username
     */
    private String create() {
        String name = "dl" + UUID.randomUUID().toString().substring(0, 8);
        users.createUser(new UserAdminForm(name, "pw-123456"));
        return name;
    }

    /**
     * Delivered after commit on another thread despite a failing listener
     */
    @Test
    void deliveredAfterCommitOnAnotherThreadDespiteAFailingListener() throws Exception {
        // the exploding listener must not break this
        String name = create();
        User user = users.findByUsername(name).orElseThrow();
        Received received = RECEIVED.poll(5, TimeUnit.SECONDS);
        assertEquals(new CoreEvents.UserCreated(user.getId()), received.event());
        assertNotEquals(Thread.currentThread().getName(), received.thread());
        assertTrue(received.thread().startsWith("fream-event-"), received.thread());
    }

    /**
     * Not delivered when the transaction rolls back
     */
    @Test
    void notDeliveredWhenTheTransactionRollsBack() throws Exception {
        String[] name = new String[1];
        try {
            transaction.executeWithoutResult(_ -> {
                name[0] = create();
                throw new IllegalStateException("roll back");
            });
        } catch (IllegalStateException expected) {
            // rolled back
        }
        assertTrue(users.findByUsername(name[0]).isEmpty(), "user rolled back");
        assertNull(RECEIVED.poll(1, TimeUnit.SECONDS), "no event for a change that did not happen");
    }

    /**
     * Delivered only after the commit not before
     */
    @Test
    void deliveredOnlyAfterTheCommitNotBefore() throws Exception {
        transaction.executeWithoutResult(_ -> {
            create();
            try {
                assertNull(RECEIVED.poll(300, TimeUnit.MILLISECONDS), "not yet: the transaction is still open");
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        });
        assertTrue(RECEIVED.poll(5, TimeUnit.SECONDS) != null, "after the commit");
    }

    /**
     * Plugin listeners are recognised
     */
    @Test
    void pluginListenersAreRecognised() {
        assertEquals(java.util.Optional.of("steam-shop-test"), FreamEventDispatcher.pluginOf(new org.fream.plugins.steam_shop_test.Listener()));
        assertEquals(java.util.Optional.empty(), FreamEventDispatcher.pluginOf(new Object()));
    }
}
