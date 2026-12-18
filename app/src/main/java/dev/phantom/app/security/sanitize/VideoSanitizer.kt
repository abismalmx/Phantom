package dev.phantom.app.security.sanitize

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import java.io.File
import java.nio.ByteBuffer

/**
 * Losslessly strips container metadata (GPS location, device model, timestamps,
 * encoder tags) from MP4/MOV/3GP videos by remuxing elementary streams via
 * MediaExtractor + MediaMuxer without re-encoding video or audio frames.
 */
object VideoSanitizer {
    private const val TAG = "PhantomMediaSanitizer"
    private const val MAX_VIDEO_BYTES = 250L * 1024L * 1024L
    private const val DEFAULT_BUFFER_BYTES = 1024 * 1024
    private const val MAX_BUFFER_BYTES = 4 * 1024 * 1024

    private val SUPPORTED_EXTENSIONS = setOf("mp4", "m4v", "mov", "3gp")

    @JvmStatic
    fun isSupportedVideoFile(file: File): Boolean =
        file.extension.lowercase() in SUPPORTED_EXTENSIONS

    @JvmStatic
    fun sanitizeInPlace(context: Context, target: File): Boolean {
        if (!target.exists() || !target.isFile || !target.canWrite()) return false
        if (!isSupportedVideoFile(target)) return false
        val len = target.length()
        if (len <= 0L || len > MAX_VIDEO_BYTES) return false

        val temp = File.createTempFile("phantom_vid_", ".mp4", context.cacheDir)
        var extractor: MediaExtractor? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        return try {
            extractor = MediaExtractor().apply { setDataSource(target.absolutePath) }
            val trackCount = extractor.trackCount
            if (trackCount <= 0) return false

            val activeMuxer = MediaMuxer(temp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = activeMuxer
            val indexMap = HashMap<Int, Int>(trackCount)
            var maxInputSize = DEFAULT_BUFFER_BYTES
            var rotationHint: Int? = null

            for (i in 0 until trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith("video/") && !mime.startsWith("audio/")) continue
                if (mime.startsWith("video/") && format.containsKey(MediaFormat.KEY_ROTATION)) {
                    rotationHint = format.getInteger(MediaFormat.KEY_ROTATION)
                }
                if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                    maxInputSize = maxOf(maxInputSize, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                }
                val dstTrack = activeMuxer.addTrack(format)
                indexMap[i] = dstTrack
                extractor.selectTrack(i)
            }

            if (indexMap.isEmpty()) return false
            rotationHint?.let { activeMuxer.setOrientationHint(it) }
            activeMuxer.start()
            muxerStarted = true

            val bufSize = maxInputSize.coerceIn(DEFAULT_BUFFER_BYTES, MAX_BUFFER_BYTES)
            val buffer = ByteBuffer.allocate(bufSize)
            val info = MediaCodec.BufferInfo()

            while (true) {
                info.offset = 0
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                val srcTrack = extractor.sampleTrackIndex
                val dstTrack = indexMap[srcTrack]
                if (dstTrack != null) {
                    info.size = sampleSize
                    info.presentationTimeUs = extractor.sampleTime
                    info.flags = mapSampleFlags(extractor.sampleFlags)
                    activeMuxer.writeSampleData(dstTrack, buffer, info)
                }
                extractor.advance()
            }

            activeMuxer.stop()
            muxerStarted = false
            activeMuxer.release()
            muxer = null

            if (!temp.exists() || temp.length() <= 0L) return false
            temp.inputStream().use { input ->
                target.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Video sanitize failed for ${target.name}: ${e.message}")
            false
        } finally {
            try {
                if (muxerStarted) muxer?.stop()
            } catch (_: Exception) {
            }
            try {
                muxer?.release()
            } catch (_: Exception) {
            }
            try {
                extractor?.release()
            } catch (_: Exception) {
            }
            temp.delete()
        }
    }

    private fun mapSampleFlags(sampleFlags: Int): Int {
        var flags = 0
        if ((sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
            flags = flags or MediaCodec.BUFFER_FLAG_KEY_FRAME
        }
        if ((sampleFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME) != 0) {
            flags = flags or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
        }
        return flags
    }
}
