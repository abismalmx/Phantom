package dev.phantom.app.security.policy

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.view.inputmethod.InputMethodManager
import dev.phantom.app.receivers.ShelterDeviceAdminReceiver
import dev.phantom.app.security.vpn.VpnMode
import dev.phantom.app.security.vpn.CommunityVpnConnector
import dev.phantom.app.ui.DummyActivity
import dev.phantom.app.util.LocalStorageManager
import dev.phantom.app.util.Utility

// Applies the persistent hardening posture inside the work profile.
// Every DevicePolicyManager call is guarded by profile-owner verification and
// explicit SecurityException handling; failures are surfaced through lastError
// instead of crashing or silently pretending the policy was applied.
object PolicyHardeningManager {
    // Audited open-source keyboards acceptable inside the work profile.
    // HeliBoard (OpenBoard lineage) and FlorisBoard; never embedded in the APK.
    val SAFE_IME_PACKAGES = listOf(
        "helium314.keyboard",
        "org.dslul.openboard.inputmethod.latin",
        "dev.patrickgold.florisboard"
    )

    // System services that register auxiliary IME proxies (autofill)
    // and must never be hidden as third-party/system keyboards.
    private val NON_KEYBOARD_AUXILIARY_IMES = setOf(
        "com.google.android.gms"
    )

    private const val PREF_HIDDEN_SYSTEM_IMES = "hidden_system_imes"
    private const val PREF_DENIED_MIC_PACKAGES = "denied_mic_packages"

    @JvmStatic
    fun installedSafeImes(context: Context): List<String> {
        val imm = context.getSystemService(InputMethodManager::class.java) ?: return emptyList()
        val installed = imm.inputMethodList.map { it.packageName }.toSet()
        return SAFE_IME_PACKAGES.filter { it in installed }
    }

    @JvmStatic
    fun isSafeImeEnforced(
        context: Context,
        dpm: DevicePolicyManager,
        admin: ComponentName
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        if (dpm.getPermittedInputMethods(admin) == null) return false
        val imm = context.getSystemService(InputMethodManager::class.java) ?: return true
        return imm.inputMethodList.none { info ->
            val pkg = info.packageName
            pkg !in SAFE_IME_PACKAGES && pkg !in NON_KEYBOARD_AUXILIARY_IMES
        }
    }

    @Volatile
    var lastError: String? = null
        private set

    @JvmStatic
    fun noteRestrictionDenied(restriction: String) {
        lastError = "restriction denied by device policy: $restriction"
    }

    @JvmStatic
    fun currentFlags(context: Context): HardeningFlags {
        val storage = LocalStorageManager.getInstance()
        val prefs = PolicyFlags.defaults().keys.associateWith { key ->
            storage.getBoolean(key, PolicyFlags.defaults().getValue(key))
        }
        return PolicyFlags.computeFlags(
            prefs,
            storage.getBoolean(LocalStorageManager.PREF_CROSS_PROFILE_FILE_CHOOSER),
            Build.VERSION.SDK_INT
        )
    }

    @JvmStatic
    fun applyAll(context: Context) {
        if (!Utility.isManagedProfileOwner(context)) return
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        val admin = ComponentName(context, ShelterDeviceAdminReceiver::class.java)
        val flags = currentFlags(context)

        safe("setScreenCaptureDisabled") { dpm.setScreenCaptureDisabled(admin, flags.screenCaptureDisabled) }
        safe("setCrossProfileContactsSearchDisabled") {
            dpm.setCrossProfileContactsSearchDisabled(admin, flags.contactsBlocked)
        }
        safe("setCrossProfileCallerIdDisabled") {
            dpm.setCrossProfileCallerIdDisabled(admin, flags.contactsBlocked)
        }
        safe("setCameraDisabled") { dpm.setCameraDisabled(admin, flags.cameraDisabled) }
        safe("setPermittedAccessibilityServices") {
            dpm.setPermittedAccessibilityServices(
                admin,
                if (flags.accessibilityServicesEmpty) emptyList() else null
            )
        }
        if (flags.crossProfilePackagesEmpty && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            safe("setCrossProfilePackages") { dpm.setCrossProfilePackages(admin, emptySet()) }
        }
        applyInputMethods(context, dpm, admin, flags)
        applyMicrophonePolicy(context, dpm, admin, flags)
        applyVpn(context, dpm, admin)
        // UserManager restrictions are derived from the same flags
        Utility.enforceUserRestrictions(context)
    }

    private fun applyInputMethods(
        context: Context,
        dpm: DevicePolicyManager,
        admin: ComponentName,
        flags: HardeningFlags
    ) {
        safe("setPermittedInputMethods") {
            val storage = LocalStorageManager.getInstance()
            if (!flags.safeImeOnly) {
                dpm.setPermittedInputMethods(admin, null)
                val hiddenRaw = storage.getString(PREF_HIDDEN_SYSTEM_IMES).orEmpty()
                val previouslyHidden = hiddenRaw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                for (pkg in previouslyHidden) {
                    safe("unhideIme:$pkg") { dpm.setApplicationHidden(admin, pkg, false) }
                }
                if (previouslyHidden.isNotEmpty()) {
                    storage.setString(PREF_HIDDEN_SYSTEM_IMES, "")
                }
                return@safe Unit
            }
            val imm = context.getSystemService(InputMethodManager::class.java)
            val installed = imm.inputMethodList.map { it.packageName }.toSet()
            val allowed = SAFE_IME_PACKAGES.filter { it in installed }
            android.util.Log.i(
                "PhantomPolicy",
                "safeImeOnly=true installed=$installed allowed=$allowed"
            )
            if (allowed.isEmpty()) {
                // Never lock the user out of every keyboard
                lastError = "setPermittedInputMethods: no safe keyboard installed in profile"
                return@safe Unit
            }
            dpm.setPermittedInputMethods(admin, allowed)
            // Android's setPermittedInputMethods() always permits system IMEs (e.g. Gboard).
            // Hide non-safe keyboard packages inside the work profile when at least one safe
            // keyboard is enabled so system keyboards cannot be selected in work apps.
            val enabledSafe = imm.enabledInputMethodList.any { it.packageName in SAFE_IME_PACKAGES }
            if (enabledSafe) {
                val toHide = installed.filter {
                    it !in SAFE_IME_PACKAGES && it !in NON_KEYBOARD_AUXILIARY_IMES
                }
                val existingHidden = storage.getString(PREF_HIDDEN_SYSTEM_IMES).orEmpty()
                    .split(',').map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()
                for (pkg in toHide) {
                    safe("hideIme:$pkg") {
                        if (dpm.setApplicationHidden(admin, pkg, true)) {
                            existingHidden.add(pkg)
                            android.util.Log.i("PhantomPolicy", "Hid system IME in work profile: $pkg")
                        }
                    }
                }
                storage.setString(PREF_HIDDEN_SYSTEM_IMES, existingHidden.joinToString(","))
            } else {
                lastError = "setPermittedInputMethods: enable a safe keyboard in work profile first"
            }
            android.util.Log.i(
                "PhantomPolicy",
                "setPermittedInputMethods ok; now=" + dpm.getPermittedInputMethods(admin)
            )
        }
    }

    // Deny RECORD_AUDIO only for apps in this managed profile. Never use a
    // device-wide mute or parent-profile policy. Reset to DEFAULT when disabled.
    @JvmStatic
    fun applyMicrophonePolicy(
        context: Context,
        dpm: DevicePolicyManager,
        admin: ComponentName,
        flags: HardeningFlags
    ) {
        if (!Utility.isManagedProfileOwner(context)) return
        val storage = LocalStorageManager.getInstance()
        val previouslyDenied = storage.getString(PREF_DENIED_MIC_PACKAGES).orEmpty()
            .split(',').map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()

        if (!flags.microphoneDisabled) {
            for (pkg in previouslyDenied.toList()) {
                safe("resetMic:$pkg") {
                    if (dpm.setPermissionGrantState(
                            admin, pkg, Manifest.permission.RECORD_AUDIO,
                            DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT
                        )) {
                        previouslyDenied.remove(pkg)
                        true
                    } else false
                }
            }
            storage.setString(PREF_DENIED_MIC_PACKAGES, previouslyDenied.joinToString(","))
            return
        }

        val pm = context.packageManager
        val installed = try {
            pm.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS)
        } catch (e: RuntimeException) {
            return
        }
        for (app in installed) {
            val pkg = app.packageName
            if (pkg == context.packageName) continue
            val requestsMic = try {
                pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
                    .requestedPermissions?.contains(Manifest.permission.RECORD_AUDIO) == true
            } catch (e: RuntimeException) {
                false
            }
            if (!requestsMic) continue
            safe("denyMic:$pkg") {
                if (dpm.setPermissionGrantState(
                        admin, pkg, Manifest.permission.RECORD_AUDIO,
                        DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED
                    )) {
                    previouslyDenied.add(pkg)
                    true
                } else false
            }
        }
        storage.setString(PREF_DENIED_MIC_PACKAGES, previouslyDenied.joinToString(","))
    }

    @JvmStatic
    fun applyVpn(context: Context, dpm: DevicePolicyManager, admin: ComponentName) {
        val storage = LocalStorageManager.getInstance()
        val mode = VpnMode.fromName(storage.getString(PolicyFlags.PREF_VPN_MODE))
        val pkg = storage.getString(PolicyFlags.PREF_VPN_PACKAGE)
        when (mode) {
            VpnMode.EXTERNAL_LOCKDOWN, VpnMode.COMMUNITY_OPT_IN -> {
                if (pkg.isNullOrEmpty()) {
                    lastError = "VPN lockdown requested without a package"
                    return
                }
                // Re-verify the pinned signature on every apply: a malicious APK
                // reusing the package name after the legitimate client was removed
                // must never inherit the lockdown (TOCTOU).
                if (mode == VpnMode.COMMUNITY_OPT_IN &&
                    !CommunityVpnConnector.verifySignature(context, pkg)
                ) {
                    lastError = "Community VPN signature not verified for $pkg"
                    return
                }
                // Lockdown cuts ALL work-profile traffic if the VPN app is not
                // running; the chosen package is excluded from auto-freeze.
                safe("setAlwaysOnVpnPackage") { dpm.setAlwaysOnVpnPackage(admin, pkg, true) }
            }
            else -> {
                safe("clearAlwaysOnVpnPackage") { dpm.setAlwaysOnVpnPackage(admin, null, false) }
            }
        }
    }

    // Called from the UI (usually in the main profile): persist, then either
    // apply locally (profile owner) or synchronize to the work profile.
    // Returns true when the value was applied locally or handed to the work
    // profile. Callers that surface the state (the Quick Settings tile) use the
    // result to warn instead of pretending the change took effect.
    @JvmStatic
    fun setBooleanPref(context: Context, key: String, value: Boolean): Boolean {
        val storage = LocalStorageManager.getInstance()
        val previous = storage.getBoolean(key, false)
        storage.setBoolean(key, value)
        return propagate(context, key, value, previous)
    }

    @JvmStatic
    fun setStringPref(context: Context, key: String, value: String?): Boolean {
        if (value == null) {
            LocalStorageManager.getInstance().remove(key)
        } else {
            LocalStorageManager.getInstance().setString(key, value)
        }
        return propagate(context, key, value)
    }

    private fun propagate(
        context: Context,
        key: String,
        value: Any?,
        previousBoolean: Boolean? = null
    ): Boolean {
        if (Utility.isProfileOwner(context)) {
            applyAll(context)
            return true
        }
        if (Utility.isWorkProfileQuiesced(context)) {
            // The work profile cannot run its profile owner while paused, so
            // remember that the posture must be pushed when it resumes.
            val storage = LocalStorageManager.getInstance()
            if (key == PolicyFlags.PREF_BLOCK_SCREEN_CAPTURE && previousBoolean != null) {
                storage.updateCapturePending(previousBoolean, value as Boolean)
            } else {
                storage.setBoolean(LocalStorageManager.PREF_POLICY_SYNC_PENDING, true)
            }
            return true
        }
        val intent = createPreferenceSyncIntent(context, key, value) ?: return false
        return try {
            context.startActivity(intent)
            true
        } catch (e: RuntimeException) {
            lastError = "Work profile unavailable for preference sync"
            false
        }
    }

    // Builds the signed cross-profile SYNCHRONIZE_PREFERENCE intent without
    // launching it. A TileService must hand it to SystemUI instead of calling
    // startActivity(): launches from a tile are treated as background starts
    // and silently blocked on modern Android.
    @JvmStatic
    fun createPreferenceSyncIntent(context: Context, key: String, value: Any?): Intent? {
        val intent = Intent(DummyActivity.SYNCHRONIZE_PREFERENCE)
        intent.putExtra("name", key)
        when (value) {
            is Boolean -> intent.putExtra("boolean", value)
            is Int -> intent.putExtra("int", value)
            is String -> intent.putExtra("string", value)
            null -> intent.putExtra("remove", true)
        }
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
        return try {
            Utility.transferIntentToProfile(context, intent)
            intent
        } catch (e: RuntimeException) {
            lastError = "Work profile unavailable for preference sync"
            null
        }
    }

    // The active VPN package must never be frozen: freezing it would cut all
    // work-profile network traffic under lockdown.
    @JvmStatic
    fun isVpnExcluded(context: Context, packageName: String): Boolean {
        val storage = LocalStorageManager.getInstance()
        val mode = VpnMode.fromName(storage.getString(PolicyFlags.PREF_VPN_MODE))
        if (mode == VpnMode.DISABLED) return false
        return packageName == storage.getString(PolicyFlags.PREF_VPN_PACKAGE)
    }

    private inline fun safe(operation: String, block: () -> Any?) {
        try {
            val result = block()
            if (result is Boolean && !result) {
                lastError = "$operation: device policy rejected the change"
            }
        } catch (e: SecurityException) {
            android.util.Log.w("PhantomPolicy", "$operation: SecurityException " + e.message)
            lastError = "$operation: missing profile-owner privilege"
        } catch (e: UnsupportedOperationException) {
            android.util.Log.w("PhantomPolicy", "$operation: UnsupportedOperationException")
            lastError = "$operation: unsupported on this device"
        } catch (e: IllegalArgumentException) {
            android.util.Log.w("PhantomPolicy", "$operation: IllegalArgumentException " + e.message)
            lastError = "$operation: invalid argument"
        }
    }
}
