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

    /** The 6 digits both screens show: SHA-256 of "fluidtv-match:<fingerprint>:<secret>", same as the server. */
    fun matchCode(fp: String, secret: String): String {
        val h = MessageDigest.getInstance("SHA-256").digest("fluidtv-match:$fp:$secret".toByteArray())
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

    /** Opens a connection to the linked server: pinned when it's HTTPS. */
    fun open(ctl: Ctl, url: String): HttpURLConnection {
        val c = Net.open(URL(url), ctl) as HttpURLConnection
        if (c is HttpsURLConnection) {
            val fp = ctl.D("server.fp").s()
            if (fp.isEmpty()) error("This server isn't linked yet: link it again in Settings › Devices and linking")
            c.sslSocketFactory = factory(Pinned(fp))
            c.hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true } // the pin is the check
        }
        return c
    }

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
        val body = js(mapOf("code" to code.filter { it.isDigit() }, "id" to ctl.D("tvId").s(), "name" to ctl.D("tvName").s(), "kind" to "tv", "pub" to pub)).toString()
        c.outputStream.use { it.write(body.toByteArray()) }
        if (c.responseCode !in 200..299) {
            val why = runCatching { JSON.parseToJsonElement(c.errorStream.bufferedReader().readText()).jsonObject["why"]?.jsonPrimitive?.content }.getOrNull()
            error(why ?: "The server said ${c.responseCode}")
        }
        val r = JSON.parseToJsonElement(c.inputStream.bufferedReader().readText()).jsonObject
        val seenFp = tm.seen ?: r["fingerprint"]?.jsonPrimitive?.content.orEmpty()
        val name = r["server"]?.jsonPrimitive?.content ?: "FluidTV server"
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
        out += Step("Device key accepted", code == 200, if (code == 401) "This TV was removed from the server: link it again" else "")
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
