package dev.phantom.app.security.sanitize

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import dev.phantom.app.receivers.ShelterDeviceAdminReceiver
import dev.phantom.app.security.policy.PolicyFlags
import dev.phantom.app.util.LocalStorageManager
import dev.phantom.app.util.Utility
import java.io.File

/**
 * Strips EXIF/GPS/XMP/device metadata from photos and container metadata from
 * videos stored inside the Work Profile gallery.
 *
 * Uses a local fingerprint cache (size + mtime) to avoid re-processing files
 * after MediaScanner refreshes the entry.
 */
object GalleryMediaSanitizer {
    private const val TAG = "PhantomMediaSanitizer"
    private const val PREF_FILE = "phantom_sanitized_media"
    private const val MAX_IMAGE_BYTES = 64L * 1024L * 1024L

    data class ScanResult(
        val imagesCleaned: Int,
        val videosCleaned: Int,
        val skipped: Int,
        val errors: Int
    )

    @JvmStatic
    fun isEnabled(): Boolean =
        LocalStorageManager.getInstance().getBoolean(PolicyFlags.PREF_GALLERY_SANITIZER, true)

    @JvmStatic
    fun hasStoragePermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    @JvmStatic
    fun grantRuntimeMediaPermissionsIfProfileOwner(context: Context) {
        if (!Utility.isProfileOwner(context)) return
        val dpm = context.getSystemService(DevicePolicyManager::class.java) ?: return
        val admin = ComponentName(context, ShelterDeviceAdminReceiver::class.java)
        val perms = mutableListOf(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            perms.add(Manifest.permission.ACCESS_MEDIA_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.READ_MEDIA_IMAGES)
            perms.add(Manifest.permission.READ_MEDIA_VIDEO)
        }
        for (perm in perms) {
            try {
                dpm.setPermissionGrantState(
                    admin,
                    context.packageName,
                    perm,
                    DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED
                )
            } catch (_: SecurityException) {
            } catch (_: RuntimeException) {
            }
        }
    }

    @JvmStatic
    @Synchronized
    fun sanitizeAll(context: Context): ScanResult {
        if (!Utility.isProfileOwner(context) || !isEnabled()) {
            return ScanResult(0, 0, 0, 0)
        }
        grantRuntimeMediaPermissionsIfProfileOwner(context)
        if (!hasStoragePermission(context)) {
            Log.i(TAG, "Skipping gallery sanitize: MANAGE_EXTERNAL_STORAGE not granted in work profile")
            return ScanResult(0, 0, 0, 0)
        }

        val prefs = context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        var imagesCleaned = 0
        var videosCleaned = 0
        var skipped = 0
        var errors = 0
        val toRescan = mutableListOf<String>()

        val imageFiles = LinkedHashMap<String, File>()
        for (file in queryMediaFiles(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)) {
            imageFiles[file.absolutePath] = file
        }
        for (file in scanPublicMediaDirs(setOf("jpg", "jpeg", "png", "webp"))) {
            imageFiles[file.absolutePath] = file
        }

        for (file in imageFiles.values) {
            val fp = fingerprint(file)
            if (prefs.getString(file.absolutePath, null) == fp) {
                skipped++
                continue
            }
            when (sanitizeImageFile(context, file)) {
                true -> {
                    editor.putString(file.absolutePath, fingerprint(file))
                    imagesCleaned++
                    toRescan.add(file.absolutePath)
                }
                false -> {
                    // Already clean or unsupported format: record fingerprint so we don't re-read it
                    editor.putString(file.absolutePath, fingerprint(file))
                    skipped++
                }
                null -> errors++
            }
        }

        val videoFiles = LinkedHashMap<String, File>()
        for (file in queryMediaFiles(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)) {
            videoFiles[file.absolutePath] = file
        }
        for (file in scanPublicMediaDirs(setOf("mp4", "m4v", "mov", "3gp"))) {
            videoFiles[file.absolutePath] = file
        }

        for (file in videoFiles.values) {
            val fp = fingerprint(file)
            if (prefs.getString(file.absolutePath, null) == fp) {
                skipped++
                continue
            }
            if (!VideoSanitizer.isSupportedVideoFile(file)) {
                skipped++
                continue
            }
            if (VideoSanitizer.sanitizeInPlace(context, file)) {
                editor.putString(file.absolutePath, fingerprint(file))
                videosCleaned++
                toRescan.add(file.absolutePath)
            } else {
                errors++
            }
        }

        editor.apply()
        if (toRescan.isNotEmpty()) {
            MediaScannerConnection.scanFile(context, toRescan.toTypedArray(), null, null)
        }
        Log.i(
            TAG,
            "Gallery scan: imgs=${imageFiles.size} vids=${videoFiles.size} " +
                "imagesCleaned=$imagesCleaned videosCleaned=$videosCleaned skipped=$skipped errors=$errors"
        )
        return ScanResult(imagesCleaned, videosCleaned, skipped, errors)
    }

    /**
     * Returns true if the image was modified and cleaned, false if already clean/unsupported,
     * or null on I/O error.
     */
    private fun sanitizeImageFile(context: Context, file: File): Boolean? {
        if (!file.exists() || !file.isFile || !file.canWrite()) return null
        val len = file.length()
        if (len <= 0L || len > MAX_IMAGE_BYTES) return false

        return try {
            val raw = file.readBytes()
            if (!FileSanitizer.isSupportedImage(raw)) return false
            val orientation = readOrientation(file)
            val clean = FileSanitizer.sanitize(raw)
            if (clean.contentEquals(raw)) return false

            val temp = File.createTempFile("phantom_img_", ".tmp", context.cacheDir)
            try {
                temp.writeBytes(clean)
                if (orientation != ExifInterface.ORIENTATION_UNDEFINED &&
                    orientation != ExifInterface.ORIENTATION_NORMAL
                ) {
                    val exif = ExifInterface(temp.absolutePath)
                    exif.setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
                    exif.saveAttributes()
                }
                temp.inputStream().use { input ->
                    file.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            } finally {
                temp.delete()
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Image sanitize failed for ${file.name}: ${e.message}")
            null
        }
    }

    private fun readOrientation(file: File): Int {
        return try {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_UNDEFINED
            )
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_UNDEFINED
        }
    }

    private fun queryMediaFiles(context: Context, uri: Uri): List<File> {
        val result = mutableListOf<File>()
        val projection = arrayOf(MediaStore.MediaColumns.DATA)
        val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "${MediaStore.MediaColumns.IS_PENDING} = 0"
        } else {
            null
        }
        try {
            context.contentResolver.query(uri, projection, selection, null, null)?.use { cursor ->
                val dataIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA)
                while (cursor.moveToNext()) {
                    val path = cursor.getString(dataIdx) ?: continue
                    val file = File(path)
                    if (file.exists() && file.isFile) {
                        result.add(file)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "MediaStore query failed for $uri: ${e.message}")
        }
        return result
    }

    private fun scanPublicMediaDirs(extensions: Set<String>): List<File> {
        val result = mutableListOf<File>()
        val dirs = listOf(
            Environment.DIRECTORY_DOWNLOADS,
            Environment.DIRECTORY_PICTURES,
            Environment.DIRECTORY_DCIM,
            Environment.DIRECTORY_MOVIES
        )
        for (dirName in dirs) {
            val dir = Environment.getExternalStoragePublicDirectory(dirName) ?: continue
            if (!dir.exists() || !dir.isDirectory) continue
            dir.walkTopDown().maxDepth(3).forEach { file ->
                if (file.isFile && file.extension.lowercase() in extensions) {
                    result.add(file)
                }
            }
        }
        return result
    }

    private fun fingerprint(file: File): String = "${file.length()}:${file.lastModified()}"
}
