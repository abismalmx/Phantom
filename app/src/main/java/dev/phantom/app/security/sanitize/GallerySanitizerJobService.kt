package dev.phantom.app.security.sanitize

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.provider.MediaStore
import android.util.Log
import dev.phantom.app.util.Utility
import java.util.concurrent.Executors

/**
 * Background JobService inside the Work Profile triggered automatically by
 * MediaStore content URI changes (photos & videos), so metadata is stripped
 * even when Phantom's UI/ShelterService is not running.
 */
class GallerySanitizerJobService : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        if (!Utility.isProfileOwner(this) || !GalleryMediaSanitizer.isEnabled()) {
            return false
        }
        executor.execute {
            try {
                GalleryMediaSanitizer.sanitizeAll(applicationContext)
            } catch (e: Exception) {
                Log.w(TAG, "Job sanitize failed: ${e.message}")
            } finally {
                jobFinished(params, false)
                // Re-arm the content-URI trigger for future photos/videos
                schedule(applicationContext)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = true

    companion object {
        private const val TAG = "PhantomMediaSanitizer"
        private const val JOB_ID = 0x504847 // "PHG"
        private val executor = Executors.newSingleThreadExecutor()

        @JvmStatic
        fun schedule(context: Context) {
            if (!Utility.isProfileOwner(context)) return
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            if (!GalleryMediaSanitizer.isEnabled()) {
                scheduler.cancel(JOB_ID)
                return
            }
            val component = ComponentName(context, GallerySanitizerJobService::class.java)
            val job = JobInfo.Builder(JOB_ID, component)
                .addTriggerContentUri(
                    JobInfo.TriggerContentUri(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS
                    )
                )
                .addTriggerContentUri(
                    JobInfo.TriggerContentUri(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS
                    )
                )
                .setTriggerContentUpdateDelay(1500L)
                .setTriggerContentMaxDelay(5000L)
                .build()
            scheduler.schedule(job)
        }
    }
}
