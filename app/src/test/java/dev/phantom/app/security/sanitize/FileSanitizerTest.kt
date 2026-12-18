package dev.phantom.app.security.sanitize

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class FileSanitizerTest {
    private fun segment(marker: Int, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(0xFF)
        out.write(marker)
        val len = payload.size + 2
        out.write((len shr 8) and 0xFF)
        out.write(len and 0xFF)
        out.write(payload)
        return out.toByteArray()
    }

    private fun buildJpeg(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(0xFF); out.write(0xD8)
        out.write(segment(0xE0, "JFIF".toByteArray() + byteArrayOf(0, 1, 2, 0, 0, 0, 0, 0, 0, 0)))
        out.write(segment(0xE1, "Exif".toByteArray() + byteArrayOf(0, 0) + "GPS-SECRET-LOCATION".toByteArray()))
        out.write(segment(0xE2, "ICC_PROFILE".toByteArray() + byteArrayOf(0, 1, 1, 0, 0, 0)))
        out.write(segment(0xE2, "FlashPix-PRIVATE".toByteArray()))
        out.write(segment(0xED, "Photoshop 3.0".toByteArray() + byteArrayOf(0) + "IPTC-SECRET".toByteArray()))
        out.write(segment(0xFE, "SECRET-COMMENT".toByteArray()))
        out.write(segment(0xDB, byteArrayOf(0, 1, 2, 3)))
        out.write(segment(0xC0, byteArrayOf(8, 0, 1, 0, 1, 1, 1, 0)))
        out.write(segment(0xDA, byteArrayOf(1, 1, 0, 0, 0x3F, 0)))
        // Entropy data with a stuffed FF00 and a restart marker FFD0
        out.write(byteArrayOf(0x12, 0xFF.toByte(), 0x00, 0x34, 0xFF.toByte(), 0xD0.toByte(), 0x56))
        out.write(0xFF); out.write(0xD9)
        out.write("JUNK-AFTER-EOI".toByteArray())
        return out.toByteArray()
    }

    @Test
    fun jpegStripsExifGpsCommentAndTrailingJunk() {
        val clean = FileSanitizer.sanitize(buildJpeg())
        val text = String(clean, Charsets.ISO_8859_1)
        assertFalse(text.contains("GPS-SECRET-LOCATION"))
        assertFalse(text.contains("SECRET-COMMENT"))
        assertFalse(text.contains("IPTC-SECRET"))
        assertFalse(text.contains("FlashPix-PRIVATE"))
        assertFalse(text.contains("JUNK-AFTER-EOI"))
        assertTrue(text.contains("JFIF"))
        assertTrue(text.contains("ICC_PROFILE"))
        // Ends exactly at EOI
        assertEquals(0xFF.toByte(), clean[clean.size - 2])
        assertEquals(0xD9.toByte(), clean[clean.size - 1])
        // Entropy data preserved (stuffed byte + restart marker)
        assertTrue(clean.indexOf(byteArrayOf(0x12, 0xFF.toByte(), 0x00, 0x34)) >= 0)
    }

    private fun ByteArray.indexOf(needle: ByteArray): Int {
        outer@ for (i in 0..size - needle.size) {
            for (j in needle.indices) {
                if (this[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun pngChunk(type: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(
            ((payload.size shr 24) and 0xFF).toByte(),
            ((payload.size shr 16) and 0xFF).toByte(),
            ((payload.size shr 8) and 0xFF).toByte(),
            (payload.size and 0xFF).toByte()))
        out.write(type.toByteArray(Charsets.US_ASCII))
        out.write(payload)
        out.write(byteArrayOf(0, 0, 0, 0)) // CRC placeholder (parser does not verify)
        return out.toByteArray()
    }

    private fun buildPng(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        out.write(pngChunk("IHDR", ByteArray(13) { it.toByte() }))
        out.write(pngChunk("eXIf", "EXIF-GPS-DATA".toByteArray()))
        out.write(pngChunk("tEXt", "CameraModel=SECRET".toByteArray()))
        out.write(pngChunk("iTXt", "XMP-SECRET".toByteArray()))
        out.write(pngChunk("tIME", byteArrayOf(7, 1, 1, 0, 0, 0)))
        out.write(pngChunk("IDAT", byteArrayOf(1, 2, 3, 4, 5)))
        out.write(pngChunk("IEND", ByteArray(0)))
        return out.toByteArray()
    }

    @Test
    fun pngStripsMetadataChunksKeepsImageData() {
        val clean = FileSanitizer.sanitize(buildPng())
        val text = String(clean, Charsets.ISO_8859_1)
        assertFalse(text.contains("eXIf"))
        assertFalse(text.contains("tEXt"))
        assertFalse(text.contains("iTXt"))
        assertFalse(text.contains("tIME"))
        assertFalse(text.contains("EXIF-GPS-DATA"))
        assertTrue(text.contains("IHDR"))
        assertTrue(text.contains("IDAT"))
        assertTrue(text.contains("IEND"))
        // IDAT payload intact
        assertTrue(clean.indexOf(byteArrayOf(1, 2, 3, 4, 5)) >= 0)
    }

    private fun riffChunk(fourcc: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(fourcc.toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(
            (payload.size and 0xFF).toByte(),
            ((payload.size shr 8) and 0xFF).toByte(),
            ((payload.size shr 16) and 0xFF).toByte(),
            ((payload.size shr 24) and 0xFF).toByte()))
        out.write(payload)
        if (payload.size and 1 == 1) out.write(0)
        return out.toByteArray()
    }

    private fun buildWebP(): ByteArray {
        val body = ByteArrayOutputStream()
        // VP8X flags: alpha (0x10) + EXIF (0x08) + XMP (0x04)
        body.write(riffChunk("VP8X", byteArrayOf(0x1C, 0, 0, 0, 0, 0, 0, 0, 0, 0)))
        body.write(riffChunk("EXIF", "EXIF-GPS".toByteArray()))
        body.write(riffChunk("XMP ", "XMP-DATA-ODD".toByteArray())) // odd size -> padding
        body.write(riffChunk("VP8 ", byteArrayOf(9, 8, 7, 6)))
        val out = ByteArrayOutputStream()
        out.write("RIFF".toByteArray())
        val size = body.size() + 4
        out.write(byteArrayOf(
            (size and 0xFF).toByte(),
            ((size shr 8) and 0xFF).toByte(),
            ((size shr 16) and 0xFF).toByte(),
            ((size shr 24) and 0xFF).toByte()))
        out.write("WEBP".toByteArray())
        body.writeTo(out)
        return out.toByteArray()
    }

    @Test
    fun webpStripsExifXmpAndClearsVp8xFlags() {
        val clean = FileSanitizer.sanitize(buildWebP())
        val text = String(clean, Charsets.ISO_8859_1)
        assertFalse(text.contains("EXIF-GPS"))
        assertFalse(text.contains("XMP-DATA-ODD"))
        assertTrue(text.contains("VP8X"))
        assertTrue(text.contains("VP8 "))
        // RIFF size field must match the new container size
        val riffSize = (clean[4].toInt() and 0xFF) or ((clean[5].toInt() and 0xFF) shl 8) or
            ((clean[6].toInt() and 0xFF) shl 16) or ((clean[7].toInt() and 0xFF) shl 24)
        assertEquals(clean.size - 8, riffSize)
        // VP8X flags: EXIF/XMP bits cleared, alpha preserved
        val vp8xOffset = text.indexOf("VP8X")
        assertEquals(0x10.toByte(), clean[vp8xOffset + 8])
        // Pixel payload intact
        assertTrue(clean.indexOf(byteArrayOf(9, 8, 7, 6)) >= 0)
    }

    @Test
    fun cleanWebpIsReturnedUnchanged() {
        val body = ByteArrayOutputStream()
        body.write(riffChunk("VP8 ", byteArrayOf(1, 2, 3)))
        val out = ByteArrayOutputStream()
        out.write("RIFF".toByteArray())
        val size = body.size() + 4
        out.write(byteArrayOf((size and 0xFF).toByte(), 0, 0, 0))
        out.write("WEBP".toByteArray())
        body.writeTo(out)
        val data = out.toByteArray()
        assertArrayEquals(data, FileSanitizer.sanitize(data))
    }

    @Test
    fun unknownFormatPassesThrough() {
        val data = "not an image at all".toByteArray()
        assertArrayEquals(data, FileSanitizer.sanitize(data))
        assertFalse(FileSanitizer.isSupportedImage(data))
    }

    @Test
    fun supportedDetection() {
        assertTrue(FileSanitizer.isSupportedImage(buildJpeg()))
        assertTrue(FileSanitizer.isSupportedImage(buildPng()))
        assertTrue(FileSanitizer.isSupportedImage(buildWebP()))
    }

    @Test
    fun jpegWithoutEoiDoesNotCrash() {
        val truncated = buildJpeg().copyOfRange(0, 20)
        val clean = FileSanitizer.sanitize(truncated)
        assertTrue(clean.size >= 2)
    }
}
