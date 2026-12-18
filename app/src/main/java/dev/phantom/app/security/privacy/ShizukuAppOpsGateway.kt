package dev.phantom.app.security.privacy

import android.util.Log
import dev.phantom.app.privilege.ShizukuPrivilegeBridge

// Android adapter over the existing Shizuku bridge. The bridge already gates on
// State.BOUND and runs on Dispatchers.IO; an unsupported op degrades to -1/false
// and is logged as a warning without aborting the batch.
class ShizukuAppOpsGateway : AppOpsGateway {
    override suspend fun getOp(packageName: String, userId: Int, op: String): Int {
        val mode = ShizukuPrivilegeBridge.getAppOp(packageName, userId, op)
        if (mode < 0) Log.w(TAG, "AppOp unreadable/unsupported: $packageName/$op (user $userId)")
        return mode
    }

    override suspend fun setOp(packageName: String, userId: Int, op: String, mode: Int): Boolean {
        val ok = ShizukuPrivilegeBridge.setAppOp(packageName, userId, op, mode)
        if (!ok) Log.w(TAG, "AppOp set failed (unsupported op?): $packageName/$op -> $mode (user $userId)")
        return ok
    }

    private companion object {
        const val TAG = "PrivacyShield"
    }
}
