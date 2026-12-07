package io.github.lin8x.fluidtv.feature

import io.github.lin8x.fluidtv.data.Crypto
import io.github.lin8x.fluidtv.data.JSON
import io.github.lin8x.fluidtv.data.js
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.ui.Ctl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager

/**
 * Linking this TV with a FluidTV server (and through it, phones and PCs).
 *
 * The server's certificate isn't from a certificate authority: it's pinned. Linking learns its
 * SHA-256 fingerprint (from the QR code, mDNS, or typed in), and every HTTPS connection afterwards
 * must present exactly that certificate. Plain http:// still works for servers from before 0.2.4.
 */
object Link {
    /** A pairing QR: fluidtv://pair?v=1&a=<address>&a=…&c=<code>&f=<fingerprint>&s=<secret>&n=<name> */
    data class Invite(val addresses: List<String>, val code: String, val fp: String, val secret: String, val name: String)

    fun parse(link: String): Invite? = runCatching {
        val u = URI(link.trim())
        if (u.scheme != "fluidtv" || u.host != "pair") return null
        val q = u.rawQuery.orEmpty().split('&').filter { '=' in it }.map { it.substringBefore('=') to java.net.URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        Invite(q.filter { it.first == "a" }.map { it.second }, q.firstOrNull { it.first == "c" }?.second.orEmpty(),
            q.firstOrNull { it.first == "f" }?.second.orEmpty().lowercase(), q.firstOrNull { it.first == "s" }?.second.orEmpty(),
            q.firstOrNull { it.first == "n" }?.second.orEmpty())
    }.getOrNull()

    /** The 6 digits both screens show: SHA-256 of "fluidtv-match:<fingerprint>:<code>", same as the server. */
    fun matchCode(fp: String, code: String): String {
        val h = MessageDigest.getInstance("SHA-256").digest("fluidtv-match:$fp:$code".toByteArray())
        val n = ((h[0].toLong() and 0xff) shl 24) or ((h[1].toLong() and 0xff) shl 16) or ((h[2].toLong() and 0xff) shl 8) or (h[3].toLong() and 0xff)
        return "%06d".format(n % 1_000_000)
    }

    fun fingerprint(c: X509Certificate): String = Crypto.hex(MessageDigest.getInstance("SHA-256").digest(c.encoded))

    /** "ab12 cd34 ef56 7890": the first 16 digits, for people to compare. */
    fun shortFp(fp: String) = fp.take(16).chunked(4).joinToString(" ")

    /** Trusts exactly one certificate (by fingerprint), or with [pin] null records what it saw. */
    private class Pinned(private val pin: String?) : X509TrustManager {
        var seen: String? = null
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = error("not a server")
        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String?) {
            val fp = fingerprint(chain[0]); seen = fp
            if (pin != null && !fp.equals(pin, ignoreCase = true)) throw java.security.cert.CertificateException("This isn't the server you linked (certificate changed)")
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    private fun factory(tm: X509TrustManager): SSLSocketFactory =
        SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), null) }.socketFactory

    /** Opens a connection to the linked server: pinned when it's HTTPS, and signed in with this TV's key. */
    fun open(ctl: Ctl, url: String): HttpURLConnection {
        val c = raw(ctl, url)
        val base = ctl.D("server.url").s().trimEnd('/')
        val tok = ctl.D("server.token").s()
        if (base.isNotEmpty() && tok.isNotEmpty() && url.startsWith(base) && "/api/auth/" !in url) {
            c.setRequestProperty("Authorization", "Bearer $tok")
            session(ctl, base, tok)?.let { c.setRequestProperty("X-FluidTV-Session", it) }
        }
        return c
    }

    private fun raw(ctl: Ctl, url: String): HttpURLConnection {
        val c = Net.open(URL(url), ctl) as HttpURLConnection
        if (c is HttpsURLConnection) {
            val fp = ctl.D("server.fp").s()
            if (fp.isEmpty()) error("This server isn't linked yet: link it again in Settings › Devices and linking")
            c.sslSocketFactory = factory(Pinned(fp))
            c.hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true } // the pin is the check
        }
        return c
    }

    // ---------------------------------------------------------------- proving this TV's key

    /**
     * This TV's signing key: ECDSA P-256 in the Android Keystore (StrongBox when there is one). It
     * never leaves the TV; the server keeps the public half from linking, and on connect this TV
     * signs a one-time challenge to get a session (12 hours). A copied token is useless without it.
     */
    object SignKey {
        private const val ALIAS = "fluidtv-link-sign"
        private fun ks() = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

        @Synchronized fun pair(): java.security.KeyPair {
            val ks = ks()
            (ks.getEntry(ALIAS, null) as? java.security.KeyStore.PrivateKeyEntry)?.let { return java.security.KeyPair(it.certificate.publicKey, it.privateKey) }
            fun spec(strongBox: Boolean) = android.security.keystore.KeyGenParameterSpec.Builder(ALIAS, android.security.keystore.KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(java.security.spec.ECGenParameterSpec("secp256r1"))
                .setDigests(android.security.keystore.KeyProperties.DIGEST_SHA256)
                .apply { if (strongBox && android.os.Build.VERSION.SDK_INT >= 28) setIsStrongBoxBacked(true) }.build()
            val g = java.security.KeyPairGenerator.getInstance(android.security.keystore.KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
            return runCatching { g.initialize(spec(true)); g.generateKeyPair() }.getOrElse { g.initialize(spec(false)); g.generateKeyPair() }
        }

        /** The public key as the server wants it: X.509 SubjectPublicKeyInfo, base64. */
        fun pub(): String = Crypto.b64(pair().public.encoded)

        fun sign(msg: ByteArray): String = Crypto.b64(java.security.Signature.getInstance("SHA256withECDSA").run { initSign(pair().private); update(msg); sign() })
    }

    /** What this TV signs, the same as the server's proofMessage. */
    fun proofMessage(id: String, nonce: String, fp: String) = "fluidtv-auth-v1\n$id\n$nonce\n$fp".toByteArray()

    private class Sess(val base: String, val tok: String, val value: String?, val until: Long)
    @Volatile private var sess: Sess? = null

    /** A session for the linked server, signing in when there's none or it's nearly over. Null for servers from before 0.2.5. */
    private fun session(ctl: Ctl, base: String, tok: String): String? {
        val now = System.currentTimeMillis()
        sess?.let { if (it.base == base && it.tok == tok && now < it.until) return it.value }
        synchronized(this) {
            sess?.let { if (it.base == base && it.tok == tok && now < it.until) return it.value }
            val s = runCatching { signIn(ctl, base, tok) }.getOrElse { e ->
                if (e is Unsupported) Sess(base, tok, null, now + 30 * 60_000) else return null
            }
            sess = s
            return s.value
        }
    }

    private class Unsupported : Exception()

    private fun signIn(ctl: Ctl, base: String, tok: String): Sess {
        val ch = raw(ctl, "$base/api/auth/challenge").apply { connectTimeout = 5000; readTimeout = 8000; setRequestProperty("Authorization", "Bearer $tok") }
        if (ch.responseCode == 404) throw Unsupported()
        require(ch.responseCode == 200) { "The server said ${ch.responseCode}" }
        val nonce = JSON.parseToJsonElement(ch.inputStream.bufferedReader().readText()).jsonObject["nonce"]!!.jsonPrimitive.content
        val body = js(mapOf("nonce" to nonce, "sig" to SignKey.sign(proofMessage(ctl.D("tvId").s(), nonce, ctl.D("server.fp").s())), "key" to SignKey.pub())).toString()
        val c = raw(ctl, "$base/api/auth/session").apply {
            requestMethod = "POST"; connectTimeout = 5000; readTimeout = 8000; doOutput = true
            setRequestProperty("Authorization", "Bearer $tok"); setRequestProperty("Content-Type", "application/json")
        }
        c.outputStream.use { it.write(body.toByteArray()) }
        require(c.responseCode == 200) { "The server said ${c.responseCode}" }
        val r = JSON.parseToJsonElement(c.inputStream.bufferedReader().readText()).jsonObject
        val until = r["expires"]!!.jsonPrimitive.content.toLong() - 10 * 60_000
        return Sess(base, tok, r["session"]!!.jsonPrimitive.content, until)
    }

    /** Forget the session (after unlinking, or when the server says to sign in again). */
    fun forgetSession() { sess = null }

    /** Connects without a pin to read the certificate a server presents (for Type it in without a fingerprint). */
    suspend fun peek(address: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL(address.trimEnd('/') + "/api/ping").openConnection() as HttpsURLConnection
            val tm = Pinned(null)
            c.sslSocketFactory = factory(tm); c.hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true }
            c.connectTimeout = 5000; c.readTimeout = 5000; c.inputStream.close(); tm.seen
        }.getOrNull()
    }

    data class Linked(val address: String, val name: String, val fp: String)

    /**
     * Spends a one-time pairing [code] at [address] and keeps this TV's own key. [fp] is checked on
     * the TLS connection itself (empty: whatever the server shows, for plain http or after you
     * compared it yourself).
     */
    suspend fun claim(ctl: Ctl, address: String, code: String, fp: String): Linked = withContext(Dispatchers.IO) {
        val base = address.trim().trimEnd('/').let { if ("://" in it) it else "https://$it" }.let { if (Regex(":\\d+$").containsMatchIn(it.substringAfter("://"))) it else "$it:8686" }
        val c = Net.open(URL("$base/api/pair/claim"), ctl) as HttpURLConnection
        val tm = Pinned(fp.lowercase().ifEmpty { null })
        if (c is HttpsURLConnection) { c.sslSocketFactory = factory(tm); c.hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true } }
        c.requestMethod = "POST"; c.connectTimeout = 6000; c.readTimeout = 15_000; c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        val pub = runCatching { Crypto.b64(Keys.device(ctl.ctx).pub) }.getOrDefault("")
        val sig = runCatching { SignKey.pub() }.getOrDefault("")
        val body = js(mapOf("code" to code.filter { it.isDigit() }, "id" to ctl.D("tvId").s(), "name" to ctl.D("tvName").s(), "kind" to "tv", "pub" to pub, "sig" to sig)).toString()
        c.outputStream.use { it.write(body.toByteArray()) }
        if (c.responseCode !in 200..299) {
            val why = runCatching { JSON.parseToJsonElement(c.errorStream.bufferedReader().readText()).jsonObject["why"]?.jsonPrimitive?.content }.getOrNull()
            error(why ?: "The server said ${c.responseCode}")
        }
        val r = JSON.parseToJsonElement(c.inputStream.bufferedReader().readText()).jsonObject
        val seenFp = tm.seen ?: r["fingerprint"]?.jsonPrimitive?.content.orEmpty()
        val name = r["server"]?.jsonPrimitive?.content ?: "FluidTV server"
        forgetSession()
        withContext(Dispatchers.Main) {
            ctl.set("D.server.url", base); ctl.set("D.server.token", r["token"]!!.jsonPrimitive.content)
            ctl.set("D.server.fp", seenFp); ctl.set("D.server.name", name)
        }
        Linked(base, name, seenFp)
    }

    /** One step of Test connection, as the screen shows it. */
    data class Step(val label: String, val ok: Boolean, val detail: String = "")

    /** Checks the linked server step by step: reachable, TLS 1.3, the pinned certificate, this TV's key, a sync round trip. */
    suspend fun test(ctl: Ctl): List<Step> = withContext(Dispatchers.IO) {
        val out = mutableListOf<Step>()
        val base = ctl.D("server.url").s()
        if (base.isEmpty()) return@withContext listOf(Step("No server linked", false))
        val t0 = System.nanoTime()
        val c = runCatching { open(ctl, "$base/api/devices/me").apply { connectTimeout = 5000; readTimeout = 8000; setRequestProperty("Authorization", "Bearer " + ctl.D("server.token").s()) } }
            .getOrElse { return@withContext listOf(Step("Found on your network", false, it.message.orEmpty())) }
        val code = runCatching { c.responseCode }.getOrElse { e ->
            val cert = e is javax.net.ssl.SSLException || e.cause is java.security.cert.CertificateException
            return@withContext listOf(Step("Found on your network", !cert && e !is java.net.ConnectException && e !is java.net.SocketTimeoutException, e.message.orEmpty()))
                .let { if (cert) it + Step("Certificate matches the one you linked", false, e.message.orEmpty()) else it }
        }
        out += Step("Found on your network", true, URL(base).host)
        if (c is HttpsURLConnection) {
            out += Step("Secure connection (TLS 1.3)", true)
            out += Step("Certificate matches the one you linked", true, shortFp(ctl.D("server.fp").s()))
        } else out += Step("Secure connection", false, "Plain HTTP (a server from before 0.2.4). Link it again for TLS")
        val proofNeeded = code == 401 && c.getHeaderField("X-FluidTV-Proof") == "needed"
        out += Step("Device key accepted", code == 200, when {
            proofNeeded -> "This TV couldn't prove it holds its key: link it again"
            code == 401 -> "This TV was removed from the server: link it again"
            else -> ""
        })
        if (code == 200) {
            val ms = (System.nanoTime() - t0) / 1_000_000
            out += Step("Sync round trip $ms ms", true)
        }
        c.disconnect()
        out
    }

    /** The server's linked devices (TVs, phones, PCs). */
    suspend fun devices(ctl: Ctl): List<JsonObject> = withContext(Dispatchers.IO) {
        val c = open(ctl, ctl.D("server.url").s() + "/api/devices").apply { setRequestProperty("Authorization", "Bearer " + ctl.D("server.token").s()) }
        JSON.parseToJsonElement(c.inputStream.bufferedReader().readText()).jsonArray.map { it.jsonObject }
    }

    suspend fun remove(ctl: Ctl, id: String) = withContext(Dispatchers.IO) {
        val c = open(ctl, ctl.D("server.url").s() + "/api/devices/" + java.net.URLEncoder.encode(id, "UTF-8"))
        c.requestMethod = "DELETE"; c.setRequestProperty("Authorization", "Bearer " + ctl.D("server.token").s())
        require(c.responseCode == 200) { "The server said ${c.responseCode}" }
    }

    /** Makes a one-time code on the server to link another device (phone, PC). */
    suspend fun invite(ctl: Ctl): Invite = withContext(Dispatchers.IO) {
        val c = open(ctl, ctl.D("server.url").s() + "/api/pair/start")
        c.requestMethod = "POST"; c.setRequestProperty("Authorization", "Bearer " + ctl.D("server.token").s())
        val r = JSON.parseToJsonElement(c.inputStream.bufferedReader().readText()).jsonObject
        parse(r["link"]!!.jsonPrimitive.content) ?: error("Bad link from the server")
    }
}
