package dev.phantom.app.security

// Process-wide vault session state. The vault is considered locked until
// PhantomVaultAuth explicitly unlocks it (real or decoy). When no vault is
// configured the session stays unlocked so legacy flows keep working.
object VaultSession {
    const val MODE_LOCKED = 0
    const val MODE_REAL = 1
    const val MODE_DECOY = 2

    @Volatile
    private var mode: Int = MODE_LOCKED

    @JvmStatic
    fun isUnlocked(): Boolean = mode != MODE_LOCKED

    @JvmStatic
    fun isDecoy(): Boolean = mode == MODE_DECOY

    @JvmStatic
    fun currentMode(): Int = mode

    @JvmStatic
    fun setMode(newMode: Int) {
        require(newMode == MODE_LOCKED || newMode == MODE_REAL || newMode == MODE_DECOY) {
            "Invalid vault mode: $newMode"
        }
        mode = newMode
    }

    @JvmStatic
    fun lock() {
        mode = MODE_LOCKED
    }
}
