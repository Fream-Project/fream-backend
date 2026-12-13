package org.fream.authentication.quickconnect;

import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Quick connect, a client without login shows a short code, a logged in client enters it and the waiting one gets logged in
 * Waiting client holds a random session secret and polls with it, code on screen only good for CODE_TTL
 * Approving needs a logged in user, lookups and approvals rate limited per user against guessing
 * Everything in memory, a restart ends the pending sessions
 */
@Service
public class QuickConnectService implements QuickConnectServiceInterface {

    /**
     * How long one code is valid before the next one replaces it
     */
    public static final Duration CODE_TTL = Duration.ofSeconds(30);
    /**
     * Session nobody polls this long is dropped, client closed or moved on
     */
    static final Duration SESSION_IDLE_TTL = Duration.ofSeconds(60);
    /**
     * Max code lookups and approvals per user and minute
     */
    static final int MAX_ATTEMPTS_PER_MINUTE = 10;
    /**
     * Upper bound of waiting sessions, guard against flooding the start endpoint without login
     */
    static final int MAX_SESSIONS = 500;

    /**
     * Unambiguous characters without 0, O, 1, I, L, 31^6 about 8.9e8 codes
     */
    private static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final int CODE_LENGTH = 6;

    private final SecureRandom random = new SecureRandom();
    private final Clock clock;

    private final Map<String, Session> sessionsBySecret = new HashMap<>();
    private final Map<String, Session> sessionsByCode = new HashMap<>();
    private final Map<UUID, Deque<Instant>> attemptsByUser = new HashMap<>();

    public QuickConnectService() {
        this(Clock.systemUTC());
    }

    QuickConnectService(Clock clock) {
        this.clock = clock;
    }

    /**
     * Waiting device with its secret, current code and approver
     */
    private static final class Session {
        final String secret;
        final String deviceName;
        String code;
        Instant codeIssuedAt;
        Instant lastSeen;
        UUID approvedBy;

        Session(String secret, String deviceName) {
            this.secret = secret;
            this.deviceName = deviceName;
        }
    }

    /**
     * Starts a waiting session
     * @param deviceName: String name of the device
     * @return Optional secret and first code, empty when too many sessions wait
     */
    @Override
    public synchronized Optional<Map.Entry<String, CodeInfo>> start(String deviceName) {
        purgeIdle();
        if (sessionsBySecret.size() >= MAX_SESSIONS) {
            return Optional.empty();
        }
        String secret = randomSecret();
        Session session = new Session(secret, sanitizeDeviceName(deviceName));
        session.lastSeen = now();
        issueCode(session);
        sessionsBySecret.put(secret, session);
        return Optional.of(Map.entry(secret, codeInfo(session)));
    }

    /**
     * Called by the waiting client, approved ends the session
     * @param secret: String session secret
     * @return PollResult approved, pending with current code or unknown
     */
    @Override
    public synchronized PollResult poll(String secret) {
        purgeIdle();
        Session session = secret == null ? null : sessionsBySecret.get(secret);
        if (session == null) {
            return new PollResult.Unknown();
        }
        session.lastSeen = now();
        if (session.approvedBy != null) {
            remove(session);
            return new PollResult.Approved(session.approvedBy);
        }
        if (!now().isBefore(session.codeIssuedAt.plus(CODE_TTL))) {
            issueCode(session);
        }
        return new PollResult.Pending(codeInfo(session));
    }

    /**
     * Device waiting behind a code, shown before approving
     * @param code: String code as entered
     * @param userId: UUID of the logged in user
     * @return Lookup OK with device name, INVALID or RATE_LIMITED
     */
    @Override
    public synchronized Lookup lookup(String code, UUID userId) {
        if (!countAttempt(userId)) {
            return new Lookup(CodeCheck.RATE_LIMITED, null);
        }
        return findValid(code)
                .map(s -> new Lookup(CodeCheck.OK, s.deviceName))
                .orElse(new Lookup(CodeCheck.INVALID, null));
    }

    /**
     * Logs the device behind a code in as the user on its next poll
     * @param code: String code as entered
     * @param userId: UUID of the approving user
     * @return Lookup OK with device name, INVALID or RATE_LIMITED
     */
    @Override
    public synchronized Lookup approve(String code, UUID userId) {
        if (!countAttempt(userId)) {
            return new Lookup(CodeCheck.RATE_LIMITED, null);
        }
        Optional<Session> session = findValid(code);
        if (session.isEmpty()) {
            return new Lookup(CodeCheck.INVALID, null);
        }
        session.get().approvedBy = userId;
        // code used up, session waits for the next poll of the device
        sessionsByCode.remove(session.get().code);
        return new Lookup(CodeCheck.OK, session.get().deviceName);
    }

    /**
     * Code in upper case without spaces and dashes, abc-def becomes ABCDEF
     * @param code: String code as entered
     * @return String normalized code, empty for null
     */
    public static String normalizeCode(String code) {
        return code == null ? "" : code.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    /**
     * Helper Method: Session of a code still valid and not approved
     * @param rawCode: String code as entered
     * @return Optional session
     */
    private Optional<Session> findValid(String rawCode) {
        purgeIdle();
        Session session = sessionsByCode.get(normalizeCode(rawCode));
        if (session == null || session.approvedBy != null || !now().isBefore(session.codeIssuedAt.plus(CODE_TTL))) {
            return Optional.empty();
        }
        return Optional.of(session);
    }

    /**
     * Helper Method: Counts a lookup or approval of a user
     * @param userId: UUID of the user
     * @return false when over MAX_ATTEMPTS_PER_MINUTE
     */
    private boolean countAttempt(UUID userId) {
        Instant now = now();
        Deque<Instant> attempts = attemptsByUser.computeIfAbsent(userId, k -> new ArrayDeque<>());
        while (!attempts.isEmpty() && attempts.peekFirst().isBefore(now.minus(Duration.ofMinutes(1)))) {
            attempts.pollFirst();
        }
        if (attempts.size() >= MAX_ATTEMPTS_PER_MINUTE) {
            return false;
        }
        attempts.addLast(now);
        return true;
    }

    /**
     * Helper Method: Gives a session a new unused code
     * @param session: Session to update
     */
    private void issueCode(Session session) {
        if (session.code != null) {
            sessionsByCode.remove(session.code);
        }
        String code;
        do {
            code = randomCode();
        } while (sessionsByCode.containsKey(code));
        session.code = code;
        session.codeIssuedAt = now();
        sessionsByCode.put(code, session);
    }

    /**
     * Helper Method: Code and remaining time of a session
     * @param session: Session to read
     * @return CodeInfo
     */
    private CodeInfo codeInfo(Session session) {
        long left = Duration.between(now(), session.codeIssuedAt.plus(CODE_TTL)).toMillis();
        return new CodeInfo(session.code, Math.max(0, left));
    }

    /**
     * Helper Method: Drops idle sessions and old attempt counters
     */
    private void purgeIdle() {
        Instant limit = now().minus(SESSION_IDLE_TTL);
        sessionsBySecret.values().removeIf(s -> {
            boolean idle = s.lastSeen.isBefore(limit);
            if (idle && s.code != null) sessionsByCode.remove(s.code);
            return idle;
        });
        attemptsByUser.values().removeIf(d -> d.isEmpty() || d.peekLast().isBefore(now().minus(Duration.ofMinutes(1))));
    }

    /**
     * Helper Method: Removes a session with its code
     * @param session: Session to remove
     */
    private void remove(Session session) {
        sessionsBySecret.remove(session.secret);
        if (session.code != null) sessionsByCode.remove(session.code);
    }

    /**
     * Helper Method: Random code of the alphabet
     * @return String code
     */
    private String randomCode() {
        StringBuilder sb = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    /**
     * Helper Method: Random session secret
     * @return String 32 bytes base64 url
     */
    private String randomSecret() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * Helper Method: Device name without control characters, at most 64
     * @param name: String name as sent
     * @return String clean name, empty for none
     */
    private static String sanitizeDeviceName(String name) {
        if (name == null || name.isBlank()) return "";
        String clean = name.replaceAll("\\p{Cntrl}", "").trim();
        return clean.length() > 64 ? clean.substring(0, 64) : clean;
    }

    /**
     * Helper Method: Current time of the clock
     * @return Instant now
     */
    private Instant now() {
        return clock.instant();
    }
}
