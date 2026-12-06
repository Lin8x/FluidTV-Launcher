package io.github.lin8x.fluidtv

import io.github.lin8x.fluidtv.data.BackupFormat
import io.github.lin8x.fluidtv.data.Cipher
import io.github.lin8x.fluidtv.data.EncMode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.Deflater
import java.util.zip.Inflater

class BackupFormatTest {
    private val payload = """{"state":{"profiles":[{"id":"me","n":"Me"}]},"made":1}""".repeat(50).toByteArray()
    private fun deflate(b: ByteArray) = Deflater().run { setInput(b); finish(); ByteArray(b.size + 64).let { o -> o.copyOf(deflate(o)) } }
    private fun inflate(b: ByteArray, n: Int) = Inflater().run { setInput(b); ByteArray(n).also { inflate(it) } }

    @Test fun encryptedRestoreRoundTripsInEveryMode() {
        val key = Cipher.random(32)
        for (m in EncMode.entries) {
            val file = BackupFormat.write(m, key, deflate(payload), null)
            val h = BackupFormat.header(file)
            assertEquals(2, h.version); assertEquals(m, h.mode); assertEquals(Cipher.keyId(key), h.keyId)
            assertArrayEquals(payload, inflate(BackupFormat.read(file, key), payload.size))
            if (m != EncMode.OFF) assertTrue("ciphertext shows the payload in $m", !String(file).contains("profiles"))
        }
    }

    @Test fun tamperedOrWrongKeyBackupsAreRejected() {
        val key = Cipher.random(32)
        for (m in listOf(EncMode.STANDARD, EncMode.STRONG)) {
            val file = BackupFormat.write(m, key, payload, null)
            val body = file.copyOf().also { it[it.size - 5] = (it[it.size - 5].toInt() xor 0x40).toByte() }
            assertTrue(runCatching { BackupFormat.read(body, key) }.isFailure)
            val head = file.copyOf().also { it[12] = (it[12].toInt() xor 1).toByte() }   // inside the key id
            assertTrue(runCatching { BackupFormat.read(head, key) }.isFailure)
            assertTrue(runCatching { BackupFormat.read(file, Cipher.random(32)) }.isFailure)
        }
    }

    @Test fun pinWrappedBackupOpensWithThePinOnly() {
        val key = Cipher.random(32)
        val wrap = Cipher.wrapWithSecret(EncMode.STRONG, key, "1357", Cipher.Kdf("argon2id", 1024, 1, 1))
        val file = BackupFormat.write(EncMode.STRONG, key, payload, wrap)
        val k = Cipher.unwrapWithSecret(BackupFormat.header(file).pinWrap!!, "1357")!!
        assertArrayEquals(payload, BackupFormat.read(file, k))
    }

    @Test fun version1BackupsStillOpen() {
        // Written exactly like FluidTV 0.1.0 did.
        val key = Cipher.random(32)
        val header = ByteArrayOutputStream().also { o -> DataOutputStream(o).apply { write("FLUIDBAK".toByteArray()); writeByte(1); writeByte(0); writeUTF(Cipher.keyId(key)) } }.toByteArray()
        val v1 = header + Cipher.gcmSeal(key, payload, header)
        val h = BackupFormat.header(v1)
        assertEquals(1, h.version); assertEquals(EncMode.STANDARD, h.mode)
        assertArrayEquals(payload, BackupFormat.read(v1, key))
    }

    @Test fun syncEntriesOldAndNew() {
        val key = Cipher.random(32); val e = """{"k":"mode","v":"X"}""".toByteArray()
        for (m in EncMode.entries) assertArrayEquals(e, BackupFormat.openEntry(key, BackupFormat.sealEntry(m, key, e)))
        assertArrayEquals(e, BackupFormat.openEntry(key, Cipher.b64(Cipher.gcmSeal(key, e))))   // FluidTV 0.1.0 entry
        assertTrue(runCatching { BackupFormat.openEntry(Cipher.random(32), BackupFormat.sealEntry(EncMode.STRONG, key, e)) }.isFailure)
    }

    @Test fun notABackup() { assertTrue(runCatching { BackupFormat.header("hello world, not a backup".toByteArray()) }.isFailure) }
}
