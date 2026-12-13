package org.fream.authentication.quickconnect;

import org.junit.jupiter.api.Test;

import java.time.*;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of QuickConnectService
 */
class QuickConnectServiceTest {

    /**
     * Clock the test moves forward by hand
     */
    private static final class TestClock extends Clock {
        Instant now = Instant.parse("2026-11-11T12:00:00Z");

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }

        /**
         * Helper Method: Moves the test clock forward
         * @param d: Duration time to add
         */
        void advance(Duration d) { now = now.plus(d); }
    }

    private final TestClock clock = new TestClock();
    private final QuickConnectService service = new QuickConnectService(clock);
    private final UUID user = UUID.randomUUID();

    private String startedSecret;
    private String startedCode;

    /**
     * Helper Method: Starts a quick connect session
     */
    private void startSession() {
        var started = service.start("Handheld").orElseThrow();
        startedSecret = started.getKey();
        startedCode = started.getValue().code();
        assertEquals(6, startedCode.length());
        assertEquals(30_000, started.getValue().expiresInMs());
    }

    /**
     * Approved session receives the user once
     */
    @Test
    void approvedSessionReceivesTheUserOnce() {
        startSession();
        String typed = startedCode.substring(0, 3).toLowerCase() + "-" + startedCode.substring(3);

        assertEquals(new QuickConnectServiceInterface.Lookup(QuickConnectServiceInterface.CodeCheck.OK, "Handheld"), service.lookup(typed, user));
        assertEquals(QuickConnectServiceInterface.CodeCheck.OK, service.approve(typed, user).status());
        // The code is used up
        assertEquals(QuickConnectServiceInterface.CodeCheck.INVALID, service.approve(typed, user).status());

        assertEquals(new QuickConnectServiceInterface.PollResult.Approved(user), service.poll(startedSecret));
        assertInstanceOf(QuickConnectServiceInterface.PollResult.Unknown.class, service.poll(startedSecret));
    }

    /**
     * Code rotates after thirty seconds
     */
    @Test
    void codeRotatesAfterThirtySeconds() {
        startSession();
        clock.advance(Duration.ofSeconds(31));
        assertEquals(QuickConnectServiceInterface.CodeCheck.INVALID, service.lookup(startedCode, user).status());

        var pending = assertInstanceOf(QuickConnectServiceInterface.PollResult.Pending.class, service.poll(startedSecret));
        assertNotEquals(startedCode, pending.code().code());
        assertEquals(QuickConnectServiceInterface.CodeCheck.OK, service.lookup(pending.code().code(), user).status());
    }

    /**
     * Idle sessions expire
     */
    @Test
    void idleSessionsExpire() {
        startSession();
        clock.advance(Duration.ofSeconds(61));
        assertInstanceOf(QuickConnectServiceInterface.PollResult.Unknown.class, service.poll(startedSecret));
        assertInstanceOf(QuickConnectServiceInterface.PollResult.Unknown.class, service.poll("not-a-session"));
    }

    /**
     * Guessing is rate limited
     */
    @Test
    void guessingIsRateLimited() {
        for (int i = 0; i < QuickConnectService.MAX_ATTEMPTS_PER_MINUTE; i++) {
            assertEquals(QuickConnectServiceInterface.CodeCheck.INVALID, service.lookup("AAAAAA", user).status());
        }
        assertEquals(QuickConnectServiceInterface.CodeCheck.RATE_LIMITED, service.lookup("AAAAAA", user).status());
        // Another user is not affected, after a minute the first one may try again
        assertEquals(QuickConnectServiceInterface.CodeCheck.INVALID, service.lookup("AAAAAA", UUID.randomUUID()).status());
        clock.advance(Duration.ofSeconds(61));
        assertEquals(QuickConnectServiceInterface.CodeCheck.INVALID, service.lookup("AAAAAA", user).status());
    }
}
