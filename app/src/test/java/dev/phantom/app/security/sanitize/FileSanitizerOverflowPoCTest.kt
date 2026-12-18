package dev.phantom.app.security.sanitize

import org.junit.Assert.assertTrue
import org.junit.Test

// Regression PoC for F18: integer overflow in PNG/WebP chunk length bounds check.
// A crafted chunk length of 0x7FFFFFFF overflows `i + 12 + len` to a negative Int,
// slipping past the bounds check and reaching ByteArrayOutputStream.write with a
// negative count -> IndexOutOfBoundsException on the binder thread (process crash).
// Desired behavior: fail closed (truncate) without throwing.
class FileSanitizerOverflowPoCTest {
    private fun pngSig() = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )

    @Test
    fun pngHugeChunkLengthFailsClosed() {
        // signature(8) + len=0x7FFFFFFF(4) + "IHDR"(4) + 4 payload bytes = 20 bytes
        val data = pngSig() + byteArrayOf(0x7F, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()) +
            "IHDR".toByteArray(Charsets.US_ASCII) + ByteArray(4)
        val out = FileSanitizer.sanitize(data) // must NOT throw IndexOutOfBoundsException
        assertTrue("overflowing chunk must be dropped, not copied", out.size <= 8)
    }

    @Test
    fun webpHugeChunkLengthFailsClosed() {
        val head = "RIFF".toByteArray(Charsets.US_ASCII) + ByteArray(4) +
            "WEBP".toByteArray(Charsets.US_ASCII)
        // "EXIF" chunk with size 0x7FFFFFFF (little-endian) + 8 bytes tail
        val data = head + "EXIF".toByteArray(Charsets.US_ASCII) +
            byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x7F) + ByteArray(8)
        val out = FileSanitizer.sanitize(data) // must NOT throw
        assertTrue(out.isNotEmpty())
    }
}
