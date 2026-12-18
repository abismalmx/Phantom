package dev.phantom.app.clone

// Pure, Android-free logic for the cloned-app update detector. A "clone pair" is
// the same package installed in both the personal (origin) and work profiles via
// the native 1:1 clone. The personal APK is the update base; an update is offered
// only when the origin version is newer than the work copy.
enum class CloneUpdateState { UP_TO_DATE, UPDATE_AVAILABLE, NO_ORIGIN, FAILED }

data class CloneUpdateInfo(
    val packageName: String,
    val state: CloneUpdateState,
    val originVersion: Long?,
    val workVersion: Long?,
    val error: String? = null
)

object CloneUpdateChecker {

    fun evaluate(packageName: String, originVersion: Long?, workVersion: Long?): CloneUpdateInfo {
        if (originVersion == null || workVersion == null) {
            return CloneUpdateInfo(packageName, CloneUpdateState.NO_ORIGIN, originVersion, workVersion)
        }
        val state = if (originVersion > workVersion) {
            CloneUpdateState.UPDATE_AVAILABLE
        } else {
            CloneUpdateState.UP_TO_DATE
        }
        return CloneUpdateInfo(packageName, state, originVersion, workVersion)
    }

    // Iterates the work profile (the clones); a work app without a personal
    // counterpart is NO_ORIGIN and never blocks anything.
    fun evaluateAll(origin: Map<String, Long>, work: Map<String, Long>): List<CloneUpdateInfo> =
        work.keys.sorted().map { evaluate(it, origin[it], work[it]) }

    fun updatable(infos: List<CloneUpdateInfo>): List<CloneUpdateInfo> =
        infos.filter { it.state == CloneUpdateState.UPDATE_AVAILABLE }
}
