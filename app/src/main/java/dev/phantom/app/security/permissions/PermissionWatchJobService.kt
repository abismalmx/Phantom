package dev.phantom.app.security.permissions

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import dev.phantom.app.util.Utility

// Periodic backstop inside the work profile: detects newly granted sensitive
// permissions and revokes due ones even when Phantom's UI is not running.
// Persisted so it survives reboot; exact alarms provide timely revocation.
class PermissionWatchJobService : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        if (!Utility.isProfileOwner(this)) return false
        TempPermissionManager.runAsync(applicationContext) { ctx ->
            try {
                TempPermissionManager.scanAndEnforce(ctx)
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = true

    companion object {
        private const val JOB_ID = 0x54504D // "TPM"
        private const val PERIOD_MS = 15 * 60 * 1000L

        @JvmStatic
        fun schedule(context: Context) {
            if (!Utility.isProfileOwner(context)) return
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            if (!TempPermissionManager.store(context).isEnabled) {
                scheduler.cancel(JOB_ID)
                return
            }
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, PermissionWatchJobService::class.java))
                .setPeriodic(PERIOD_MS)
                .setPersisted(true)
                .build()
            scheduler.schedule(job)
        }

        @JvmStatic
        fun cancel(context: Context) {
            context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
        }
    }
}
