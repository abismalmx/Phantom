package dev.phantom.app.security.sanitize

import java.io.ByteArrayOutputStream

// Byte-level metadata stripper for images crossing the profile boundary.
// Works without Android graphics APIs (fully unit-testable) and preserves
// image quality because pixels are never re-encoded.
//
// JPEG: drops APP1 (Exif/XMP), non-ICC APP2, APP13 (Photoshop/IPTC) and COM
//       segments; truncates anything after EOI.
// PNG:  drops eXIf, tEXt, iTXt, zTXt and tIME chunks.
// WebP: drops EXIF and XMP chunks and clears the corresponding VP8X flags.
// Unknown formats are returned unchanged.
object FileSanitizer {
    private const val MAX_INPUT_BYTES = 64 * 1024 * 1024
    private val ICC_PREFIX = "ICC_PROFILE".toByteArray(Charsets.US_ASCII) + byteArrayOf(0)

    @JvmStatic
    fun isSupportedImage(data: ByteArray): Boolean =
        isJpeg(data) || isPng(data) || isWebP(data)

    @JvmStatic
    fun sanitize(data: ByteArray): ByteArray {
        if (data.size > MAX_INPUT_BYTES) {
            throw IllegalArgumentException("Image too large to sanitize safely")
        }
        return when {
            isJpeg(data) -> sanitizeJpeg(data)
            isPng(data) -> sanitizePng(data)
            isWebP(data) -> sanitizeWebP(data)
            else -> data
        }
    }

    private fun isJpeg(data: ByteArray): Boolean =
        data.size >= 4 && data[0] == 0xFF.toByte() && data[1] == 0xD8.toByte() && data[2] == 0xFF.toByte()

    private fun isPng(data: ByteArray): Boolean =
        data.size >= 8 && data[0] == 0x89.toByte() && data[1] == 0x50.toByte() &&
            data[2] == 0x4E.toByte() && data[3] == 0x47.toByte()

    private fun isWebP(data: ByteArray): Boolean =
        data.size >= 12 && data[0] == 'R'.code.toByte() && data[1] == 'I'.code.toByte() &&
            data[2] == 'F'.code.toByte() && data[3] == 'F'.code.toByte() &&
            data[8] == 'W'.code.toByte() && data[9] == 'E'.code.toByte() &&
            data[10] == 'B'.code.toByte() && data[11] == 'P'.code.toByte()

    private fun sanitizeJpeg(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(0xFF)
        out.write(0xD8)
        var i = 2
        while (i + 1 < data.size) {
            if (data[i] != 0xFF.toByte()) {
                i++
                continue
            }
            var marker = data[i + 1].toInt() and 0xFF
            while (marker == 0xFF && i + 2 < data.size) {
                i++
                marker = data[i + 1].toInt() and 0xFF
            }
            when {
                marker == 0xD9 -> {
                    // End of image: anything after EOI is dropped
                    out.write(0xFF)
                    out.write(0xD9)
                    return out.toByteArray()
                }
                marker == 0xDA -> {
                    // Start of Scan: copy the header, then entropy data up to EOI
                    if (i + 3 >= data.size) return out.toByteArray()
                    val len = readU16BE(data, i + 2)
                    if (len < 2 || i + 2 + len > data.size) return out.toByteArray()
                    out.write(data, i, 2 + len)
                    var j = i + 2 + len
                    while (j + 1 < data.size) {
                        if (data[j] == 0xFF.toByte()) {
                            val m = data[j + 1].toInt() and 0xFF
                            if (m == 0xD9) {
                                out.write(0xFF)
                                out.write(0xD9)
                                return out.toByteArray()
                            }
                            // Stuffed bytes (FF00), restart markers and fill bytes are pixel data
                            out.write(data, j, 2)
                            j += 2
                        } else {
                            out.write(data[j].toInt())
                            j++
                        }
                    }
                    return out.toByteArray()
                }
                marker == 0x01 || marker in 0xD0..0xD7 -> {
                    out.write(data, i, 2)
                    i += 2
                }
                else -> {
                    if (i + 3 >= data.size) return out.toByteArray()
                    val len = readU16BE(data, i + 2)
                    if (len < 2 || i + 2 + len > data.size) return out.toByteArray()
                    val isPrivacySegment = marker == 0xE1 || marker == 0xED || marker == 0xFE ||
                        (marker == 0xE2 && !isIccSegment(data, i + 4, len - 2))
                    if (!isPrivacySegment) {
                        out.write(data, i, 2 + len)
                    }
                    i += 2 + len
                }
            }
        }
        return out.toByteArray()
    }

    private fun isIccSegment(data: ByteArray, offset: Int, length: Int): Boolean {
        if (length < ICC_PREFIX.size) return false
        for (k in ICC_PREFIX.indices) {
            if (data[offset + k] != ICC_PREFIX[k]) return false
        }
        return true
    }

    private val PNG_DROP_CHUNKS = setOf("eXIf", "tEXt", "iTXt", "zTXt", "tIME")

    private fun sanitizePng(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(data, 0, 8)
        var i = 8
        while (i + 12 <= data.size) {
            val len = readI32BE(data, i)
            if (len < 0 || i.toLong() + 12L + len.toLong() > data.size.toLong()) break
            val type = String(data, i + 4, 4, Charsets.US_ASCII)
            if (type !in PNG_DROP_CHUNKS) {
                out.write(data, i, 12 + len)
            }
            i += 12 + len
            if (type == "IEND") break
        }
        return out.toByteArray()
    }

    private fun sanitizeWebP(data: ByteArray): ByteArray {
        val body = ByteArrayOutputStream()
        var i = 12
        var changed = false
        while (i + 8 <= data.size) {
            val fourcc = String(data, i, 4, Charsets.US_ASCII)
            val size = readI32LE(data, i + 4)
            if (size < 0 || i.toLong() + 8L + size.toLong() > data.size.toLong()) break
            val payload = data.copyOfRange(i + 8, i + 8 + size)
            when (fourcc) {
                "EXIF", "XMP " -> changed = true
                "VP8X" -> {
                    if (payload.isNotEmpty()) {
                        val flags = payload[0].toInt() and 0xFF
                        // Bit 0x08 = EXIF present, bit 0x04 = XMP present
                        val cleared = flags and (0x08 or 0x04).inv()
                        if (cleared != flags) {
                            payload[0] = cleared.toByte()
                            changed = true
                        }
                    }
                    writeRiffChunk(body, fourcc, payload)
                }
                else -> writeRiffChunk(body, fourcc, payload)
            }
            i += 8 + size + (size and 1)
        }
        if (!changed) return data
        val out = ByteArrayOutputStream()
        out.write("RIFF".toByteArray(Charsets.US_ASCII))
        writeI32LE(out, body.size() + 4)
        out.write("WEBP".toByteArray(Charsets.US_ASCII))
        body.writeTo(out)
        return out.toByteArray()
    }

    private fun writeRiffChunk(out: ByteArrayOutputStream, fourcc: String, payload: ByteArray) {
        out.write(fourcc.toByteArray(Charsets.US_ASCII))
        writeI32LE(out, payload.size)
        out.write(payload)
        if (payload.size and 1 == 1) out.write(0)
    }

    private fun readU16BE(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun readI32BE(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 24) or ((data[offset + 1].toInt() and 0xFF) shl 16) or
            ((data[offset + 2].toInt() and 0xFF) shl 8) or (data[offset + 3].toInt() and 0xFF)

    private fun readI32LE(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8) or
            ((data[offset + 2].toInt() and 0xFF) shl 16) or ((data[offset + 3].toInt() and 0xFF) shl 24)

    private fun writeI32LE(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 24) and 0xFF)
    }
}
