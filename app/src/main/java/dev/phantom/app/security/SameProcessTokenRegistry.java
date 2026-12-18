package dev.phantom.app.security;

import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

// Single-use cryptographic tokens replacing the old global 5-second window.
// Each token is bound to (action, targetPackage, expiresAt) and is consumed
// atomically on first use, eliminating the TOCTOU race.
public final class SameProcessTokenRegistry {
    public interface Clock {
        long now();
    }

    public static final long TOKEN_TTL_MS = 5_000;

    private static final class Entry {
        final String action;
        final String targetPackage;
        final long expiresAt;
        // Non-null only for multi-stage tokens bound to a PackageInstaller session.
        final Integer sessionId;
        final boolean multiStage;

        Entry(String action, String targetPackage, long expiresAt, Integer sessionId, boolean multiStage) {
            this.action = action;
            this.targetPackage = targetPackage;
            this.expiresAt = expiresAt;
            this.sessionId = sessionId;
            this.multiStage = multiStage;
        }
    }

    private final Map<String, Entry> mEntries = new HashMap<>();
    private final Clock mClock;
    private final SecureRandom mRandom = new SecureRandom();

    public SameProcessTokenRegistry() {
        this(System::currentTimeMillis);
    }

    public SameProcessTokenRegistry(Clock clock) {
        mClock = clock;
    }

    public synchronized String register(String action, String targetPackage) {
        pruneExpired();
        String token = new UUID(mRandom.nextLong(), mRandom.nextLong()).toString();
        mEntries.put(token, new Entry(action, targetPackage, mClock.now() + TOKEN_TTL_MS, null, false));
        return token;
    }

    // Multi-stage token for PackageInstaller callbacks: the system delivers
    // STATUS_PENDING_USER_ACTION first and a terminal status afterwards, so the
    // token must survive the (unbounded) user-confirmation delay. It is bound to
    // the installer sessionId when known (null = unbound, e.g. uninstall) and is
    // removed only on terminal consumption.
    public synchronized String registerMultiStage(String action, String targetPackage, Integer sessionId) {
        String token = new UUID(mRandom.nextLong(), mRandom.nextLong()).toString();
        mEntries.put(token, new Entry(action, targetPackage, Long.MAX_VALUE, sessionId, true));
        return token;
    }

    // Non-consuming validation for intermediate stages (STATUS_PENDING_USER_ACTION).
    public synchronized boolean validateMultiStage(String token, String action, String targetPackage, Integer sessionId) {
        Entry entry = mEntries.get(token);
        return entry != null && entry.multiStage && matches(entry, action, targetPackage, sessionId);
    }

    // One-shot consumption for the terminal stage (STATUS_SUCCESS / STATUS_FAILURE).
    public synchronized boolean consumeMultiStage(String token, String action, String targetPackage, Integer sessionId) {
        if (token == null || token.isEmpty()) {
            return false;
        }
        Entry entry = mEntries.remove(token);
        return entry != null && entry.multiStage && matches(entry, action, targetPackage, sessionId);
    }

    private static boolean matches(Entry entry, String action, String targetPackage, Integer sessionId) {
        if (!Objects.equals(entry.action, action) || !Objects.equals(entry.targetPackage, targetPackage)) {
            return false;
        }
        return entry.sessionId == null || Objects.equals(entry.sessionId, sessionId);
    }

    public synchronized boolean consume(String token, String action, String targetPackage) {
        if (token == null || token.isEmpty()) {
            return false;
        }
        // One-shot: remove first, validate afterwards. A token can never be reused,
        // even if validation fails. Multi-stage tokens are never spendable here.
        Entry entry = mEntries.remove(token);
        if (entry == null || entry.multiStage) {
            return false;
        }
        if (mClock.now() > entry.expiresAt) {
            return false;
        }
        return Objects.equals(entry.action, action)
                && Objects.equals(entry.targetPackage, targetPackage);
    }

    public synchronized int pendingCount() {
        pruneExpired();
        return mEntries.size();
    }

    private void pruneExpired() {
        long now = mClock.now();
        Iterator<Map.Entry<String, Entry>> it = mEntries.entrySet().iterator();
        while (it.hasNext()) {
            if (now > it.next().getValue().expiresAt) {
                it.remove();
            }
        }
    }
}
