package dev.phantom.app.security.vpn

// Network protection is 100% opt-in and vendor-neutral.
// DISABLED is the default; no traffic is ever routed through Phantom servers.
enum class VpnMode {
    DISABLED,
    // Any user-chosen VPN app installed in the work profile, enforced with
    // Always-On VPN + lockdown via DevicePolicyManager.
    EXTERNAL_LOCKDOWN,
    // Signature-verified non-profit community client (RiseupVPN / CalyxVPN / Orbot)
    // enforced with the same Always-On VPN + lockdown mechanism.
    COMMUNITY_OPT_IN,
    // Reserved for V2: on-device PhantomVpnService (local DNS firewall / WireGuard).
    LOCAL_DNS_FIREWALL;

    companion object {
        @JvmStatic
        fun fromName(name: String?): VpnMode =
            entries.firstOrNull { it.name == name } ?: DISABLED
    }
}

// Contract a future on-device PhantomVpnService must fulfill so the UI and
// PolicyHardeningManager can drive it without knowing the implementation.
interface LocalVpnContract {
    fun start(): Boolean
    fun stop()
    fun isRunning(): Boolean
}
