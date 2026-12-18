package dev.phantom.app.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FreezeSelectionTest {
    private val self = "dev.phantom.app"

    private fun candidates(vararg pkgs: String): List<FreezeCandidate> =
        pkgs.map { FreezeCandidate(it, isSystem = false) }

    @Test
    fun panicHidesEveryHideableApp() {
        val plan = FreezeSelection.select(
            candidates("com.a", "com.b", self, "com.vpn", "com.c"),
            duress = false,
            decoyWhitelist = setOf("com.a"),
            vpnExcluded = setOf("com.vpn"),
            selfPackage = self
        )
        // Panic ignores the decoy whitelist: everything hideable freezes.
        assertEquals(listOf("com.a", "com.b", "com.c"), plan.toHide)
        assertTrue(plan.toUnhide.isEmpty())
    }

    @Test
    fun systemAppsAreNeverHidden() {
        val apps = listOf(
            FreezeCandidate("com.user", false),
            FreezeCandidate("com.sys", true)
        )
        val panic = FreezeSelection.select(apps, false, emptySet(), emptySet(), self)
        val duress = FreezeSelection.select(apps, true, emptySet(), emptySet(), self)
        assertEquals(listOf("com.user"), panic.toHide)
        assertEquals(listOf("com.user"), duress.toHide)
    }

    @Test
    fun duressKeepsWhitelistVisibleAndUnhidesIt() {
        val plan = FreezeSelection.select(
            candidates("com.decoy1", "com.secret", "com.decoy2"),
            duress = true,
            decoyWhitelist = setOf("com.decoy1", "com.decoy2"),
            vpnExcluded = emptySet(),
            selfPackage = self
        )
        assertEquals(listOf("com.secret"), plan.toHide)
        assertEquals(listOf("com.decoy1", "com.decoy2"), plan.toUnhide)
    }

    @Test
    fun duressWithEmptyWhitelistMatchesPanic() {
        val apps = candidates("com.a", "com.b", "com.c")
        val panic = FreezeSelection.select(apps, false, emptySet(), emptySet(), self)
        val duress = FreezeSelection.select(apps, true, emptySet(), emptySet(), self)
        assertEquals(panic.toHide, duress.toHide)
        assertTrue(duress.toUnhide.isEmpty())
    }

    @Test
    fun whitelistOnlyUnhidesInstalledNonSystemApps() {
        val apps = listOf(
            FreezeCandidate("com.installed", false),
            FreezeCandidate("com.sysdecoy", true)
        )
        val plan = FreezeSelection.select(
            apps,
            duress = true,
            decoyWhitelist = setOf("com.installed", "com.sysdecoy", "com.notinstalled"),
            vpnExcluded = emptySet(),
            selfPackage = self
        )
        assertTrue(plan.toHide.isEmpty())
        assertEquals(listOf("com.installed"), plan.toUnhide)
    }

    @Test
    fun vpnExclusionWinsOverWhitelist() {
        val plan = FreezeSelection.select(
            candidates("com.vpn", "com.a"),
            duress = true,
            decoyWhitelist = setOf("com.vpn"),
            vpnExcluded = setOf("com.vpn"),
            selfPackage = self
        )
        assertEquals(listOf("com.a"), plan.toHide)
        assertTrue(plan.toUnhide.isEmpty())
    }

    @Test
    fun selfIsNeverTouched() {
        val plan = FreezeSelection.select(
            candidates(self),
            duress = true,
            decoyWhitelist = setOf(self),
            vpnExcluded = emptySet(),
            selfPackage = self
        )
        assertTrue(plan.toHide.isEmpty())
        assertTrue(plan.toUnhide.isEmpty())
    }

    @Test
    fun duplicatesAndEmptyNamesAreIgnored() {
        val apps = listOf(
            FreezeCandidate("com.a", false),
            FreezeCandidate("com.a", false),
            FreezeCandidate("", false)
        )
        val plan = FreezeSelection.select(apps, true, setOf("com.a"), emptySet(), self)
        assertTrue(plan.toHide.isEmpty())
        assertEquals(listOf("com.a"), plan.toUnhide)
    }

    @Test
    fun previouslyFrozenDecoyIsUnhiddenUnderDuress() {
        // MATCH_DISABLED_COMPONENTS lists hidden apps too; a decoy frozen before
        // the duress unlock must be force-visible again.
        val plan = FreezeSelection.select(
            candidates("com.decoy"),
            duress = true,
            decoyWhitelist = setOf("com.decoy"),
            vpnExcluded = emptySet(),
            selfPackage = self
        )
        assertFalse(plan.toHide.contains("com.decoy"))
        assertEquals(listOf("com.decoy"), plan.toUnhide)
    }
}
