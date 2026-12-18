package dev.phantom.app.security.vpn

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import dev.phantom.app.security.policy.PolicyFlags
import dev.phantom.app.security.policy.PolicyHardeningManager
import dev.phantom.app.util.LocalStorageManager
import java.security.MessageDigest

// Opt-in connector for audited non-profit community VPN clients.
// Trust is established by pinning the SHA-256 digest of the F-Droid /
// Guardian Project signing certificate, never by package name alone.
// No credentials or servers are hardcoded: the clients themselves handle
// LEAP/Bitmask (Riseup, Calyx) or Tor (Orbot).
object CommunityVpnConnector {
    data class CommunityClient(
        val packageName: String,
        val label: String,
        val pinnedSha256: Set<String>
    )

    val CLIENTS: List<CommunityClient> = listOf(
        CommunityClient(
            "se.leap.riseupvpn",
            "RiseupVPN",
            setOf("cd592617b27a65cd44e24fb7b8bc5d13d140fc790c37339eef4abb4518dd3ac2")
        ),
        CommunityClient(
            "org.calyxinstitute.vpn",
            "CalyxVPN",
            setOf("236f6827a5bee2b1b7e5215b1c7722e67280ffa2a88722b0ee64614d38737276")
        ),
        CommunityClient(
            "org.torproject.android",
            "Orbot",
            setOf("a454b87a1847a89ed7f5e70fba6bba96f3ef29c26e0981204fe347bf231dfd5b")
        )
    )

    @JvmStatic
    fun clientFor(packageName: String): CommunityClient? =
        CLIENTS.firstOrNull { it.packageName == packageName }

    @JvmStatic
    fun installedClients(context: Context): List<CommunityClient> =
        CLIENTS.filter { isInstalled(context, it.packageName) }

    @JvmStatic
    fun verifiedClients(context: Context): List<CommunityClient> =
        installedClients(context).filter { verifySignature(context, it.packageName) }

    @JvmStatic
    fun verifySignature(context: Context, packageName: String): Boolean {
        val client = clientFor(packageName) ?: return false
        val digests = signingCertDigests(context, packageName) ?: return false
        return digests.any { digest -> client.pinnedSha256.any { it.equals(digest, ignoreCase = true) } }
    }

    // All apps implementing android.net.VpnService in this profile
    @JvmStatic
    fun vpnPackages(context: Context): List<String> {
        val intent = Intent("android.net.VpnService")
        return context.packageManager.queryIntentServices(intent, 0)
            .map { it.serviceInfo.packageName }
            .distinct()
            .sorted()
    }

    // Activates Always-On VPN + lockdown for the chosen package and excludes
    // it from auto-freeze. Community mode requires a verified signature; when
    // verification already happened inside the work profile (via AIDL), the
    // caller passes preVerified = true.
    @JvmStatic
    @JvmOverloads
    fun activate(context: Context, packageName: String, mode: VpnMode, preVerified: Boolean = false): Boolean {
        if (mode == VpnMode.COMMUNITY_OPT_IN && !preVerified && !verifySignature(context, packageName)) {
            return false
        }
        if (mode != VpnMode.EXTERNAL_LOCKDOWN && mode != VpnMode.COMMUNITY_OPT_IN) {
            return false
        }
        PolicyHardeningManager.setStringPref(context, PolicyFlags.PREF_VPN_PACKAGE, packageName)
        PolicyHardeningManager.setStringPref(context, PolicyFlags.PREF_VPN_MODE, mode.name)
        LocalStorageManager.getInstance().removeFromStringList(
            LocalStorageManager.PREF_AUTO_FREEZE_LIST_WORK_PROFILE, packageName
        )
        return true
    }

    @JvmStatic
    fun deactivate(context: Context) {
        PolicyHardeningManager.setStringPref(context, PolicyFlags.PREF_VPN_MODE, VpnMode.DISABLED.name)
        PolicyHardeningManager.setStringPref(context, PolicyFlags.PREF_VPN_PACKAGE, null)
    }

    private fun isInstalled(context: Context, packageName: String): Boolean = try {
        context.packageManager.getPackageInfo(packageName, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    private fun signingCertDigests(context: Context, packageName: String): Set<String>? {
        return try {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val signers = info.signingInfo?.apkContentsSigners ?: return null
                signers.map { sha256Hex(it.toByteArray()) }.toSet()
            } else {
                @Suppress("DEPRECATION")
                val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                val signatures = info.signatures ?: return null
                signatures.map { sha256Hex(it.toByteArray()) }.toSet()
            }
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
    }

    private fun sha256Hex(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(data)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
