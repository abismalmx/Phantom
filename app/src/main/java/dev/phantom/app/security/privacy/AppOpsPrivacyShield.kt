package dev.phantom.app.security.privacy

import dev.phantom.app.BuildConfig

// Pure, Android-free core of the anti-fingerprinting shield. Privileged access
// goes through AppOpsGateway and persistence through ShieldStore, so the
// snapshot/rollback/exclusion/state-machine logic is JVM-testable with fakes.

interface AppOpsGateway {
    suspend fun getOp(packageName: String, userId: Int, op: String): Int
    suspend fun setOp(packageName: String, userId: Int, op: String, mode: Int): Boolean
}

interface ShieldStore {
    fun readSnapshot(): Map<String, Int>
    fun writeSnapshot(snapshot: Map<String, Int>)
    fun clearSnapshot()
    fun isShieldEnabled(): Boolean
    fun setShieldEnabled(enabled: Boolean)
    fun isPendingResync(): Boolean
    fun setPendingResync(pending: Boolean)
}

data class ShieldTarget(val packageName: String, val isSystem: Boolean)

data class ShieldStatus(val enabled: Boolean, val protectedCount: Int, val pendingResync: Boolean)

class AppOpsPrivacyShield(
    private val gateway: AppOpsGateway,
    private val store: ShieldStore,
    private val isBound: () -> Boolean
) {
    sealed class Result {
        object Success : Result()
        object ShizukuRequired : Result()
    }

    suspend fun enable(workUserId: Int, targets: List<ShieldTarget>): Result {
        if (!isBound()) return Result.ShizukuRequired
        val snapshot = store.readSnapshot().toMutableMap()
        for (target in targets) {
            if (isExcluded(target)) continue
            applyOps(target.packageName, workUserId, snapshot)
        }
        store.writeSnapshot(snapshot)
        store.setShieldEnabled(true)
        store.setPendingResync(false)
        return Result.Success
    }

    suspend fun disable(workUserId: Int): Result {
        if (!isBound()) return Result.ShizukuRequired
        for ((key, prevMode) in store.readSnapshot()) {
            val sep = key.indexOf('|')
            if (sep <= 0) continue
            gateway.setOp(key.substring(0, sep), workUserId, key.substring(sep + 1), prevMode)
        }
        store.clearSnapshot()
        store.setShieldEnabled(false)
        store.setPendingResync(false)
        return Result.Success
    }

    suspend fun applyToPackageIfEnabled(workUserId: Int, target: ShieldTarget): Result {
        if (!store.isShieldEnabled() || isExcluded(target)) return Result.Success
        if (!isBound()) {
            store.setPendingResync(true)
            return Result.ShizukuRequired
        }
        val snapshot = store.readSnapshot().toMutableMap()
        if (isFullyCovered(target.packageName, snapshot)) return Result.Success
        applyOps(target.packageName, workUserId, snapshot)
        store.writeSnapshot(snapshot)
        return Result.Success
    }

    suspend fun resyncIfPending(workUserId: Int, targets: List<ShieldTarget>): Result {
        if (!store.isShieldEnabled() || !store.isPendingResync()) return Result.Success
        if (!isBound()) return Result.ShizukuRequired
        val snapshot = store.readSnapshot().toMutableMap()
        for (target in targets) {
            if (isExcluded(target)) continue
            applyOps(target.packageName, workUserId, snapshot)
        }
        store.writeSnapshot(snapshot)
        store.setPendingResync(false)
        return Result.Success
    }

    fun status(): ShieldStatus =
        ShieldStatus(store.isShieldEnabled(), protectedPackageCount(), store.isPendingResync())

    fun protectedPackageCount(): Int =
        store.readSnapshot().keys.filter { it.contains('|') }
            .map { it.substringBefore('|') }.distinct().size

    fun isExcluded(target: ShieldTarget): Boolean =
        target.packageName == BuildConfig.APPLICATION_ID || target.isSystem

    private suspend fun applyOps(pkg: String, workUserId: Int, snapshot: MutableMap<String, Int>) {
        for (op in SHIELD_OPS) {
            val key = "$pkg|$op"
            if (!snapshot.containsKey(key)) {
                val prev = gateway.getOp(pkg, workUserId, op)
                if (prev >= 0) snapshot[key] = prev
            }
            gateway.setOp(pkg, workUserId, op, MODE_IGNORED)
        }
    }

    private fun isFullyCovered(pkg: String, snapshot: Map<String, Int>): Boolean =
        SHIELD_OPS.all { snapshot.containsKey("$pkg|$it") }

    companion object {
        // AppOpsManager.MODE_IGNORED: apps keep believing they hold the permission
        // and receive empty/null data instead of an exception. Never MODE_ERRORED
        // (2), which would crash or block app UIs.
        const val MODE_IGNORED = 1

        val SHIELD_OPS = listOf(
            "android:read_phone_state",
            "android:read_phone_numbers",
            "android:read_device_identifiers",
            "android:coarse_location",
            "android:fine_location",
            "android:activity_recognition",
            "android:body_sensors",
            "android:get_usage_stats",
            "android:loader_usage_stats",
            "android:read_clipboard"
        )
    }
}
