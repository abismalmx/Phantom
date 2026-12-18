package dev.phantom.app.security.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultAuthCoreTest {
    private val masterSalt = PinHasher.newSalt()
    private val duressSalt = PinHasher.newSalt()
    private val masterHash = PinHasher.hash("123456", masterSalt)
    private val duressHash = PinHasher.hash("999999", duressSalt)

    private fun evaluate(pin: String) = VaultAuthCore.evaluatePin(
        pin, masterHash, masterSalt, duressHash, duressSalt
    )

    @Test
    fun masterPinUnlocksReal() {
        assertEquals(VaultAuthCore.PinVerdict.MASTER, evaluate("123456"))
    }

    @Test
    fun duressPinTriggersDuress() {
        assertEquals(VaultAuthCore.PinVerdict.DURESS, evaluate("999999"))
    }

    @Test
    fun wrongPinIsRejected() {
        assertEquals(VaultAuthCore.PinVerdict.NONE, evaluate("000000"))
        assertEquals(VaultAuthCore.PinVerdict.NONE, evaluate(""))
    }

    @Test
    fun duressIsEvaluatedEvenWithoutMaster() {
        assertEquals(
            VaultAuthCore.PinVerdict.DURESS,
            VaultAuthCore.evaluatePin("999999", null, null, duressHash, duressSalt)
        )
    }

    @Test
    fun noHashesConfiguredRejectsEverything() {
        assertEquals(VaultAuthCore.PinVerdict.NONE, VaultAuthCore.evaluatePin("123456", null, null, null, null))
    }

    @Test
    fun decoyAndFreezePlan() {
        val plan = DuressPlan.forAction(DuressAction.DECOY_AND_FREEZE)
        assertTrue(plan.showDecoy)
        assertTrue(plan.freezeAll)
        assertFalse(plan.wipeProfile)
    }

    @Test
    fun wipeProfilePlan() {
        val plan = DuressPlan.forAction(DuressAction.WIPE_PROFILE)
        assertFalse(plan.showDecoy)
        assertFalse(plan.freezeAll)
        assertTrue(plan.wipeProfile)
    }

    @Test
    fun decoyAndWipePlan() {
        val plan = DuressPlan.forAction(DuressAction.DECOY_AND_WIPE)
        assertTrue(plan.showDecoy)
        assertFalse(plan.freezeAll)
        assertTrue(plan.wipeProfile)
    }

    @Test
    fun actionParsingFallsBackToFreeze() {
        assertEquals(DuressAction.DECOY_AND_FREEZE, DuressAction.fromName(null))
        assertEquals(DuressAction.DECOY_AND_FREEZE, DuressAction.fromName("garbage"))
        assertEquals(DuressAction.WIPE_PROFILE, DuressAction.fromName("WIPE_PROFILE"))
        assertEquals(DuressAction.DECOY_AND_WIPE, DuressAction.fromName("DECOY_AND_WIPE"))
    }
}
