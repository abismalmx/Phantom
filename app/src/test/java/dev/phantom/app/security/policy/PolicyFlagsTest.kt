package dev.phantom.app.security.policy

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PolicyFlagsTest {
    private fun flags(
        overrides: Map<String, Boolean> = emptyMap(),
        fileChooser: Boolean = false,
        sdk: Int = 35
    ): HardeningFlags = PolicyFlags.computeFlags(
        PolicyFlags.defaults() + overrides, fileChooser, sdk
    )

    @Test
    fun defaultPostureIsPrivacyFirst() {
        val f = flags()
        assertTrue(f.screenCaptureDisabled)
        assertTrue(f.clipboardBlocked)
        assertTrue(f.usbBlocked)
        assertTrue(f.debuggingBlocked)
        assertTrue(f.appLinkingBlocked)
        assertFalse(f.cameraDisabled)
        assertFalse(f.microphoneDisabled)
        assertFalse(f.zeroBridge)
    }

    @Test
    fun defaultKeepsVoluntaryBridgesOpen() {
        val f = flags()
        assertTrue(f.registerSendBridge)
        assertTrue(f.registerViewBridge)
        assertFalse(f.allowParentAppLinking)
        assertFalse(f.accessibilityServicesEmpty)
        assertFalse(f.disallowUnknownSources)
        assertFalse(f.crossProfilePackagesEmpty)
    }

    @Test
    fun zeroBridgeClosesEveryBridge() {
        val f = flags(mapOf(PolicyFlags.PREF_ZERO_BRIDGE to true), fileChooser = true)
        assertTrue(f.zeroBridge)
        assertFalse(f.registerSendBridge)
        assertFalse(f.registerViewBridge)
        assertFalse(f.allowParentAppLinking)
        assertTrue(f.disallowShareIntoProfile)
        assertTrue(f.crossProfilePackagesEmpty)
        assertFalse(f.documentsProviderEnabled)
        assertTrue(f.accessibilityServicesEmpty)
        assertTrue(f.disallowUnknownSources)
    }

    @Test
    fun quarantineCanAllowAccessibilityExplicitly() {
        val f = flags(mapOf(
            PolicyFlags.PREF_ZERO_BRIDGE to true,
            PolicyFlags.PREF_ALLOW_WORK_ACCESSIBILITY to true
        ))
        assertTrue(f.zeroBridge)
        assertFalse(f.accessibilityServicesEmpty)
        // The rest of the quarantine still applies.
        assertFalse(f.registerSendBridge)
        assertFalse(f.registerViewBridge)
        assertFalse(f.allowParentAppLinking)
        assertTrue(f.disallowShareIntoProfile)
        assertTrue(f.crossProfilePackagesEmpty)
        assertFalse(f.documentsProviderEnabled)
        assertTrue(f.disallowUnknownSources)
    }

    @Test
    fun zeroBridgeRespectsApiGuards() {
        val sdk27 = flags(mapOf(PolicyFlags.PREF_ZERO_BRIDGE to true), sdk = 27)
        assertFalse(sdk27.disallowShareIntoProfile) // DISALLOW_SHARE_INTO_MANAGED_PROFILE is API 28+
        assertFalse(sdk27.crossProfilePackagesEmpty) // setCrossProfilePackages is API 30+
        assertTrue(sdk27.accessibilityServicesEmpty)
        assertTrue(sdk27.disallowUnknownSources)

        val sdk29 = flags(mapOf(PolicyFlags.PREF_ZERO_BRIDGE to true), sdk = 29)
        assertTrue(sdk29.disallowShareIntoProfile)
        assertFalse(sdk29.crossProfilePackagesEmpty)
    }

    @Test
    fun documentsProviderFollowsFileChooserWithoutZeroBridge() {
        assertTrue(flags(fileChooser = true).documentsProviderEnabled)
        assertFalse(flags(fileChooser = false).documentsProviderEnabled)
    }

    @Test
    fun appLinkingCanBeAllowedExplicitly() {
        val f = flags(mapOf(PolicyFlags.PREF_BLOCK_APP_LINKING to false))
        assertTrue(f.allowParentAppLinking)
        assertFalse(f.disallowShareIntoProfile)
        // Zero-Bridge overrides the explicit allowance
        val z = flags(mapOf(PolicyFlags.PREF_BLOCK_APP_LINKING to false, PolicyFlags.PREF_ZERO_BRIDGE to true))
        assertFalse(z.allowParentAppLinking)
    }

    @Test
    fun safeImeToggleIsIndependentAndOffByDefault() {
        assertFalse(flags().safeImeOnly)
        assertTrue(flags(mapOf(PolicyFlags.PREF_SAFE_IME_ONLY to true)).safeImeOnly)
        // Zero-Bridge does not force IME restriction (keyboards are usability-critical)
        assertFalse(flags(mapOf(PolicyFlags.PREF_ZERO_BRIDGE to true)).safeImeOnly)
    }

    @Test
    fun individualTogglesAreIndependent() {
        val f = flags(mapOf(
            PolicyFlags.PREF_BLOCK_SCREEN_CAPTURE to false,
            PolicyFlags.PREF_BLOCK_CAMERA to true,
            PolicyFlags.PREF_BLOCK_CLIPBOARD to false
        ))
        assertFalse(f.screenCaptureDisabled)
        assertTrue(f.cameraDisabled)
        assertFalse(f.clipboardBlocked)
        assertTrue(f.registerSendBridge)
    }
}
