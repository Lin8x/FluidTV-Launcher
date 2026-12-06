package io.github.lin8x.fluidtv.feature

import android.content.Context
import io.github.lin8x.fluidtv.data.Crypto
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.js
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.data.with
import io.github.lin8x.fluidtv.ui.Ctl
import java.io.File
import io.github.lin8x.fluidtv.data.Cipher
import io.github.lin8x.fluidtv.data.EncMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The sync group key: 32 random bytes shared by all your TVs. Backups and sync changes are
 * encrypted with it before they leave the TV. On this TV it is sealed with the Keystore.
 * The recovery key is the same 32 bytes written as 32 words.
 * With "Protect backups with my PIN", each backup also carries the key wrapped with the PIN,
 * so a restore on a new TV needs either the PIN or the recovery words.
 */
object Keys {
    private fun file(ctx: Context) = File(ctx.filesDir, "group.key")

    @Synchronized fun group(ctx: Context): ByteArray {
        val f = file(ctx)
        if (f.exists()) runCatching { return Crypto.openLocal(f.readBytes()) }
        val k = Crypto.random(32)
        f.writeBytes(Crypto.sealLocal(k))
        return k
    }

    fun set(ctx: Context, k: ByteArray) { require(k.size == 32); file(ctx).writeBytes(Crypto.sealLocal(k)) }
    fun words(ctx: Context): List<String> = Crypto.toWords(group(ctx))
    fun fromWords(w: String): ByteArray? = Crypto.fromWords(w.trim().split(Regex("[\\s,·]+")).filter { it.isNotBlank() })?.takeIf { it.size == 32 }
    fun forget(ctx: Context) { file(ctx).delete() }

    /** Key ids let a TV tell which group a file belongs to without revealing the key. */
    fun id(k: ByteArray) = Crypto.hex(Crypto.hmac(k, "fluidtv-key-id".toByteArray())).take(16)

    /** Settings › Encryption › Backups and sync: Off, Standard or Strong. Older "off" switch maps to Off. */
    fun mode(ctl: Ctl): EncMode = if (!ctl.D("enc").b()) EncMode.OFF else EncMode.named(ctl.D("encMode").s("Standard"))

    /** Argon2id settings measured once on this box (about one second). */
    fun argon(ctl: Ctl): Cipher.Kdf {
        ctl.D("argon").s().takeIf { it.startsWith("argon2id:") }?.let { return Cipher.Kdf.parse(it) }
        val am = ctl.ctx.getSystemService(android.app.ActivityManager::class.java)
        val mi = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return Cipher.calibrateArgon(mi.totalMem).also { k -> ctl.scope.launch { ctl.d = ctl.d.with("argon", js(k.toString())) } }
    }

    /** The group key wrapped with the PIN, so a new TV can open a backup with the PIN alone. */
    fun pinChanged(ctl: Ctl, pin: String) {
        val mode = mode(ctl)
        ctl.scope.launch {
            val wrap = withContext(Dispatchers.Default) {
                val kdf = if (mode == EncMode.STRONG) argon(ctl) else Cipher.Kdf("pbkdf2", t = 120_000)
                Cipher.wrapWithSecret(mode, group(ctl.ctx), pin, kdf)
            }
            ctl.d = ctl.d.with("pinWrap", js(wrap))
        }
    }

    fun unwrapWithPin(wrap: String, pin: String): ByteArray? = Cipher.unwrapWithSecret(wrap, pin)

    fun pinWrap(ctl: Ctl): String? = if (ctl.D("pinKey").b()) ctl.D("pinWrap").s().ifEmpty { null } else null

    /** This TV's own hybrid (X25519 + ML-KEM-768) key pair, used when it joins or invites another TV. */
    fun device(ctx: Context): Cipher.HybridKeys {
        val f = File(ctx.filesDir, "device.keys")
        if (f.exists()) runCatching {
            val b = Crypto.openLocal(f.readBytes()); val n = (b[0].toInt() and 0xFF) shl 8 or (b[1].toInt() and 0xFF)
            return Cipher.HybridKeys(b.copyOfRange(2, 2 + n), b.copyOfRange(2 + n, b.size))
        }
        val k = Cipher.hybridKeyPair()
        f.writeBytes(Crypto.sealLocal(byteArrayOf((k.pub.size shr 8).toByte(), k.pub.size.toByte()) + k.pub + k.priv))
        return k
    }
}
