package dev.phantom.app.security

data class FreezeCandidate(val packageName: String, val isSystem: Boolean)

data class FreezePlan(val toHide: List<String>, val toUnhide: List<String>)

// Pure freeze-target selection for panic vs duress (DECOY_AND_FREEZE).
// Panic hides every hideable app; duress additionally keeps the decoy
// whitelist visible so the coerced session looks normal. The profile owner
// can never hide system apps, so they are skipped in both modes.
object FreezeSelection {
    @JvmStatic
    fun select(
        candidates: List<FreezeCandidate>,
        duress: Boolean,
        decoyWhitelist: Set<String>,
        vpnExcluded: Set<String>,
        selfPackage: String
    ): FreezePlan {
        val hide = ArrayList<String>()
        val unhide = ArrayList<String>()
        val seen = HashSet<String>()
        for (app in candidates) {
            val pkg = app.packageName
            if (pkg.isEmpty() || pkg == selfPackage || !seen.add(pkg)) continue
            if (pkg in vpnExcluded) continue
            if (duress && pkg in decoyWhitelist) {
                if (!app.isSystem) unhide.add(pkg)
                continue
            }
            if (!app.isSystem) hide.add(pkg)
        }
        return FreezePlan(hide, unhide)
    }
}
