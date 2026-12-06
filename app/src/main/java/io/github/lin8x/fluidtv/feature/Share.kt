package io.github.lin8x.fluidtv.feature

import io.github.lin8x.fluidtv.data.JSON
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.l
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.ui.Ctl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Sharing files with your PC through the FluidTV server's shared folder:
 * server "to-tv" → Files › From PC, and Files › To PC → server "from-tv".
 * Files keep coming as long as Share with computer is Auto-sync (Manual: when you open Files).
 */
object Share {
    private fun conn(ctl: Ctl, path: String, method: String = "GET"): HttpURLConnection {
        val base = ctl.D("server.url").s().trimEnd('/')
        return (URL("$base$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method; connectTimeout = 6000; readTimeout = 120_000
            setRequestProperty("Authorization", "Bearer " + ctl.D("server.token").s())
        }
    }
    private fun q(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun list(ctl: Ctl, dir: String): List<Pair<String, Long>> {
        val c = conn(ctl, "/api/files?path=${q(dir)}")
        val t = c.inputStream.bufferedReader().use { it.readText() }
        return JSON.parseToJsonElement(t).jsonArray.map { it.obj() }.filter { !it["dir"].b() }.map { it["name"].s() to it["size"].l() }
    }

    fun upload(ctl: Ctl, f: File, dir: String = "from-tv") {
        val c = conn(ctl, "/api/files/raw?path=${q("$dir/${f.name}")}", "PUT")
        c.doOutput = true; c.setFixedLengthStreamingMode(f.length())
        c.outputStream.use { o -> f.inputStream().use { it.copyTo(o) } }
        require(c.responseCode in 200..299) { "Server said ${c.responseCode}" }
    }

    /** One round both ways. Returns how many files moved. */
    fun once(ctl: Ctl): Int {
        if (ctl.D("server.url").s().isEmpty()) return 0
        var n = 0
        val inDir = Files.dir(ctl, "fromPc")
        list(ctl, "to-tv").forEach { (name, size) ->
            val f = File(inDir, name)
            if (!f.exists() || f.length() != size) {
                val c = conn(ctl, "/api/files/raw?path=${q("to-tv/$name")}")
                val tmp = File(inDir, ".$name.part")
                c.inputStream.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                tmp.renameTo(f); n++
            }
        }
        val there = list(ctl, "from-tv").toMap()
        Files.dir(ctl, "toPc").listFiles().orEmpty().filter { it.isFile && !it.name.startsWith(".") && there[it.name] != it.length() }.forEach { upload(ctl, it); n++ }
        return n
    }

    fun install(ctl: Ctl) {
        ctl.acts["sendpc"] = { p ->
            ctl.scope.launch {
                if (ctl.D("server.url").s().isEmpty()) { ctl.toast("Connect your FluidTV server first (Settings › Backup and server)"); return@launch }
                val r = withContext(Dispatchers.IO) { runCatching { upload(ctl, File(p)) } }
                ctl.toast(if (r.isSuccess) "Sent ${File(p).name} to your PC (the server's from-tv folder)" else "Could not send: ${r.exceptionOrNull()?.message}")
            }
        }
        ctl.acts["sharenow"] = {
            ctl.scope.launch { val r = withContext(Dispatchers.IO) { runCatching { once(ctl) } }; ctl.toast(r.fold({ if (it > 0) "$it files synced with your PC" else "Up to date" }, { "Could not sync: ${it.message}" })) }
        }
        ctl.scope.launch {
            while (isActive) {
                delay(5 * 60_000)
                if (ctl.D("share").s() == "Auto-sync" && io.github.lin8x.fluidtv.FluidApp.app.live.foreground) withContext(Dispatchers.IO) { runCatching { once(ctl) } }
            }
        }
    }
}
