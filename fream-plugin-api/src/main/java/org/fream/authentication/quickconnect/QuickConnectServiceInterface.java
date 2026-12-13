package org.fream.authentication.quickconnect;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Public operations of QuickConnectService for controllers, services and plugins
 */
public interface QuickConnectServiceInterface {

    /**
     * Current code of a waiting session
     * @param code: String code shown on the device
     * @param expiresInMs: long time the code stays valid
     */
    record CodeInfo(String code, long expiresInMs) {}

    /**
     * Result of polling a waiting session
     */
    sealed interface PollResult {
        /**
         * Still waiting, with the current code
         */
        record Pending(CodeInfo code) implements PollResult {}
        /**
         * Approved by a logged in user
         */
        record Approved(UUID userId) implements PollResult {}
        /**
         * Unknown or expired session
         */
        record Unknown() implements PollResult {}
    }

    /**
     * Result of a lookup or approval by a logged in user
     */
    enum CodeCheck { OK, INVALID, RATE_LIMITED }

    /**
     * Result of a code lookup
     * @param status: CodeCheck result
     * @param deviceName: String name of the waiting device, null if invalid
     */
    record Lookup(CodeCheck status, String deviceName) {}

    /**
     * Starts a waiting session
     * @param deviceName: String name of the device that wants to log in
     * @return Optional session secret and first code, empty when too many sessions wait
     */
    Optional<Map.Entry<String, CodeInfo>> start(String deviceName);

    /**
     * State of a waiting session
     * @param secret: String session secret from start
     * @return PollResult pending, approved or unknown
     */
    PollResult poll(String secret);

    /**
     * Checks a code before approving
     * @param code: String code the user entered
     * @param userId: UUID of the logged in user
     * @return Lookup status and device name
     */
    Lookup lookup(String code, UUID userId);

    /**
     * Approves a code, the device gets logged in as the user
     * @param code: String code the user entered
     * @param userId: UUID of the logged in user
     * @return Lookup status and device name
     */
    Lookup approve(String code, UUID userId);
}
