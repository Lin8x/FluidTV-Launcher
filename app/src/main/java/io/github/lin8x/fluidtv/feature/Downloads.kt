package io.github.lin8x.fluidtv.feature

import android.webkit.CookieManager
import android.webkit.URLUtil
import androidx.compose.runtime.mutableStateMapOf
import io.github.lin8x.fluidtv.data.js
import io.github.lin8x.fluidtv.data.l
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.ui.Ctl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

/**
 * FluidTV Browser's downloads. FluidTV downloads the file itself (not Android's DownloadManager),
 * so it goes through the same connection as the page: your Tor or proxy choice, offline mode, the
 * page's cookies and user agent. Files land in the FluidTV folder's Downloads (Download/FluidTV/
 * Downloads by default), which the Files app shows. Every download is kept in a list ("D.dl":
 * name, address, size, progress, status, time, path), so it survives restarts; progress while
 * running is in [live]. Paused and failed downloads keep their ".part" file and carry on from it.
 */
object Downloads {
    /** A download in the list. status: "running", "paused", "done", "failed" (with [why]). */
    data class Item(
        val id: String, val name: String, val url: String, val size: Long, val done: Long, val status: String,
        val time: Long, val path: String, val why: String = "", val ua: String = "", val ref: String = "",
    ) {
        val file get() = File(path)
        val part get() = File("$path.part")
    }

    /** Progress of a running download: bytes so far, the whole size (0 if unknown), bytes a second. */
    data class Prog(val got: Long, val total: Long, val bps: Long)

    /** Running downloads' progress, by id (the Downloads panel reads this while they run). */
    val live = mutableStateMapOf<String, Prog>()
    private val jobs = mutableMapOf<String, Job>()

    fun list(ctl: Ctl): List<Item> = (ctl.D("dl") as? JsonArray).orEmpty().map { e ->
        val o = e.obj()
        Item(o["id"].s(), o["name"].s(), o["url"].s(), o["size"].l(), o["done"].l(), o["status"].s(), o["time"].l(), o["path"].s(),
            o["why"].s(), o["ua"].s(), o["ref"].s())
    }.map { if (it.status == "running" && it.id !in jobs) it.copy(status = "paused", done = it.part.length()) else it } // after a restart

    fun running(ctl: Ctl) = list(ctl).count { it.status == "running" }

    private fun put(ctl: Ctl, items: List<Item>) = ctl.set("D.dl", JsonArray(items.take(100).map { x ->
        js(mapOf("id" to x.id, "name" to x.name, "url" to x.url, "size" to x.size, "done" to x.done, "status" to x.status,
            "time" to x.time, "path" to x.path, "why" to x.why, "ua" to x.ua, "ref" to x.ref)) as JsonObject
    }))

    private fun save(ctl: Ctl, it: Item) {
        val all = list(ctl); val i = all.indexOfFirst { x -> x.id == it.id }
        put(ctl, if (i < 0) listOf(it) + all else all.toMutableList().also { l -> l[i] = it })
    }

    fun dir(ctl: Ctl): File = Files.dir(ctl, "downloads")

    /** A name that isn't taken yet in [dir]: "report.pdf", then "report (2).pdf"… */
    fun freeName(dir: File, name: String): String {
        val clean = name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().trimStart('.').ifEmpty { "download" }.take(120)
        fun taken(n: String) = File(dir, n).exists() || File(dir, "$n.part").exists()
        if (!taken(clean)) return clean
        val dot = clean.lastIndexOf('.').takeIf { it > 0 } ?: clean.length
        val base = clean.substring(0, dot); val ext = clean.substring(dot)
        var n = 2
        while (taken("$base ($n)$ext")) n++
        return "$base ($n)$ext"
    }

    /** The file name for a download: the server's Content-Disposition, else the address and type. */
    fun nameFor(url: String, disposition: String?, mime: String?): String {
        // RFC 6266 filename*=UTF-8''… first, which URLUtil doesn't read.
        val star = disposition?.let { Regex("filename\\*\\s*=\\s*(?i:UTF-8)''([^;]+)").find(it)?.groupValues?.get(1) }
        if (!star.isNullOrBlank()) return runCatching { java.net.URLDecoder.decode(star.trim('"', ' '), "UTF-8") }.getOrDefault(star)
        return URLUtil.guessFileName(url, disposition, mime?.substringBefore(';')?.trim()?.ifEmpty { null })
    }

    /** Starts downloading [url] (from the browser's download request). */
    fun start(ctl: Ctl, url: String, userAgent: String?, disposition: String?, mime: String?, referer: String?) {
        val now = System.currentTimeMillis()
        val dir = dir(ctl)
        val name = freeName(dir, nameFor(url, disposition, mime))
        val item = Item("d$now", name, url, 0, 0, "running", now, File(dir, name).path, ua = userAgent.orEmpty(), ref = referer.orEmpty())
        runCatching { item.part.createNewFile() } // holds the name
        save(ctl, item)
        ctl.toast("Downloading $name · Menu › ⬇ to see it")
        run(ctl, item)
    }

    /** Carries on a paused or failed download from where it stopped. */
    fun resume(ctl: Ctl, it: Item) {
        if (it.id in jobs) return
        val x = it.copy(status = "running", why = ""); save(ctl, x); run(ctl, x)
    }

    fun pause(ctl: Ctl, it: Item) {
        jobs.remove(it.id)?.cancel(); val total = live.remove(it.id)?.total ?: 0L
        save(ctl, it.copy(status = "paused", done = it.part.length(), size = if (total > 0) total else it.size))
    }

    /** Stops a download, throws away what it had and takes it off the list. */
    fun cancel(ctl: Ctl, it: Item) { jobs.remove(it.id)?.cancel(); live.remove(it.id); it.part.delete(); put(ctl, list(ctl).filter { x -> x.id != it.id }) }

    /** Takes it off the list (a finished file stays in Files › Downloads). */
    fun remove(ctl: Ctl, it: Item) { if (it.status != "done") it.part.delete(); put(ctl, list(ctl).filter { x -> x.id != it.id }) }

    fun deleteFile(ctl: Ctl, it: Item) { it.file.delete(); remove(ctl, it) }

    private fun run(ctl: Ctl, item: Item) {
        jobs[item.id] = ctl.scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { fetch(ctl, item) } }
            if (r.exceptionOrNull() is CancellationException) return@launch
            jobs.remove(item.id); val total = live.remove(item.id)?.total ?: 0L
            r.fold(
                { size -> save(ctl, item.copy(size = size, done = size, status = "done")); ctl.toast("✓ ${item.name} saved to Files › Downloads") },
                { e ->
                    save(ctl, item.copy(status = "failed", done = item.part.length(), size = if (total > 0) total else item.size, why = e.message ?: "the connection failed"))
                    ctl.toast("Couldn't download ${item.name}: ${e.message ?: "the connection failed"}")
                },
            )
        }
    }

    /** Saves bytes the page made itself (a blob: or data: download). */
    fun saveBytes(ctl: Ctl, name: String, bytes: ByteArray) {
        val now = System.currentTimeMillis()
        ctl.scope.launch {
            val dir = dir(ctl); val n = freeName(dir, name)
            withContext(Dispatchers.IO) { runCatching { File(dir, n).writeBytes(bytes) } }.fold(
                { save(ctl, Item("d$now", n, "(made by the page)", bytes.size.toLong(), bytes.size.toLong(), "done", now, File(dir, n).path)); ctl.toast("✓ $n saved to Files › Downloads") },
                { e -> ctl.toast("Couldn't save $n: ${e.message}") },
            )
        }
    }

    private suspend fun fetch(ctl: Ctl, item: Item): Long {
        var u = URL(item.url); var hops = 0
        val part = item.part
        val have = part.length()
        val c: HttpURLConnection
        while (true) {
            val x = Net.open(u, ctl) as HttpURLConnection
            x.instanceFollowRedirects = false; x.connectTimeout = 15_000; x.readTimeout = 30_000
            item.ua.ifEmpty { null }?.let { x.setRequestProperty("User-Agent", it) }
            item.ref.ifEmpty { null }?.let { x.setRequestProperty("Referer", it) }
            CookieManager.getInstance().getCookie(u.toString())?.let { x.setRequestProperty("Cookie", it) }
            if (have > 0) x.setRequestProperty("Range", "bytes=$have-")
            val code = x.responseCode
            if (code in 300..399 && hops < 8) { u = URL(u, x.getHeaderField("Location") ?: error("Redirect without an address")); hops++; x.disconnect(); continue }
            if (code == 416 && have > 0) { x.disconnect(); if (!part.renameTo(item.file)) error("couldn't save it"); return have } // it was all there
            if (code !in 200..299) error("the server said $code")
            c = x; break
        }
        val append = have > 0 && c.responseCode == 206 // otherwise the server sent the whole file again
        val start = if (append) have else 0L
        val total = c.contentLengthLong.let { if (it > 0) it + start else 0L }
        var got = start; var lastShown = 0L; var lastGot = start; var bps = 0L
        live[item.id] = Prog(got, total, 0)
        c.inputStream.use { ins -> FileOutputStream(part, append).use { os ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                coroutineContext.ensureActive()
                val n = ins.read(buf); if (n < 0) break
                os.write(buf, 0, n); got += n
                val t = System.currentTimeMillis()
                if (lastShown == 0L) lastShown = t
                if (t - lastShown >= 500) {
                    val now = (got - lastGot) * 1000 / (t - lastShown)
                    bps = if (bps == 0L) now else (bps * 2 + now) / 3
                    lastShown = t; lastGot = got; live[item.id] = Prog(got, total, bps)
                }
            }
        } }
        if (total > 0 && got < total) error("the download stopped early")
        if (!part.renameTo(item.file)) error("couldn't save it")
        return got
    }
}
