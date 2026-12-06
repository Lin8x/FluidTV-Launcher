package io.github.lin8x.fluidtv.feature

import android.content.Context
import io.github.lin8x.fluidtv.data.Crypto
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.js
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.data.with
import io.github.lin8x.fluidtv.ui.Ctl
import java.io.File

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

    /** The group key wrapped with the PIN, stored in the device state (sealed at rest anyway). */
    fun pinChanged(ctl: Ctl, pin: String) {
        val salt = Crypto.random(16)
        val wrap = Crypto.seal(Crypto.pbkdf2(pin, salt), group(ctl.ctx))
        ctl.d = ctl.d.with("pinWrap", js(Crypto.b64(salt) + "." + Crypto.b64(wrap)))
    }

    fun unwrapWithPin(wrap: String, pin: String): ByteArray? = runCatching {
        val (s, w) = wrap.split('.')
        Crypto.open(Crypto.pbkdf2(pin, Crypto.unb64(s)), Crypto.unb64(w))
    }.getOrNull()

    fun pinWrap(ctl: Ctl): String? = if (ctl.D("pinKey").b()) ctl.D("pinWrap").s().ifEmpty { null } else null
}
