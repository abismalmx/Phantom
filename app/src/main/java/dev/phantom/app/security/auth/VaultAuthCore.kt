package dev.phantom.app.security.auth

// Pure PIN verdict logic. The duress PIN is always evaluated first so that a
// coerced user can trigger the panic response even if the master PIN would
// also match (they must differ at setup time, but evaluation order is a
// defense-in-depth invariant). All comparisons are constant-time.
object VaultAuthCore {
    enum class PinVerdict { NONE, MASTER, DURESS }

    @JvmStatic
    fun evaluatePin(
        pin: String,
        masterHash: ByteArray?,
        masterSalt: ByteArray?,
        duressHash: ByteArray?,
        duressSalt: ByteArray?
    ): PinVerdict {
        if (duressHash != null && duressSalt != null &&
            PinHasher.verify(pin, duressSalt, duressHash)
        ) {
            return PinVerdict.DURESS
        }
        if (masterHash != null && masterSalt != null &&
            PinHasher.verify(pin, masterSalt, masterHash)
        ) {
            return PinVerdict.MASTER
        }
        return PinVerdict.NONE
    }
}

enum class DuressAction {
    DECOY_AND_FREEZE,
    WIPE_PROFILE,
    DECOY_AND_WIPE;

    companion object {
        @JvmStatic
        fun fromName(name: String?): DuressAction =
            entries.firstOrNull { it.name == name } ?: DECOY_AND_FREEZE
    }
}

// Pure mapping from the configured duress action to the concrete response plan.
data class DuressPlan(val showDecoy: Boolean, val freezeAll: Boolean, val wipeProfile: Boolean) {
    companion object {
        @JvmStatic
        fun forAction(action: DuressAction): DuressPlan = when (action) {
            DuressAction.DECOY_AND_FREEZE -> DuressPlan(showDecoy = true, freezeAll = true, wipeProfile = false)
            DuressAction.WIPE_PROFILE -> DuressPlan(showDecoy = false, freezeAll = false, wipeProfile = true)
            DuressAction.DECOY_AND_WIPE -> DuressPlan(showDecoy = true, freezeAll = false, wipeProfile = true)
        }
    }
}
