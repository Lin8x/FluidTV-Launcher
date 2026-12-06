package io.github.lin8x.fluidtv.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encryption helpers.
 *  - At rest: AES-256-GCM with a non-exportable key in the Android Keystore.
 *  - PINs and passwords: never stored, only a salted PBKDF2-HMAC-SHA256 hash.
 *  - Backups and sync: AES-256-GCM with a random 256-bit group key that only your TVs hold
 *    (shown as a 24-word recovery key). Symmetric 256-bit keys keep their strength against
 *    known quantum attacks, so no extra post-quantum step is needed for data at rest.
 */
object Crypto {
    private const val ALIAS = "fluidtv-state-v1"
    private val rnd = SecureRandom()

    fun random(n: Int) = ByteArray(n).also { rnd.nextBytes(it) }

    private fun keystoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        fun spec(strongBox: Boolean) = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).apply { if (strongBox && android.os.Build.VERSION.SDK_INT >= 28) setIsStrongBoxBacked(true) }.build()
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        // A separate security chip (StrongBox) when the box has one, otherwise the TEE.
        return runCatching { kg.init(spec(true)); kg.generateKey() }.getOrElse { kg.init(spec(false)); kg.generateKey() }
    }

    /** Output: 12-byte IV followed by ciphertext and tag. */
    fun sealLocal(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, keystoreKey())
        return c.iv + c.doFinal(plain)
    }

    fun openLocal(box: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, keystoreKey(), GCMParameterSpec(128, box, 0, 12))
        return c.doFinal(box, 12, box.size - 12)
    }

    fun seal(key: ByteArray, plain: ByteArray, aad: ByteArray? = null): ByteArray {
        val iv = random(12)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        if (aad != null) c.updateAAD(aad)
        return iv + c.doFinal(plain)
    }

    fun open(key: ByteArray, box: ByteArray, aad: ByteArray? = null): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, box, 0, 12))
        if (aad != null) c.updateAAD(aad)
        return c.doFinal(box, 12, box.size - 12)
    }

    fun pbkdf2(secret: String, salt: ByteArray, iter: Int = 120_000, bytes: Int = 32): ByteArray {
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return f.generateSecret(PBEKeySpec(secret.toCharArray(), salt, iter, bytes * 8)).encoded
    }

    fun hashSecret(secret: String): Pair<String, String> {
        val salt = random(16)
        return b64(pbkdf2(secret, salt)) to b64(salt)
    }

    fun checkSecret(secret: String, hash: String, salt: String): Boolean {
        if (hash.isEmpty()) return false
        return MessageDigest.isEqual(pbkdf2(secret, unb64(salt)), unb64(hash))
    }

    fun sha256(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(b)
    fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        javax.crypto.Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }

    fun b64(b: ByteArray): String = Base64.encodeToString(b, Base64.NO_WRAP)
    fun unb64(s: String): ByteArray = Base64.decode(s, Base64.NO_WRAP)
    fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    /** 2048 is too many words to ship for a TV; 256 short, distinct words give 8 bits each. */
    val WORDS = ("acid aim air amber anchor apple arch arrow atlas aunt autumn axis badge baker bamboo banjo barn basil " +
        "beach beam bean bear bell berry bike birch bison blade blaze bloom board boat bolt bones bonus book boot bow brass " +
        "brave bread brick bridge brook brush bubble buddy bulb cabin cable cactus cake camel camp candle canoe canyon cape " +
        "card cargo carpet cedar chalk charm chess chili cider cinema circus city clay cliff clock cloud clover coal coast " +
        "cobalt cocoa comet coral cork cotton cove crane crater cream crest crown crystal cube cup curry cycle daisy dance " +
        "delta denim desert diesel dingo disco dock dolphin dome donkey dove dragon drum dune eagle echo eclipse elbow elm " +
        "ember emerald engine epic fabric falcon fern ferry fiber fig film flame flint flute foam forest fossil fox frost " +
        "fudge galaxy garden garlic gecko giant ginger glacier globe goat gold gorilla grape gravel guitar gull harbor hazel " +
        "helmet hero hill hippo honey hornet hotel husky iceberg igloo index iris island ivory jacket jade jaguar jazz jelly " +
        "jungle kayak kettle kiwi koala ladder lagoon lake lantern laser lava lemon lily lime linen lion lizard llama lobster " +
        "lotus lumen lunar magnet mango maple marble meadow melon meteor mint mirror moose mosaic moth motor mural nectar " +
        "needle nest noble nova nugget oak oasis ocean olive onion opal orbit orchid otter owl oyster paddle panda paper " +
        "parrot pastel peach pearl pebble pepper piano pilot pine pixel planet plaza plum polar pony poppy prism puffin " +
        "pulse quartz quest quill rabbit radar radio rain ranch raven reef rhino ribbon river robin rocket ruby saddle " +
        "saffron salmon sand satin scarf scout shell sierra silk silver sketch sky slate sloth snow solar sonic spark " +
        "spruce squid star stone storm sugar summit sun swan tango tea temple thunder tiger timber toast topaz torch " +
        "tower trail tulip tundra turtle twig umbra unicorn valley velvet violet viper volcano walnut walrus whale willow").split(" ")

    fun toWords(b: ByteArray): List<String> = b.map { WORDS[it.toInt() and 0xFF] }
    fun fromWords(w: List<String>): ByteArray? {
        val idx = w.map { x -> WORDS.indexOf(x.trim().lowercase()) }
        if (idx.any { it !in 0..255 }) return null
        return ByteArray(idx.size) { idx[it].toByte() }
    }
}
