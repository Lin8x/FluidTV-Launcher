package io.github.lin8x.fluidtv.feature

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import io.github.lin8x.fluidtv.data.Crypto
import io.github.lin8x.fluidtv.data.JSON
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.js
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.service.HomeService
import io.github.lin8x.fluidtv.ui.Ctl
import io.github.lin8x.fluidtv.ui.openWeb
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * The phone remote: a small web page served by this TV on your home network.
 * Pairing: the QR carries a one-time code; the phone gets its own token, kept in Settings › Phone.
 * Inside FluidTV every key works. In other apps Android only lets FluidTV press Back and Home
 * (through the accessibility service); typing goes to FluidTV's own keyboard.
 */
object Remote {
    const val PORT = 8687
    var running by mutableStateOf(false)
    var code by mutableStateOf("")
    var lastPhone by mutableStateOf<String?>(null)
    /** Set while "Picture for <name>" is open on the Phone tab: the next photo becomes that picture. */
    @Volatile var pictureFor: ((String) -> Unit)? = null
    private var server: ServerSocket? = null
    private val pool = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())

    fun newCode() { code = (100000 + (Crypto.random(3).fold(0) { a, b -> a * 256 + (b.toInt() and 0xFF) } % 900000)).toString() }

    /** The TV's own address on the active network, like http://192.168.1.42:8687. Never a hostname. */
    fun base(ctl: Ctl): String? {
        val ip = io.github.lin8x.fluidtv.FluidApp.app.live.connection().third.split('|').firstOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        val port = server?.localPort ?: PORT
        return "http://$ip" + if (port == 80) "" else ":$port"
    }

    fun url(ctl: Ctl): String? = base(ctl)?.let { "$it/?code=$code" }

    fun start(ctl: Ctl) {
        if (running) return
        if (code.isEmpty()) newCode()
        val s = runCatching { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(PORT)) } }
            .recoverCatching { ServerSocket(0) }.getOrNull() ?: return
        server = s; running = true
        thread(name = "remote", isDaemon = true) {
            while (running) {
                val c = runCatching { s.accept() }.getOrNull() ?: break
                pool.execute { runCatching { handle(ctl, c) }; runCatching { c.close() } }
            }
        }
    }

    fun stop() { running = false; runCatching { server?.close() }; server = null }

    private fun phones(ctl: Ctl) = (ctl.D("phones") as? JsonArray).orEmpty().map { it.obj() }

    private fun handle(ctl: Ctl, sock: Socket) {
        sock.soTimeout = 15_000
        val inp = BufferedInputStream(sock.getInputStream()); val out = sock.getOutputStream()
        val line = readLine(inp) ?: return
        val (method, target) = line.split(' ').let { it.getOrElse(0) { "" } to it.getOrElse(1) { "/" } }
        val headers = HashMap<String, String>()
        while (true) { val h = readLine(inp) ?: break; if (h.isEmpty()) break; h.indexOf(':').takeIf { it > 0 }?.let { headers[h.substring(0, it).trim().lowercase()] = h.substring(it + 1).trim() } }
        val path = target.substringBefore('?')
        val q = target.substringAfter('?', "").split('&').filter { it.contains('=') }.associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        val len = headers["content-length"]?.toLongOrNull() ?: 0L
        if (method == "GET" && (path == "/" || path == "/index.html")) {
            val html = ctl.ctx.assets.open("remote.html").use { it.readBytes() }
            respond(out, 200, "text/html; charset=utf-8", html); return
        }
        // "Add to Home screen" on the phone: a manifest and icons. (No service worker: browsers only
        // allow those on HTTPS, and this page is plain HTTP on your home network.)
        if (method == "GET" && path == "/manifest.webmanifest") {
            val m = """{"name":"FluidTV remote","short_name":"FluidTV","start_url":"/","display":"standalone","background_color":"#07090f","theme_color":"#07090f",""" +
                """"icons":[{"src":"/icon-192.png","sizes":"192x192","type":"image/png"},{"src":"/icon-512.png","sizes":"512x512","type":"image/png"}]}"""
            respond(out, 200, "application/manifest+json", m.toByteArray()); return
        }
        if (method == "GET" && (path == "/icon-192.png" || path == "/icon-512.png")) {
            respond(out, 200, "image/png", ctl.ctx.assets.open("remote-" + path.removePrefix("/")).use { it.readBytes() }); return
        }
        // The page checks this now and then and offers to reload when FluidTV was updated.
        if (method == "GET" && path == "/api/version") { respond(out, 200, "application/json", "{\"v\":\"${io.github.lin8x.fluidtv.BuildConfig.VERSION_NAME}\"}".toByteArray()); return }
        if (method != "POST") { respond(out, 404, "text/plain", "Not found".toByteArray()); return }
        if (path == "/api/pair") {
            drain(inp, len)
            if (q["code"] != code || code.isEmpty()) { json(out, 403, "{\"why\":\"That code is old\"}"); return }
            val token = Crypto.hex(Crypto.random(16)); val name = q["name"]?.take(40) ?: "Phone"
            main.post {
                ctl.set("D.phones", (phones(ctl) + js(mapOf("id" to token.take(8), "n" to name, "hash" to Crypto.hex(Crypto.sha256(token.toByteArray())), "last" to System.currentTimeMillis())).obj()).takeLast(5))
                lastPhone = name; ctl.toast("$name is paired"); newCode()
            }
            json(out, 200, "{\"token\":\"$token\"}"); return
        }
        val tok = headers["x-token"].orEmpty()
        val phone = phones(ctl).firstOrNull { it["hash"].s() == Crypto.hex(Crypto.sha256(tok.toByteArray())) }
        if (tok.isEmpty() || phone == null) { drain(inp, len); json(out, 401, "{\"why\":\"Not paired\"}"); return }
        val allow = { k: String -> ctl.D("ph.$k").b() }
        when (path) {
            "/api/hello" -> { drain(inp, len); json(out, 200, js(mapOf("tv" to ctl.D("tvName").s("your TV"), "allow" to mapOf("remote" to allow("remote"), "kb" to allow("kb"), "send" to (allow("send") && ctl.D("inbox").b()), "find" to allow("find")), "picture" to (pictureFor != null))).toString()) }
            "/api/key" -> {
                val k = body(inp, len)?.let { JSON.parseToJsonElement(it).jsonObject["k"].s() } ?: ""
                if (!allow("remote")) { json(out, 403, "{\"why\":\"Remote is off on the TV\"}"); return }
                json(out, 200, "{\"note\":${js(key(ctl, k) ?: "")}}")
            }
            "/api/text" -> {
                val t = body(inp, len)?.let { JSON.parseToJsonElement(it).jsonObject["t"].s() } ?: ""
                if (!allow("kb")) { json(out, 403, "{\"why\":\"Keyboard is off on the TV\"}"); return }
                main.post { ctl.kbInput?.invoke(t) ?: ctl.toast("Open a text box on the TV first") }
                json(out, 200, "{\"note\":\"Typed on the TV\"}")
            }
            "/api/link" -> {
                val u = body(inp, len)?.let { JSON.parseToJsonElement(it).jsonObject["url"].s() }.orEmpty()
                if (!allow("send") || !ctl.D("inbox").b()) { json(out, 403, "{\"why\":\"The TV does not accept links right now\"}"); return }
                main.post { ctl.openWeb(if (u.startsWith("http")) u else "https://$u"); ctl.toast("Link from ${phone["n"].s()}") }
                json(out, 200, "{}")
            }
            "/api/upload" -> {
                if (!allow("send") || !ctl.D("inbox").b()) { drain(inp, len); json(out, 403, "{\"why\":\"The TV does not accept files right now\"}"); return }
                val name = URLDecoder.decode(headers["x-name"] ?: "file", "UTF-8").replace(Regex("[/\\\\:]"), "_").take(120)
                val dir = Files.dir(ctl, "phone"); var f = File(dir, name); var i = 2
                val base = name.substringBeforeLast('.'); val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
                while (f.exists()) { f = File(dir, "$base ($i)$ext"); i++ }
                f.outputStream().use { copy(inp, it, len) }
                val pic = pictureFor
                if (pic != null && f.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp", "heic", "gif")) main.post { pic(f.absolutePath) }
                else main.post { ctl.toast("${f.name} arrived from ${phone["n"].s()} · Files › ${ctl.D("stDir.phone").s()}") }
                json(out, 200, "{}")
            }
            "/api/find" -> {
                drain(inp, len)
                if (!allow("find")) { json(out, 403, "{\"why\":\"Off on the TV\"}"); return }
                thread { runCatching { val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 100); repeat(4) { tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 400); Thread.sleep(700) }; tg.release() } }
                json(out, 200, "{}")
            }
            else -> { drain(inp, len); json(out, 404, "{\"why\":\"Not found\"}") }
        }
    }

    /** Presses a key. Returns a note for the phone when Android doesn't allow it. */
    private fun key(ctl: Ctl, k: String): String? {
        val code = mapOf("up" to KeyEvent.KEYCODE_DPAD_UP, "down" to KeyEvent.KEYCODE_DPAD_DOWN, "left" to KeyEvent.KEYCODE_DPAD_LEFT, "right" to KeyEvent.KEYCODE_DPAD_RIGHT,
            "ok" to KeyEvent.KEYCODE_DPAD_CENTER, "back" to KeyEvent.KEYCODE_BACK, "menu" to KeyEvent.KEYCODE_MENU)[k]
        val act = ctl.activity
        val front = (act as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true
        if (k == "home") { main.post { if (front) ctl.homePressed() else HomeService.instance?.home() ?: act?.startActivity(android.content.Intent(act, io.github.lin8x.fluidtv.MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }; return null }
        if (code == null) return null
        if (front && act != null) {
            main.post { act.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); act.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }
            return null
        }
        if (k == "back") { HomeService.instance?.back() ?: return "Allow FluidTV's Accessibility permission for Back in other apps"; return null }
        return "Android only lets FluidTV press Back and Home inside other apps"
    }

    private fun readLine(i: InputStream): String? {
        val sb = StringBuilder()
        while (true) { val c = i.read(); if (c < 0) return if (sb.isEmpty()) null else sb.toString(); if (c == '\n'.code) return sb.toString().trimEnd('\r'); sb.append(c.toChar()); if (sb.length > 8192) return null }
    }
    private fun body(i: InputStream, len: Long): String? = if (len in 1..65536) ByteArray(len.toInt()).also { var r = 0; while (r < it.size) { val n = i.read(it, r, it.size - r); if (n < 0) break; r += n } }.decodeToString() else null
    private fun drain(i: InputStream, len: Long) { var left = len; val b = ByteArray(8192); while (left > 0) { val n = i.read(b, 0, minOf(b.size.toLong(), left).toInt()); if (n < 0) break; left -= n } }
    private fun copy(i: InputStream, o: OutputStream, len: Long) { var left = len; val b = ByteArray(65536); while (left > 0) { val n = i.read(b, 0, minOf(b.size.toLong(), left).toInt()); if (n < 0) break; o.write(b, 0, n); left -= n } }
    private fun json(o: OutputStream, code: Int, s: String) = respond(o, code, "application/json", s.toByteArray())
    private fun respond(o: OutputStream, code: Int, type: String, b: ByteArray) {
        o.write("HTTP/1.1 $code ${if (code == 200) "OK" else "Error"}\r\nContent-Type: $type\r\nContent-Length: ${b.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".toByteArray())
        o.write(b); o.flush()
    }
}
