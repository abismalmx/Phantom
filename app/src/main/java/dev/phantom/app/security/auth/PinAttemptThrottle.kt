package dev.phantom.app.security.auth

// Exponential cooldown policy for failed master-PIN attempts (pure JVM, testable).
// The duress PIN is never throttled: panic must remain available under coercion
// even after many failed attempts by an attacker.
object PinAttemptThrottle {
    const val FREE_ATTEMPTS = 5
    const val BASE_COOLDOWN_MS = 30_000L
    const val MAX_SHIFT = 10

    @JvmStatic
    fun cooldownMs(failCount: Int): Long {
        if (failCount < FREE_ATTEMPTS) return 0L
        val shift = minOf(failCount - FREE_ATTEMPTS, MAX_SHIFT)
        return BASE_COOLDOWN_MS * (1L shl shift)
    }
}
