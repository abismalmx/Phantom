package dev.phantom.app.security.auth

// Pure inactivity arithmetic. No Android types, so the lock decision stays unit
// testable; the alarm and broadcast plumbing lives in VaultInactivityLock.
object InactivityLockCore {
    // A timeout of 0 means "lock as soon as the vault leaves the foreground";
    // it is never evaluated as an elapsed timeout.
    @JvmStatic
    fun shouldLock(timeoutSeconds: Int, inactiveForMs: Long): Boolean {
        if (timeoutSeconds <= 0) return false
        if (inactiveForMs < 0L) return true
        return inactiveForMs >= timeoutSeconds * 1000L
    }

    // elapsedRealtime keeps counting through deep sleep, so it is authoritative
    // within one boot. A backwards jump means the device rebooted, in which case
    // the wall clock is used instead. Unknown history reports -1, which
    // shouldLock treats as "lock" (fail closed).
    @JvmStatic
    fun inactiveForMs(
        nowElapsedMs: Long,
        lastElapsedMs: Long,
        nowWallMs: Long,
        lastWallMs: Long
    ): Long {
        if (lastElapsedMs <= 0L) return -1L
        if (nowElapsedMs >= lastElapsedMs) return nowElapsedMs - lastElapsedMs
        if (lastWallMs <= 0L) return -1L
        val wall = nowWallMs - lastWallMs
        return if (wall >= 0L) wall else -1L
    }

    @JvmStatic
    fun deadlineWallMs(timeoutSeconds: Int, lastWallMs: Long): Long =
        lastWallMs + timeoutSeconds * 1000L
}
