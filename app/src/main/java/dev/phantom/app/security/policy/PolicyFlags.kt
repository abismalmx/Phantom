package dev.phantom.app.security.policy

// Pure decision logic for the hardening posture, including the
// Quarantine / Zero-Bridge preset. No Android dependencies: unit-testable.
data class HardeningFlags(
    val screenCaptureDisabled: Boolean,
    val clipboardBlocked: Boolean,
    val contactsBlocked: Boolean,
    val cameraDisabled: Boolean,
    val microphoneDisabled: Boolean,
    val usbBlocked: Boolean,
    val debuggingBlocked: Boolean,
    val appLinkingBlocked: Boolean,
    val zeroBridge: Boolean,
    val registerSendBridge: Boolean,
    val registerViewBridge: Boolean,
    val allowParentAppLinking: Boolean,
    val disallowShareIntoProfile: Boolean,
    val crossProfilePackagesEmpty: Boolean,
    val documentsProviderEnabled: Boolean,
    val accessibilityServicesEmpty: Boolean,
    val disallowUnknownSources: Boolean,
    val safeImeOnly: Boolean
)

object PolicyFlags {
    const val PREF_BLOCK_SCREEN_CAPTURE = "block_screen_capture"
    const val PREF_BLOCK_CLIPBOARD = "block_clipboard"
    const val PREF_BLOCK_CONTACTS_SEARCHING = "block_contacts_searching"
    const val PREF_BLOCK_CAMERA = "block_camera"
    const val PREF_BLOCK_MICROPHONE = "block_microphone"
    const val PREF_BLOCK_USB = "block_usb"
    const val PREF_BLOCK_DEBUGGING = "block_debugging"
    const val PREF_BLOCK_APP_LINKING = "block_app_linking"
    const val PREF_ZERO_BRIDGE = "zero_bridge"
    // Explicit opt-out from the quarantine block on accessibility services
    // inside the work profile. Only meaningful while PREF_ZERO_BRIDGE is on.
    const val PREF_ALLOW_WORK_ACCESSIBILITY = "allow_work_accessibility"
    const val PREF_VPN_MODE = "vpn_mode"
    const val PREF_VPN_PACKAGE = "vpn_package"
    const val PREF_FILE_SANITIZER = "file_sanitizer"
    const val PREF_GALLERY_SANITIZER = "gallery_sanitizer"
    const val PREF_SAFE_IME_ONLY = "safe_ime_only"

    @JvmStatic
    fun defaults(): Map<String, Boolean> = mapOf(
        PREF_BLOCK_SCREEN_CAPTURE to true,
        PREF_BLOCK_CLIPBOARD to true,
        PREF_BLOCK_CONTACTS_SEARCHING to false,
        PREF_BLOCK_CAMERA to false,
        PREF_BLOCK_MICROPHONE to false,
        PREF_BLOCK_USB to true,
        PREF_BLOCK_DEBUGGING to true,
        PREF_BLOCK_APP_LINKING to true,
        PREF_ZERO_BRIDGE to false,
        PREF_ALLOW_WORK_ACCESSIBILITY to false,
        PREF_SAFE_IME_ONLY to false
    )

    @JvmStatic
    fun computeFlags(
        prefs: Map<String, Boolean>,
        fileChooserEnabled: Boolean,
        sdkInt: Int
    ): HardeningFlags {
        val defaults = defaults()
        fun pref(key: String): Boolean = prefs[key] ?: defaults.getValue(key)

        val zeroBridge = pref(PREF_ZERO_BRIDGE)
        val appLinkingBlocked = pref(PREF_BLOCK_APP_LINKING)

        return HardeningFlags(
            screenCaptureDisabled = pref(PREF_BLOCK_SCREEN_CAPTURE),
            clipboardBlocked = pref(PREF_BLOCK_CLIPBOARD),
            contactsBlocked = pref(PREF_BLOCK_CONTACTS_SEARCHING),
            cameraDisabled = pref(PREF_BLOCK_CAMERA),
            microphoneDisabled = pref(PREF_BLOCK_MICROPHONE),
            usbBlocked = pref(PREF_BLOCK_USB),
            debuggingBlocked = pref(PREF_BLOCK_DEBUGGING),
            appLinkingBlocked = appLinkingBlocked,
            zeroBridge = zeroBridge,
            // Zero-Bridge closes every voluntary bridge to the personal profile
            registerSendBridge = !zeroBridge,
            registerViewBridge = !zeroBridge,
            allowParentAppLinking = !appLinkingBlocked && !zeroBridge,
            disallowShareIntoProfile = (appLinkingBlocked || zeroBridge) && sdkInt >= 28,
            crossProfilePackagesEmpty = zeroBridge && sdkInt >= 30,
            documentsProviderEnabled = fileChooserEnabled && !zeroBridge,
            accessibilityServicesEmpty = zeroBridge && !pref(PREF_ALLOW_WORK_ACCESSIBILITY),
            disallowUnknownSources = zeroBridge,
            safeImeOnly = pref(PREF_SAFE_IME_ONLY)
        )
    }
}
