package io.github.lin8x.fluidtv

import io.github.lin8x.fluidtv.data.Cipher
import io.github.lin8x.fluidtv.data.EncMode
import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

fun hex(s: String): ByteArray = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

/** Known-answer vectors from the standards, and the failure cases that must fail. */
class CipherTest {
    @Test fun aesGcmNistVector() {
        // NIST GCM test case 14: 256-bit zero key, zero IV, one zero block.
        val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(ByteArray(32), "AES"), javax.crypto.spec.GCMParameterSpec(128, ByteArray(12)))
        assertEquals("cea7403d4d606b6e074ec5d3baf39d18d0d1c8a799996bf0265b98b5d48ab919", c.doFinal(ByteArray(16)).hex())
    }

    @Test fun aesGcmSivRfc8452Vector() {
        // RFC 8452 appendix C.2, first AES-256-GCM-SIV vector: empty plaintext and AAD.
        val key = hex("0100000000000000000000000000000000000000000000000000000000000000")
        val box = Cipher.sivSeal(key, ByteArray(0), null, hex("030000000000000000000000"))
        assertEquals("07f5f4169bbf55a8400cd47ea6fd400f", box.copyOfRange(12, box.size).hex())
    }

    @Test fun argon2idRfc9106Vector() {
        // RFC 9106 section 5.3 (Argon2id): t=3, m=32 KiB, p=4, with secret and associated data.
        val g = Argon2BytesGenerator()
        g.init(Argon2Parameters.Builder(Argon2Parameters.ARGON2_id).withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withIterations(3).withMemoryAsKB(32).withParallelism(4)
            .withSalt(ByteArray(16) { 2 }).withSecret(ByteArray(8) { 3 }).withAdditional(ByteArray(12) { 4 }).build())
        val out = ByteArray(32).also { g.generateBytes(ByteArray(32) { 1 }, it) }
        assertEquals("0d640df58d78766c08c037a34a8b53c9d01ef0452d75b65eb52520e96b01e659", out.hex())
    }

    @Test fun x25519Rfc7748Vector() {
        val k = X25519PrivateKeyParameters(hex("a546e36bf0527c9d3b16154b82465edd62144c0ac1fc5a18506a2244ba449ac4"), 0)
        val out = ByteArray(32).also { X25519Agreement().apply { init(k) }.calculateAgreement(X25519PublicKeyParameters(hex("e6db6867583030db3594c1a424b15f7c726624ec26b3353b10a903a6d0ab1c4c"), 0), it, 0) }
        assertEquals("c3da55379de9c6908e94ea4df28d084f32eccf03491c71f754b4075577a28552", out.hex())
    }

    @Test fun pbkdf2Rfc7914Vector() {
        // PBKDF2-HMAC-SHA256("passwd", "salt", 1, 64) from RFC 7914 section 11.
        assertEquals("55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc49ca9cccf179b645991664b39d77ef317c71b845b1e30bd509112041d3a19783",
            Cipher.pbkdf2("passwd", "salt".toByteArray(), 1, 64).hex())
    }

    @Test fun hybridKemAgrees() {
        val keys = Cipher.hybridKeyPair()
        val (ct, ss) = Cipher.hybridEncap(keys.pub)
        assertEquals(32, ss.size)
        assertArrayEquals(ss, Cipher.hybridDecap(keys, ct))
        assertNotEquals(ss.hex(), Cipher.hybridDecap(Cipher.hybridKeyPair(), ct).hex())
    }

    @Test fun everyModeRoundTripsAndRejectsTampering() {
        val key = Cipher.random(32); val msg = "hello tv".toByteArray(); val aad = "header".toByteArray()
        for (m in listOf(EncMode.STANDARD, EncMode.STRONG)) {
            val box = Cipher.seal(m, key, msg, aad)
            assertArrayEquals(msg, Cipher.open(m, key, box, aad))
            val bad = box.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
            assertTrue("$m accepted a changed byte", runCatching { Cipher.open(m, key, bad, aad) }.isFailure)
            assertTrue("$m accepted changed associated data", runCatching { Cipher.open(m, key, box, "other".toByteArray()) }.isFailure)
            assertTrue("$m opened with the wrong key", runCatching { Cipher.open(m, Cipher.random(32), box, aad) }.isFailure)
        }
    }

    @Test fun wrongPassphraseIsRejected() {
        val key = Cipher.random(32)
        val std = Cipher.wrapWithSecret(EncMode.STANDARD, key, "1234", Cipher.Kdf("pbkdf2", t = 1000))
        val strong = Cipher.wrapWithSecret(EncMode.STRONG, key, "1234", Cipher.Kdf("argon2id", 1024, 1, 1))
        assertArrayEquals(key, Cipher.unwrapWithSecret(std, "1234"))
        assertArrayEquals(key, Cipher.unwrapWithSecret(strong, "1234"))
        assertNull(Cipher.unwrapWithSecret(std, "1235"))
        assertNull(Cipher.unwrapWithSecret(strong, "4321"))
    }

    @Test fun oldPinWrapStillOpens() {
        // FluidTV 0.1 stored "salt.wrap" with PBKDF2 (120 000 rounds) and AES-GCM.
        val key = Cipher.random(32); val salt = Cipher.random(16)
        val old = Cipher.b64(salt) + "." + Cipher.b64(Cipher.gcmSeal(Cipher.pbkdf2("2580", salt), key))
        assertArrayEquals(key, Cipher.unwrapWithSecret(old, "2580"))
    }
}
