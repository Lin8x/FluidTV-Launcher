package io.github.lin8x.fluidtv.data

import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.engines.AESEngine
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.generators.MLKEMKeyPairGenerator
import org.bouncycastle.crypto.kems.MLKEMExtractor
import org.bouncycastle.crypto.kems.MLKEMGenerator
import org.bouncycastle.crypto.modes.GCMSIVBlockCipher
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.Argon2Parameters
import org.bouncycastle.crypto.params.HKDFParameters
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.MLKEMKeyGenerationParameters
import org.bouncycastle.crypto.params.MLKEMParameters
import org.bouncycastle.crypto.params.MLKEMPrivateKeyParameters
import org.bouncycastle.crypto.params.MLKEMPublicKeyParameters
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher as JCipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encryption for backups and sync, in plain JVM code so it can be tested off the TV.
 *
 *  Off       no encryption (still compressed). For people who keep backups on their own disks.
 *  Standard  AES-256-GCM; PIN stretched with PBKDF2-HMAC-SHA256.
 *  Strong    AES-256-GCM-SIV (misuse resistant) with a fresh key per file; PIN stretched with
 *            Argon2id (about one second, memory scaled to the box); new TVs receive the group key
 *            through a hybrid X25519 + ML-KEM-768 key exchange.
 *
 * Every file and sync entry says which one it used, so anything made earlier still opens.
 */
enum class EncMode(val id: Int, val label: String) {
    OFF(0, "Off"), STANDARD(1, "Standard"), STRONG(2, "Strong");
    companion object {
        fun of(id: Int) = entries.firstOrNull { it.id == id } ?: error("Unknown encryption $id")
        fun named(n: String) = entries.firstOrNull { it.label == n } ?: STANDARD
    }
}

object Cipher {
    private val rnd = SecureRandom()
    fun random(n: Int) = ByteArray(n).also { rnd.nextBytes(it) }
    fun b64(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
    fun unb64(s: String): ByteArray = Base64.getDecoder().decode(s)
    fun sha256(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(b)

    // ---------------------------------------------------------------- AEAD

    fun gcmSeal(key: ByteArray, plain: ByteArray, aad: ByteArray? = null): ByteArray {
        val iv = random(12)
        val c = JCipher.getInstance("AES/GCM/NoPadding")
        c.init(JCipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        if (aad != null) c.updateAAD(aad)
        return iv + c.doFinal(plain)
    }

    fun gcmOpen(key: ByteArray, box: ByteArray, aad: ByteArray? = null): ByteArray {
        val c = JCipher.getInstance("AES/GCM/NoPadding")
        c.init(JCipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, box, 0, 12))
        if (aad != null) c.updateAAD(aad)
        return c.doFinal(box, 12, box.size - 12)
    }

    fun sivSeal(key: ByteArray, plain: ByteArray, aad: ByteArray? = null, nonce: ByteArray = random(12)): ByteArray {
        val c = GCMSIVBlockCipher(AESEngine.newInstance())
        c.init(true, AEADParameters(KeyParameter(key), 128, nonce, aad))
        val out = ByteArray(c.getOutputSize(plain.size))
        val n = c.processBytes(plain, 0, plain.size, out, 0)
        c.doFinal(out, n)
        return nonce + out
    }

    fun sivOpen(key: ByteArray, box: ByteArray, aad: ByteArray? = null): ByteArray {
        val c = GCMSIVBlockCipher(AESEngine.newInstance())
        c.init(false, AEADParameters(KeyParameter(key), 128, box.copyOfRange(0, 12), aad))
        val out = ByteArray(c.getOutputSize(box.size - 12))
        val n = c.processBytes(box, 12, box.size - 12, out, 0)
        val m = c.doFinal(out, n)
        return out.copyOf(n + m)
    }

    fun seal(mode: EncMode, key: ByteArray, plain: ByteArray, aad: ByteArray? = null): ByteArray = when (mode) {
        EncMode.OFF -> plain
        EncMode.STANDARD -> gcmSeal(key, plain, aad)
        EncMode.STRONG -> sivSeal(key, plain, aad)
    }

    fun open(mode: EncMode, key: ByteArray, box: ByteArray, aad: ByteArray? = null): ByteArray = when (mode) {
        EncMode.OFF -> box
        EncMode.STANDARD -> gcmOpen(key, box, aad)
        EncMode.STRONG -> sivOpen(key, box, aad)
    }

    // ---------------------------------------------------------------- key stretching

    data class Kdf(val name: String, val m: Int = 0, val t: Int = 0, val p: Int = 1) {
        override fun toString() = if (name == "argon2id") "argon2id:$m,$t,$p" else "pbkdf2:$t"
        companion object {
            fun parse(s: String): Kdf = if (s.startsWith("argon2id:")) s.removePrefix("argon2id:").split(',').map { it.toInt() }.let { Kdf("argon2id", it[0], it[1], it[2]) }
                else Kdf("pbkdf2", t = s.removePrefix("pbkdf2:").toIntOrNull() ?: 120_000)
        }
    }

    fun pbkdf2(secret: String, salt: ByteArray, iter: Int = 120_000, bytes: Int = 32): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(secret.toCharArray(), salt, iter, bytes * 8)).encoded

    /** Argon2id. [mKiB] memory in KiB, [t] passes, [p] lanes. */
    fun argon2id(secret: String, salt: ByteArray, mKiB: Int, t: Int, p: Int = 1, bytes: Int = 32): ByteArray {
        val g = Argon2BytesGenerator()
        g.init(Argon2Parameters.Builder(Argon2Parameters.ARGON2_id).withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withSalt(salt).withMemoryAsKB(mKiB).withIterations(t).withParallelism(p).build())
        return ByteArray(bytes).also { g.generateBytes(secret.toByteArray(Charsets.UTF_8), it) }
    }

    fun stretch(secret: String, salt: ByteArray, kdf: Kdf): ByteArray =
        if (kdf.name == "argon2id") argon2id(secret, salt, kdf.m, kdf.t, kdf.p) else pbkdf2(secret, salt, kdf.t)

    /** Picks Argon2id settings that take about [targetMs] here: memory scaled to the box, then passes. */
    fun calibrateArgon(totalRamBytes: Long, targetMs: Long = 1000): Kdf {
        val m = when { totalRamBytes >= 3_000_000_000 -> 128 * 1024; totalRamBytes >= 1_500_000_000 -> 64 * 1024; else -> 32 * 1024 }
        var t = 1
        while (t < 10) {
            val start = System.nanoTime(); argon2id("calibrate", ByteArray(16), m, t)
            val ms = (System.nanoTime() - start) / 1_000_000
            if (ms * 1.0 >= targetMs * 0.8) break
            t = maxOf(t + 1, (t * targetMs / maxOf(ms, 1)).toInt().coerceAtMost(10))
        }
        return Kdf("argon2id", m, t, 1)
    }

    /** Key wrapped with a PIN: "kdf|salt|wrapped". Old files used "salt.wrapped" with PBKDF2. */
    fun wrapWithSecret(mode: EncMode, key: ByteArray, secret: String, kdf: Kdf): String {
        val salt = random(16)
        val w = seal(if (mode == EncMode.STRONG) EncMode.STRONG else EncMode.STANDARD, stretch(secret, salt, kdf), key)
        return "$kdf|${b64(salt)}|${b64(w)}|${mode.id}"
    }

    fun unwrapWithSecret(wrap: String, secret: String): ByteArray? = runCatching {
        if (!wrap.contains('|')) {
            val (s, w) = wrap.split('.')
            return gcmOpen(pbkdf2(secret, unb64(s)), unb64(w))
        }
        val parts = wrap.split('|')
        val mode = EncMode.of(parts.getOrNull(3)?.toInt() ?: 1)
        open(if (mode == EncMode.STRONG) EncMode.STRONG else EncMode.STANDARD, stretch(secret, unb64(parts[1]), Kdf.parse(parts[0])), unb64(parts[2]))
    }.getOrNull()

    fun hkdf(ikm: ByteArray, info: String, salt: ByteArray? = null, n: Int = 32): ByteArray {
        val g = HKDFBytesGenerator(SHA256Digest())
        g.init(HKDFParameters(ikm, salt, info.toByteArray()))
        return ByteArray(n).also { g.generateBytes(it, 0, n) }
    }

    // ---------------------------------------------------------------- hybrid X25519 + ML-KEM-768

    class HybridKeys(val pub: ByteArray, val priv: ByteArray)

    fun hybridKeyPair(): HybridKeys {
        val x = X25519PrivateKeyParameters(rnd)
        val g = MLKEMKeyPairGenerator().apply { init(MLKEMKeyGenerationParameters(rnd, MLKEMParameters.ml_kem_768)) }
        val kp = g.generateKeyPair()
        val mPub = (kp.public as MLKEMPublicKeyParameters).encoded
        val mPriv = (kp.private as MLKEMPrivateKeyParameters).encoded
        return HybridKeys(x.generatePublicKey().encoded + mPub, x.encoded + mPriv)
    }

    /** Returns (ciphertext, 32-byte shared secret). Both halves must break for the secret to leak. */
    fun hybridEncap(pub: ByteArray): Pair<ByteArray, ByteArray> {
        val xPub = X25519PublicKeyParameters(pub, 0)
        val mPub = MLKEMPublicKeyParameters(MLKEMParameters.ml_kem_768, pub.copyOfRange(32, pub.size))
        val eph = X25519PrivateKeyParameters(rnd)
        val xs = ByteArray(32).also { X25519Agreement().apply { init(eph) }.calculateAgreement(xPub, it, 0) }
        val enc = MLKEMGenerator(rnd).generateEncapsulated(mPub)
        val ct = eph.generatePublicKey().encoded + enc.encapsulation
        return ct to hkdf(xs + enc.secret, "fluidtv-hybrid-v1", sha256(ct + pub))
    }

    fun hybridDecap(keys: HybridKeys, ct: ByteArray): ByteArray {
        val xPriv = X25519PrivateKeyParameters(keys.priv, 0)
        val mPriv = MLKEMPrivateKeyParameters(MLKEMParameters.ml_kem_768, keys.priv.copyOfRange(32, keys.priv.size))
        val xs = ByteArray(32).also { X25519Agreement().apply { init(xPriv) }.calculateAgreement(X25519PublicKeyParameters(ct, 0), it, 0) }
        val ms = MLKEMExtractor(mPriv).extractSecret(ct.copyOfRange(32, ct.size))
        return hkdf(xs + ms, "fluidtv-hybrid-v1", sha256(ct + keys.pub))
    }

    /** Same id as FluidTV 0.1 used (HMAC-SHA256 of a label), so older backups still find their key. */
    fun keyId(k: ByteArray): String = javax.crypto.Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(k, "HmacSHA256")); doFinal("fluidtv-key-id".toByteArray()) }
        .joinToString("") { "%02x".format(it) }.take(16)
}

/**
 * The .fluidbak container.
 *  v1: "FLUIDBAK" 1 flags keyId [pinWrap] AES-GCM(group key, body)            (still readable)
 *  v2: "FLUIDBAK" 2 mode flags keyId [pinWrap] [wrapped file key] body
 *      Off: body is the compressed payload. Standard: AES-GCM with the group key.
 *      Strong: AES-GCM-SIV with a random file key, itself wrapped with the group key.
 * The header is authenticated as associated data.
 */
object BackupFormat {
    private val MAGIC = "FLUIDBAK".toByteArray()

    class Header(val version: Int, val mode: EncMode, val keyId: String, val pinWrap: String?, val fileKey: ByteArray?, val size: Int)

    fun write(mode: EncMode, groupKey: ByteArray, payload: ByteArray, pinWrap: String?): ByteArray {
        val fileKey = if (mode == EncMode.STRONG) Cipher.random(32) else null
        val header = ByteArrayOutputStream().also { o ->
            DataOutputStream(o).apply {
                write(MAGIC); writeByte(2); writeByte(mode.id)
                writeByte((if (pinWrap != null) 1 else 0) or (if (fileKey != null) 2 else 0))
                writeUTF(Cipher.keyId(groupKey))
                if (pinWrap != null) writeUTF(pinWrap)
                if (fileKey != null) { val w = Cipher.sivSeal(groupKey, fileKey, MAGIC); writeShort(w.size); write(w) }
            }
        }.toByteArray()
        val body = when (mode) {
            EncMode.OFF -> payload
            EncMode.STANDARD -> Cipher.gcmSeal(groupKey, payload, header)
            EncMode.STRONG -> Cipher.sivSeal(fileKey!!, payload, header)
        }
        return header + body
    }

    fun header(b: ByteArray): Header {
        val inp = DataInputStream(b.inputStream())
        val m = ByteArray(8); inp.readFully(m); require(m.contentEquals(MAGIC)) { "Not a FluidTV backup" }
        val v = inp.readUnsignedByte()
        if (v == 1) {
            val flags = inp.readUnsignedByte(); val id = inp.readUTF(); val wrap = if (flags and 1 != 0) inp.readUTF() else null
            return Header(1, EncMode.STANDARD, id, wrap, null, b.size - inp.available())
        }
        require(v == 2) { "This backup was made by a newer FluidTV" }
        val mode = EncMode.of(inp.readUnsignedByte()); val flags = inp.readUnsignedByte(); val id = inp.readUTF()
        val wrap = if (flags and 1 != 0) inp.readUTF() else null
        val fk = if (flags and 2 != 0) ByteArray(inp.readUnsignedShort()).also { inp.readFully(it) } else null
        return Header(2, mode, id, wrap, fk, b.size - inp.available())
    }

    /** Decrypts with [key] (the group key). Throws if the key is wrong or anything was changed. */
    fun read(b: ByteArray, key: ByteArray?): ByteArray {
        val h = header(b)
        val aad = b.copyOfRange(0, h.size); val body = b.copyOfRange(h.size, b.size)
        return when (h.mode) {
            EncMode.OFF -> body
            EncMode.STANDARD -> Cipher.gcmOpen(key ?: error("Needs a key"), body, aad)
            EncMode.STRONG -> Cipher.sivOpen(Cipher.sivOpen(key ?: error("Needs a key"), h.fileKey!!, MAGIC), body, aad)
        }
    }

    /** Sync entries: "e<mode>:" + base64. Entries without a prefix are old Standard ones. */
    fun sealEntry(mode: EncMode, key: ByteArray, json: ByteArray): String = "e${mode.id}:" + Cipher.b64(Cipher.seal(mode, Cipher.hkdf(key, "fluidtv-sync-v2"), json))
    fun openEntry(key: ByteArray, s: String): ByteArray =
        if (s.length > 3 && s[0] == 'e' && s[2] == ':') Cipher.open(EncMode.of(s[1] - '0'), Cipher.hkdf(key, "fluidtv-sync-v2"), Cipher.unb64(s.substring(3)))
        else Cipher.gcmOpen(key, Cipher.unb64(s))
}
