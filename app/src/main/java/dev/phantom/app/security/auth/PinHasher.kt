package dev.phantom.app.security.auth

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

// PBKDF2-HMAC-SHA256 (RFC 2898) implemented over javax.crypto.Mac so it works
// identically on every supported API level (SecretKeyFactory only gained
// PBKDF2WithHmacSHA256 on API 26, but minSdk is 24).
object PinHasher {
    const val ITERATIONS = 120_000
    const val SALT_BYTES = 16
    const val DERIVED_BYTES = 32
    const val MIN_PIN_LENGTH = 4
    const val MAX_PIN_LENGTH = 64

    private val RANDOM = SecureRandom()

    @JvmStatic
    fun newSalt(): ByteArray {
        val salt = ByteArray(SALT_BYTES)
        RANDOM.nextBytes(salt)
        return salt
    }

    @JvmStatic
    fun isValidPin(pin: String): Boolean =
        pin.length in MIN_PIN_LENGTH..MAX_PIN_LENGTH

    @JvmStatic
    @JvmOverloads
    fun hash(pin: String, salt: ByteArray, iterations: Int = ITERATIONS): ByteArray {
        require(salt.isNotEmpty()) { "Salt must not be empty" }
        require(iterations > 0) { "Iterations must be positive" }
        return pbkdf2(pin.toByteArray(Charsets.UTF_8), salt, iterations, DERIVED_BYTES)
    }

    @JvmStatic
    @JvmOverloads
    fun verify(pin: String, salt: ByteArray, expected: ByteArray, iterations: Int = ITERATIONS): Boolean {
        if (salt.isEmpty() || expected.isEmpty()) return false
        return MessageDigest.isEqual(hash(pin, salt, iterations), expected)
    }

    private fun pbkdf2(password: ByteArray, salt: ByteArray, iterations: Int, dkLen: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        // RFC 2104: keys shorter than the block size are zero-padded. An empty
        // password is therefore equivalent to a zero-filled 64-byte block,
        // which SecretKeySpec would otherwise reject.
        val keyBytes = if (password.isEmpty()) ByteArray(64) else password
        mac.init(SecretKeySpec(keyBytes, "HmacSHA256"))
        val hLen = mac.macLength
        val blocks = (dkLen + hLen - 1) / hLen
        val out = ByteArray(dkLen)
        val intBlock = ByteArray(4)
        for (block in 1..blocks) {
            intBlock[0] = (block ushr 24).toByte()
            intBlock[1] = (block ushr 16).toByte()
            intBlock[2] = (block ushr 8).toByte()
            intBlock[3] = block.toByte()
            mac.update(salt)
            mac.update(intBlock)
            var u = mac.doFinal()
            val t = u.copyOf()
            for (iter in 2..iterations) {
                u = mac.doFinal(u)
                for (k in t.indices) {
                    t[k] = (t[k].toInt() xor u[k].toInt()).toByte()
                }
            }
            val offset = (block - 1) * hLen
            val copyLen = minOf(hLen, dkLen - offset)
            System.arraycopy(t, 0, out, offset, copyLen)
        }
        return out
    }
}
