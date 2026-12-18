package dev.phantom.app.security.auth

import org.junit.Assert.assertArrayEquals
import org.junit.Test

// Effectiveness check (coordinator scope): the hand-rolled PBKDF2-HMAC-SHA256 in
// PinHasher must match RFC 7914 reference vectors, otherwise every PIN hash is wrong.
class PinHasherVectorPoCTest {
    private fun hex(s: String) = ByteArray(s.length / 2) {
        ((Character.digit(s[it * 2], 16) shl 4) + Character.digit(s[it * 2 + 1], 16)).toByte()
    }

    @Test
    fun rfc7914Vector_c1() {
        assertArrayEquals(
            hex("120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b"),
            PinHasher.hash("password", "salt".toByteArray(Charsets.US_ASCII), 1)
        )
    }

    @Test
    fun rfc7914Vector_c2() {
        assertArrayEquals(
            hex("ae4d0c95af6b46d32d0adff928f06dd02a303f8ef3c251dfd6e2d85a95474c43"),
            PinHasher.hash("password", "salt".toByteArray(Charsets.US_ASCII), 2)
        )
    }

    @Test
    fun rfc7914Vector_c4096() {
        assertArrayEquals(
            hex("c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a"),
            PinHasher.hash("password", "salt".toByteArray(Charsets.US_ASCII), 4096)
        )
    }

    @Test
    fun verifyRejectsWrongPin() {
        val salt = PinHasher.newSalt()
        val h = PinHasher.hash("1234", salt)
        org.junit.Assert.assertTrue(PinHasher.verify("1234", salt, h))
        org.junit.Assert.assertFalse(PinHasher.verify("1235", salt, h))
    }
}
