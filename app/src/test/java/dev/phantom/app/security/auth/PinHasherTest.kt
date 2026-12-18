package dev.phantom.app.security.auth

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class PinHasherTest {
    @Test
    fun knownPbkdf2HmacSha256Vector() {
        // PBKDF2-HMAC-SHA256, password="password", salt="salt", c=1, dkLen=32
        val expected = hex("120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b")
        assertArrayEquals(expected, PinHasher.hash("password", "salt".toByteArray(), 1))
    }

    @Test
    fun knownPbkdf2HmacSha256VectorTwoIterations() {
        // c=2
        val expected = hex("ae4d0c95af6b46d32d0adff928f06dd02a303f8ef3c251dfd6e2d85a95474c43")
        assertArrayEquals(expected, PinHasher.hash("password", "salt".toByteArray(), 2))
    }

    @Test
    fun matchesJdkSecretKeyFactory() {
        // Cross-check the RFC 2898 implementation against the JDK reference
        val random = SecureRandom()
        repeat(3) {
            val pin = "pin-${random.nextInt(1000000)}"
            val salt = ByteArray(16).also { random.nextBytes(it) }
            val spec = PBEKeySpec(pin.toCharArray(), salt, 1000, 256)
            val reference = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).encoded
            assertArrayEquals(reference, PinHasher.hash(pin, salt, 1000))
        }
    }

    @Test
    fun verifyAcceptsCorrectPin() {
        val salt = PinHasher.newSalt()
        val hash = PinHasher.hash("123456", salt, 1000)
        assertTrue(PinHasher.verify("123456", salt, hash, 1000))
    }

    @Test
    fun verifyRejectsWrongPin() {
        val salt = PinHasher.newSalt()
        val hash = PinHasher.hash("123456", salt, 1000)
        assertFalse(PinHasher.verify("123457", salt, hash, 1000))
        assertFalse(PinHasher.verify("", salt, hash, 1000))
    }

    @Test
    fun verifyRejectsWrongSalt() {
        val hash = PinHasher.hash("123456", PinHasher.newSalt(), 1000)
        assertFalse(PinHasher.verify("123456", PinHasher.newSalt(), hash, 1000))
    }

    @Test
    fun saltsAreUniqueAndCorrectSize() {
        val a = PinHasher.newSalt()
        val b = PinHasher.newSalt()
        assertEquals(PinHasher.SALT_BYTES, a.size)
        assertFalse(a.contentEquals(b))
    }

    @Test
    fun defaultIterationCountMeetsSpec() {
        assertTrue(PinHasher.ITERATIONS >= 120_000)
    }

    @Test
    fun pinLengthValidation() {
        assertFalse(PinHasher.isValidPin("123"))
        assertTrue(PinHasher.isValidPin("1234"))
        assertTrue(PinHasher.isValidPin("a".repeat(64)))
        assertFalse(PinHasher.isValidPin("a".repeat(65)))
    }

    @Test
    fun verifyHandlesEmptyInputs() {
        assertFalse(PinHasher.verify("1234", ByteArray(0), ByteArray(32), 1000))
        assertFalse(PinHasher.verify("1234", ByteArray(16), ByteArray(0), 1000))
    }

    private fun hex(s: String): ByteArray =
        ByteArray(s.length / 2) { i ->
            ((Character.digit(s[i * 2], 16) shl 4) + Character.digit(s[i * 2 + 1], 16)).toByte()
        }
}
