package dev.phantom.app.security;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class SameProcessTokenRegistryTest {
    private static final class MutableClock implements SameProcessTokenRegistry.Clock {
        long now = 1_000_000L;

        @Override
        public long now() {
            return now;
        }
    }

    private static final String ACTION = "dev.phantom.app.action.UNFREEZE_AND_LAUNCH";
    private static final String PKG = "com.example.app";

    @Test
    public void registeredTokenConsumesOnce() {
        MutableClock clock = new MutableClock();
        SameProcessTokenRegistry registry = new SameProcessTokenRegistry(clock);
        String token = registry.register(ACTION, PKG);
        assertTrue(registry.consume(token, ACTION, PKG));
        assertFalse(registry.consume(token, ACTION, PKG));
    }

    @Test
    public void wrongActionFailsAndBurnsToken() {
        SameProcessTokenRegistry registry = new SameProcessTokenRegistry(new MutableClock());
        String token = registry.register(ACTION, PKG);
        assertFalse(registry.consume(token, "dev.phantom.app.action.INSTALL_PACKAGE", PKG));
        assertFalse(registry.consume(token, ACTION, PKG));
    }

    @Test
    public void wrongTargetPackageFails() {
        SameProcessTokenRegistry registry = new SameProcessTokenRegistry(new MutableClock());
        String token = registry.register(ACTION, PKG);
        assertFalse(registry.consume(token, ACTION, "com.evil.app"));
    }

    @Test
    public void expiredTokenFails() {
        MutableClock clock = new MutableClock();
        SameProcessTokenRegistry registry = new SameProcessTokenRegistry(clock);
        String token = registry.register(ACTION, PKG);
        clock.now += SameProcessTokenRegistry.TOKEN_TTL_MS + 1;
        assertFalse(registry.consume(token, ACTION, PKG));
    }

    @Test
    public void tokenWithinTtlSucceeds() {
        MutableClock clock = new MutableClock();
        SameProcessTokenRegistry registry = new SameProcessTokenRegistry(clock);
        String token = registry.register(ACTION, PKG);
        clock.now += SameProcessTokenRegistry.TOKEN_TTL_MS - 1;
        assertTrue(registry.consume(token, ACTION, PKG));
    }

    @Test
    public void unknownOrNullTokenFails() {
        SameProcessTokenRegistry registry = new SameProcessTokenRegistry(new MutableClock());
        assertFalse(registry.consume("no-such-token", ACTION, PKG));
        assertFalse(registry.consume(null, ACTION, PKG));
        assertFalse(registry.consume("", ACTION, PKG));
    }

    @Test
    public void tokensAreUniqueAndIndependent() {
        SameProcessTokenRegistry registry = new SameProcessTokenRegistry(new MutableClock());
        String t1 = registry.register(ACTION, PKG);
        String t2 = registry.register(ACTION, PKG);
        assertNotEquals(t1, t2);
        assertTrue(registry.consume(t1, ACTION, PKG));
        assertTrue(registry.consume(t2, ACTION, PKG));
    }

    @Test
    public void concurrentConsumptionHasSingleWinner() throws InterruptedException {
        SameProcessTokenRegistry registry = new SameProcessTokenRegistry(new MutableClock());
        String token = registry.register(ACTION, PKG);
        int threads = 8;
        Thread[] workers = new Thread[threads];
        final int[] wins = {0};
        Object lock = new Object();
        for (int i = 0; i < threads; i++) {
            workers[i] = new Thread(() -> {
                if (registry.consume(token, ACTION, PKG)) {
                    synchronized (lock) {
                        wins[0]++;
                    }
                }
            });
        }
        for (Thread t : workers) t.start();
        for (Thread t : workers) t.join();
        assertEquals(1, wins[0]);
    }

    @Test
    public void expiredEntriesArePruned() {
        MutableClock clock = new MutableClock();
        SameProcessTokenRegistry registry = new SameProcessTokenRegistry(clock);
        registry.register(ACTION, PKG);
        assertEquals(1, registry.pendingCount());
        clock.now += SameProcessTokenRegistry.TOKEN_TTL_MS + 1;
        assertEquals(0, registry.pendingCount());
    }

    // === F23 regression: PackageInstaller multi-stage callback flow ===

    private static final String CALLBACK = "dev.phantom.app.action.PACKAGEINSTALLER_CALLBACK";

    @Test
    public void pendingUserActionDoesNotConsumeToken() {
        SameProcessTokenRegistry registry = new SameProcessTokenRegistry(new MutableClock());
        String token = registry.registerMultiStage(CALLBACK, PKG, 42);
        // STATUS_PENDING_USER_ACTION stage: validate without consuming, twice.
        assertTrue(registry.validateMultiStage(token, CALLBACK, PKG, 42));
        assertTrue(registry.validateMultiStage(token, CALLBACK, PKG, 42));
        // Terminal stage afterwards must still succeed.
        assertTrue(registry.consumeMultiStage(token, CALLBACK, PKG, 42));
        assertFalse(registry.consumeMultiStage(token, CALLBACK, PKG, 42));
    }

    @Test
    public void multiStageTokenSurvivesLongUserConfirmation() {
        MutableClock clock = new MutableClock();
        SameProcessTokenRegistry registry = new SameProcessTokenRegistry(clock);
        String token = registry.registerMultiStage(CALLBACK, PKG, 7);
        clock.now += 60L * 60L * 1000L; // one hour on the confirmation dialog
        assertTrue(registry.validateMultiStage(token, CALLBACK, PKG, 7));
        assertTrue(registry.consumeMultiStage(token, CALLBACK, PKG, 7));
    }

    @Test
    public void multiStageTokenIsBoundToSessionId() {
        SameProcessTokenRegistry registry = new SameProcessTokenRegistry(new MutableClock());
        String token = registry.registerMultiStage(CALLBACK, PKG, 42);
        assertFalse(registry.validateMultiStage(token, CALLBACK, PKG, 43));
        assertFalse(registry.validateMultiStage(token, CALLBACK, PKG, null));
        // Non-consuming validation never burns the token; the right session works.
        assertTrue(registry.consumeMultiStage(token, CALLBACK, PKG, 42));
    }

    @Test
    public void failedTerminalConsumptionBurnsToken() {
        SameProcessTokenRegistry registry = new SameProcessTokenRegistry(new MutableClock());
        String token = registry.registerMultiStage(CALLBACK, PKG, 42);
        assertFalse(registry.consumeMultiStage(token, CALLBACK, PKG, 43));
        assertFalse(registry.consumeMultiStage(token, CALLBACK, PKG, 42));
    }

    @Test
    public void unboundMultiStageTokenAcceptsAnySession() {
        // Uninstall: the internal sessionId is unknown at registration time.
        SameProcessTokenRegistry registry = new SameProcessTokenRegistry(new MutableClock());
        String token = registry.registerMultiStage(CALLBACK, PKG, null);
        assertTrue(registry.validateMultiStage(token, CALLBACK, PKG, 999));
        assertTrue(registry.consumeMultiStage(token, CALLBACK, PKG, 999));
    }

    @Test
    public void multiStageWrongActionOrPackageFails() {
        SameProcessTokenRegistry registry = new SameProcessTokenRegistry(new MutableClock());
        String token = registry.registerMultiStage(CALLBACK, PKG, 1);
        assertFalse(registry.consumeMultiStage(token, ACTION, PKG, 1));
        assertFalse(registry.consumeMultiStage(token, CALLBACK, "com.evil.app", 1));
    }

    @Test
    public void oneShotAndMultiStageTokensAreNotInterchangeable() {
        SameProcessTokenRegistry registry = new SameProcessTokenRegistry(new MutableClock());
        String oneShot = registry.register(CALLBACK, PKG);
        String multi = registry.registerMultiStage(CALLBACK, PKG, 1);
        // A one-shot token is not a multi-stage token.
        assertFalse(registry.validateMultiStage(oneShot, CALLBACK, PKG, 1));
        assertFalse(registry.consumeMultiStage(oneShot, CALLBACK, PKG, 1));
        // A multi-stage token cannot be spent through the one-shot path (burns it).
        assertFalse(registry.consume(multi, CALLBACK, PKG));
        assertFalse(registry.consumeMultiStage(multi, CALLBACK, PKG, 1));
        // A fresh multi-stage token still works through its proper terminal call.
        String multi2 = registry.registerMultiStage(CALLBACK, PKG, 2);
        assertTrue(registry.consumeMultiStage(multi2, CALLBACK, PKG, 2));
    }

    @Test
    public void multiStageNullOrUnknownTokenFails() {
        SameProcessTokenRegistry registry = new SameProcessTokenRegistry(new MutableClock());
        assertFalse(registry.validateMultiStage(null, CALLBACK, PKG, 1));
        assertFalse(registry.validateMultiStage("", CALLBACK, PKG, 1));
        assertFalse(registry.validateMultiStage("no-such-token", CALLBACK, PKG, 1));
        assertFalse(registry.consumeMultiStage(null, CALLBACK, PKG, 1));
        assertFalse(registry.consumeMultiStage("no-such-token", CALLBACK, PKG, 1));
    }

    @Test
    public void terminalConsumptionHasSingleWinner() throws InterruptedException {
        SameProcessTokenRegistry registry = new SameProcessTokenRegistry(new MutableClock());
        String token = registry.registerMultiStage(CALLBACK, PKG, 5);
        int threads = 8;
        Thread[] workers = new Thread[threads];
        final int[] wins = {0};
        Object lock = new Object();
        for (int i = 0; i < threads; i++) {
            workers[i] = new Thread(() -> {
                if (registry.consumeMultiStage(token, CALLBACK, PKG, 5)) {
                    synchronized (lock) {
                        wins[0]++;
                    }
                }
            });
        }
        for (Thread t : workers) t.start();
        for (Thread t : workers) t.join();
        assertEquals(1, wins[0]);
    }
}
