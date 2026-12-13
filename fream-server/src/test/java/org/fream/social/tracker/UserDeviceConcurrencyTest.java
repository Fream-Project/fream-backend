package org.fream.social.tracker;

import org.fream.social.tracker.device.UserDeviceRepository;
import org.fream.social.tracker.device.UserDeviceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Several windows of a client send heartbeats at the same moment: the first sight of a device must create exactly
 * one row and never fail, it did: both requests inserted, unique key violation, 500. Without a test transaction,
 * like in the running server
 */
@SpringBootTest
@ActiveProfiles("test")
class UserDeviceConcurrencyTest {

    @Autowired
    private UserDeviceService userDeviceService;

    @Autowired
    private UserDeviceRepository repository;

    private final List<UUID> users = new ArrayList<>();

    /**
     * Cleanup after each test
     */
    @AfterEach
    void cleanUp() {
        for (UUID user : users) {
            repository.deleteAll(repository.findAllByUserUUID(user));
        }
    }

    /**
     * Simultaneous first heartbeats create one device
     */
    @Test
    void simultaneousFirstHeartbeatsCreateOneDevice() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            for (int round = 0; round < 20; round++) {
                UUID user = UUID.randomUUID();
                users.add(user);
                String device = UUID.randomUUID().toString();
                CountDownLatch start = new CountDownLatch(1);
                List<Future<?>> calls = new ArrayList<>();
                for (int i = 0; i < 8; i++) {
                    calls.add(pool.submit(() -> {
                        start.await();
                        return userDeviceService.recordSeen(user, device, "Handheld");
                    }));
                }
                start.countDown();
                for (Future<?> call : calls) {
                    call.get();
                }
                assertEquals(1, repository.findAllByUserUUID(user).size());
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
