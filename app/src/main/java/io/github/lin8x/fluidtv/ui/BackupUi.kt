package io.github.lin8x.fluidtv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import io.github.lin8x.fluidtv.data.BK_GLYPH
import io.github.lin8x.fluidtv.data.PORTS
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.i
import io.github.lin8x.fluidtv.data.js
import io.github.lin8x.fluidtv.data.l
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.feature.Backup
import io.github.lin8x.fluidtv.feature.Dests
import io.github.lin8x.fluidtv.feature.Files
import io.github.lin8x.fluidtv.feature.Keys
import io.github.lin8x.fluidtv.feature.ServerFinder
import io.github.lin8x.fluidtv.feature.bkPlaces
import io.github.lin8x.fluidtv.feature.put
import io.github.lin8x.fluidtv.feature.setBkPlaces
import io.github.lin8x.fluidtv.feature.updateBkPlace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

private val BKC = mapOf("Fluid server" to "Your server", "USB drive" to "On this TV", "Folder on this TV" to "On this TV", "S3-compatible" to "Cloud", "Nextcloud" to "Cloud")
private fun bkCat(b: JsonObject) = BKC[b["type"].s()] ?: "Network"
private fun bkWhere(ctl: Ctl, b: JsonObject): String = when (b["type"].s()) {
    "Fluid server" -> ctl.D("server.url").s().ifEmpty { "Not connected" }
    "USB drive", "Folder on this TV" -> b["folder"].s()
    else -> (b["host"].s().ifEmpty { "No address yet" }) + (b["port"].i(0).takeIf { it > 0 && it != PORTS[b["type"].s()] }?.let { ":$it" } ?: "")
}

/** Back up to every place that is on. */
fun Ctl.bkNow(only: Int? = null) {
    val list = bkPlaces()
    val targets = list.indices.filter { (only == null && list[it]["on"].b()) || it == only }
    if (targets.isEmpty()) { toast("Turn on at least one backup place first"); return }
    toast("Backing up…")
    scope.launch {
        val data = withContext(Dispatchers.IO) { runCatching { Backup.pack(this@bkNow) } }.getOrElse { toast("Backup failed: ${it.message}"); return@launch }
        val name = Backup.fileName(); var ok = 0
        targets.forEach { i ->
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val d = Dests.of(this@bkNow, bkPlaces()[i]); d.put(name, data)
                    val keep = Backup.keepCount(this@bkNow)
                    if (bkPlaces()[i]["type"].s() != "Fluid server") io.github.lin8x.fluidtv.data.BackupRules.prune(d.list().map { it.first }, keep).forEach { runCatching { d.delete(it) } }
                }
            }
            updateBkPlace(i) { it.put("st", if (r.isSuccess) "ok" else "fail").put("last", System.currentTimeMillis()).put("err", r.exceptionOrNull()?.message ?: "") }
            if (r.isSuccess) ok++
        }
        set("D.bkLast", System.currentTimeMillis())
        val bad = targets.size - ok
        toast("Backup (${fmtSize(data.size.toLong())}, encrypted) sent to $ok of ${targets.size} places" + if (bad > 0) ". ${bkPlaces()[targets.first { bkPlaces()[it]["st"].s() == "fail" }]["name"].s()} failed: check its settings" else "")
    }
}

fun Ctl.bkTest(i: Int) {
    val b = bkPlaces()[i]
    scope.launch {
        val r = withContext(Dispatchers.IO) { runCatching { Dests.of(this@bkTest, b).test() } }
        toast(if (r.isSuccess) "${b["name"].s()}: connected, folder is writable" else "${b["name"].s()}: ${r.exceptionOrNull()?.message ?: "could not connect"}")
    }
}

/** Restore: from a file or a place. Asks for the PIN or recovery words when the key differs. */
fun Ctl.restoreBytes(data: ByteArray) {
    val go = { pin: String?, words: String? ->
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Backup.open(this@restoreBytes, data, pin, words) } }
            r.onSuccess { (payload, key) ->
                push("choice", "t" to "Restore this backup?", "sub" to "Made ${payload["made"].l().let { ago(it).lowercase() }} on ${payload["tv"].s()}. It replaces the profiles, layouts and settings on this TV. This TV keeps its own network and storage.",
                    "opts" to listOf(Triple("Restore", "Replace everything with the backup", "undo"), Triple("Cancel", "Keep things as they are", "lock")), "cb" to { v: String ->
                        if (v == "Restore") { Backup.restore(this@restoreBytes, payload, key); clearL(); toast("Restored. Welcome back.") }
                    })
            }.onFailure { toast(it.message ?: "Could not open the backup") }
        }
    }
    if (!Backup.needsSecret(this, data)) { go(null, null); return }
    val hasPin = runCatching { Backup.header(data).first.pinWrap != null }.getOrDefault(false)
    push("choice", "t" to "Unlock this backup", "sub" to "It was made with another key.", "opts" to listOfNotNull(
        if (hasPin) Triple("Type the PIN", "The PIN or password used on the TV that made it", "grid") else null,
        Triple("Type the recovery key", "The 32 words from Settings › Encryption", "key")), "cb" to { v: String ->
        if (v.startsWith("Type the PIN")) push("kb", "t" to "PIN or password", "v" to "", "mask" to true, "cb" to { p: String -> go(p, null) })
        else push("kb", "t" to "Recovery key (32 words)", "v" to "", "cb" to { w: String -> go(null, w) })
    })
}

fun Ctl.installBackupActs() {
    acts["bkplaces"] = { push("bkplaces", "f" to "All") }
    acts["bkadd"] = { push("bkadd") }
    acts["bknow"] = { bkNow() }
    acts["bkfile"] = {
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { val f = File(Files.dir(this@installBackupActs, "backups"), Backup.fileName()); f.writeBytes(Backup.pack(this@installBackupActs)); f } }
            r.onSuccess { toast("Saved ${it.name} to Files › ${it.parentFile?.name}. Copy it anywhere.") }.onFailure { toast("Could not save: ${it.message}") }
        }
    }
    acts["bkrestore"] = {
        val files = runCatching { Files.root(this).walkTopDown().maxDepth(4).filter { it.isFile && it.extension == "fluidbak" }.sortedByDescending { it.lastModified() }.take(20).toList() }.getOrDefault(emptyList())
        if (files.isEmpty()) toast("No .fluidbak files in ${D("stRoot").s()}. Copy one there first.")
        else push("choice", "t" to "Restore from a file", "sub" to "Backups in your FluidTV folder, newest first", "opts" to files.map { Triple(it.name, "${fmtSize(it.length())} · ${ago(it.lastModified())}", "shield") },
            "cb" to { v: String -> restoreBytes(files.first { it.name == v }.readBytes()) })
    }
    acts["bkrestorefile"] = { p -> restoreBytes(File(p).readBytes()) }
    acts["bkver"] = { push("bkversions") }
    acts["recov"] = {
        if (hasPin()) push("lock", "to" to pid, "cancel" to true, "msg" to "Enter ${pwName()} to show the key", "after" to { openSec("Encryption"); push("reckey") })
        else push("reckey")
    }
    acts["srvset"] = { push("server") }
    acts["srvconnect"] = { u -> connectServer(u) }
    // Backups after changes, daily or weekly
    var due: kotlinx.coroutines.Job? = null
    changeHooks += { p, k, _ ->
        if (k !in setOf("syncHist", "syncSeq", "syncTs", "bkLast", "bks", "recent", "wrong", "bkChanged", "syncPending", "syncClock", "syncKeys")) {
            d = kotlinx.serialization.json.JsonObject(d + ("bkChanged" to io.github.lin8x.fluidtv.data.js(System.currentTimeMillis())))
            if (D("backup").s() == "Every change" && bkPlaces().any { it["on"].b() }) { due?.cancel(); due = later(120_000) { bkNow() } }
        }
    }
    scope.launch {
        while (true) {
            kotlinx.coroutines.delay(60_000)   // checked every minute, so a missed run is caught up soon after start-up
            if (io.github.lin8x.fluidtv.data.BackupRules.due(D("backup").s(), D("bkLast").l(0), System.currentTimeMillis(), D("bkChanged").l(Long.MAX_VALUE)) && bkPlaces().any { it["on"].b() }) bkNow()
        }
    }
}

/** Registers this TV with a FluidTV server (asks for the server code after the first TV). */
fun Ctl.connectServer(url0: String, code: String? = null) {
    var url = url0.trim().trimEnd('/'); if (!url.startsWith("http")) url = "http://$url"
    if (!Regex(":\\d+$").containsMatchIn(url)) url += ":8686"
    scope.launch {
        val r = withContext(Dispatchers.IO) {
            runCatching {
                val c = URL("$url/api/register").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 6000; c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(js(mapOf("tv" to D("tvId").s(), "name" to D("tvName").s(), "code" to (code ?: ""))).toString().toByteArray()) }
                val st = c.responseCode
                if (st == 403) return@runCatching "code"
                if (st !in 200..299) error("Server said $st")
                io.github.lin8x.fluidtv.data.JSON.parseToJsonElement(c.inputStream.bufferedReader().readText()).obj()["token"].s()
            }
        }
        r.onSuccess { tok ->
            if (tok == "code") push("kb", "t" to "Server code (shown in the server's dashboard and log)", "v" to "", "cb" to { v: String -> connectServer(url, v.trim()) })
            else {
                set("D.server", mapOf("url" to url, "token" to tok, "name" to url.removePrefix("http://")))
                if (bkPlaces().none { it["type"].s() == "Fluid server" }) setBkPlaces(bkPlaces() + js(mapOf("type" to "Fluid server", "name" to "FluidTV server", "on" to 1, "st" to "ok", "last" to 0)).obj())
                toast("Connected to your FluidTV server")
            }
        }.onFailure { toast("Could not reach the server: ${it.message}") }
    }
}

// ---------------------------------------------------------------- layers

@Composable
fun BkPlaces(l: Layer) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val f = l.d["f"] as? String ?: "All"
    val all = ctl.bkPlaces()
    fun match(x: String, b: JsonObject) = x == "All" || (x == "On" && b["on"].b()) || (x == "Off" && !b["on"].b()) || (x == "Failing" && b["on"].b() && b["st"].s() == "fail") || bkCat(b) == x
    val L = all.withIndex().filter { match(f, it.value) }
    val on = all.count { it["on"].b() }; val bad = all.count { it["on"].b() && it["st"].s() == "fail" }
    Box(Modifier.fillMaxSize().background(look.tbg.copy(alpha = .98f))) {
        Row(Modifier.padding(start = 64.u, end = 52.u, top = 34.u), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { T("Backup places", 40, 800); T("${all.size} places · $on on" + (if (bad > 0) " · $bad failing" else "") + " · every backup goes to all that are on", 16, 500, look.tmut) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.u)) {
                Chip("＋ Add a place", "bka", hi = true, def = all.isEmpty()) { ctl.push("bkadd") }
                Chip("Back up now", "bkn") { ctl.bkNow() }
                Chip("Done", "bkx") { ctl.pop() }
            }
        }
        Row(Modifier.padding(start = 64.u, top = 120.u).focusGroup(), horizontalArrangement = Arrangement.spacedBy(8.u)) {
            listOf("All", "On", "Off", "Failing", "Your server", "Network", "Cloud", "On this TV").forEachIndexed { k, x ->
                val n = all.count { match(x, it) }
                if (n > 0 || x == "All") Chip("$x  $n", "bkf$k", cur = x == f) { l.d["f"] = x }
            }
        }
        if (L.isEmpty()) T(if (all.isEmpty()) "No backup places yet. Add your FluidTV server, a NAS, cloud storage or a USB drive." else "Nothing here with this filter.", 18, 500, look.tmut, Modifier.padding(start = 64.u, top = 190.u), lines = 2)
        LazyVerticalGrid(GridCells.Adaptive(400.u), Modifier.padding(top = 180.u), contentPadding = PaddingValues(start = 64.u, end = 52.u, bottom = 80.u),
            horizontalArrangement = Arrangement.spacedBy(16.u), verticalArrangement = Arrangement.spacedBy(16.u)) {
            itemsIndexed(L, key = { _, x -> x.index }) { k, (i, b) ->
                var fo by remember { mutableStateOf(false) }
                Row(Modifier.scale(focusScale(fo, 1.03f)).tv("bkc$i", { ctl.push("bkedit", "i" to i) }, onMenu = { ctl.push("bkmenu", "i" to i) }, def = k == 0, onFocus = { fo = it })
                    .clip(RoundedCornerShape(18.u)).background(if (fo) look.sel else look.card).padding(16.u),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.u)) {
                    val fg = if (fo) look.selfg else look.tfg
                    Glyph(BK_GLYPH[b["type"].s()] ?: "box", Modifier.size(34.u), fg)
                    Column(Modifier.weight(1f)) {
                        T(b["name"].s(), 18, 800, fg); T("${b["type"].s()} · ${bkWhere(ctl, b)}", 14, 500, fg.copy(alpha = .8f))
                        T(if (!b["on"].b()) "Off" else if (b["st"].s() == "fail") "⚠ ${b["err"].s().ifEmpty { "Failed" }}" else if (b["last"].l(0) > 0) "✓ ${ago(b["last"].l())}" else "Not backed up yet",
                            13, 700, if (b["on"].b() && b["st"].s() == "fail") Color(0xFFFF8080) else fg.copy(alpha = .8f))
                    }
                    Toggle(b["on"].b(), fo)
                }
            }
        }
        Hint("OK" to "edit", "Menu" to "on/off, back up, test, copy, remove", "Back" to "done", modifier = Modifier.align(Alignment.BottomStart))
    }
}

@Composable
fun BkAdd() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val desc = mapOf("Fluid server" to "Your own FluidTV server", "Folder on this TV" to "A folder in Files", "USB drive" to "A plugged-in drive", "Nextcloud" to "Your own cloud",
        "S3-compatible" to "B2, Wasabi, MinIO, AWS", "SMB (Windows share)" to "A shared folder on a PC or NAS",
        "Google Drive" to "Sign in on your phone, no Google apps needed", "FTPS" to "FTP with TLS", "FTP" to "Plain FTP, not encrypted in transit")
    CardBox("Add a backup place", "Pick what kind. You can add as many of each as you like.", 860) {
        FlowRowCompat(PORTS.size, 12) { k ->
            val t = PORTS.keys.elementAt(k)
            var fo by remember { mutableStateOf(false) }
            Column(Modifier.scale(focusScale(fo)).tv("bt$k", {
                ctl.pop()
                val n = mapOf("Fluid server" to "FluidTV server", "USB drive" to "USB drive", "Folder on this TV" to "Folder in Files")[t] ?: "New $t"
                ctl.setBkPlaces(ctl.bkPlaces() + js(mapOf("type" to t, "name" to n, "host" to "", "port" to (PORTS[t] ?: 0), "user" to "", "auth" to "Password", "pass" to "",
                    "folder" to when (t) { "Folder on this TV" -> ctl.D("stDir.backups").s(); "USB drive" -> "FluidTV/Backups"; "SMB (Windows share)" -> "share/FluidTV"; "S3-compatible" -> "bucket/fluidtv"; else -> "FluidTV" },
                    "on" to 1, "st" to "ok", "last" to 0)).obj())
                if (ctl.layers.none { it.t == "bkplaces" }) ctl.push("bkplaces", "f" to "All")
                ctl.push("bkedit", "i" to ctl.bkPlaces().lastIndex)
                ctl.toast(if (t == "Fluid server" && ctl.D("server.url").s().isEmpty()) "Connect your server below" else "Added. Fill in the details, then Test connection")
            }, def = k == 0, onFocus = { fo = it }).width(250.u).clip(RoundedCornerShape(16.u)).background(if (fo) look.sel else look.card).padding(14.u)) {
                val fg = if (fo) look.selfg else look.tfg
                Glyph(BK_GLYPH[t] ?: "box", Modifier.size(28.u), fg); T(t, 16, 800, fg); T(desc[t] ?: (PORTS[t]?.let { "Port $it" } ?: ""), 13, 500, fg.copy(alpha = .8f))
            }
        }
    }
}

@Composable
fun BkEdit(l: Layer) {
    val ctl = LocalCtl.current
    val i = l.d["i"] as Int
    val b = ctl.bkPlaces().getOrNull(i) ?: run { ctl.pop(); return }
    val t = b["type"].s(); val net = PORTS[t] != null && t != "Fluid server"
    fun field(f: String, title: String, mask: Boolean = false, num: Boolean = false) = ctl.push("kb", "t" to title, "v" to if (mask) "" else b[f].s(), "mask" to mask, "num" to num, "url" to (f == "host"),
        "cb" to { v: String -> ctl.updateBkPlace(i) { it.put(f, if (num) (v.trim().toIntOrNull() ?: PORTS[t] ?: 0) else v.trim()) } })
    Side(b["name"].s(), "$t · " + if (!b["on"].b()) "off" else if (b["st"].s() == "fail") "last try failed" else "ready") {
        item { SRow("be_on", "Use this place", def = true, right = { f -> Toggle(b["on"].b(), f) }) { ctl.updateBkPlace(i) { it.put("on", if (b["on"].b()) 0 else 1) } } }
        item { SRow("be_name", "Name", right = { T(b["name"].s(), 16, 600) }) { field("name", "Name") } }
        item { SRow("be_type", "Kind", "OK changes it", right = { T(t, 16, 600) }) {
            val ks = PORTS.keys.toList(); val nt = ks[(ks.indexOf(t) + 1) % ks.size]; ctl.updateBkPlace(i) { it.put("type", nt).put("port", PORTS[nt] ?: 0) }
        } }
        if (t == "Google Drive") {
            item { SRow("be_cid", "OAuth client ID", "From Google Cloud Console: an OAuth client of type \"TVs and Limited Input devices\". FluidTV ships no Google client of its own.",
                right = { T(if (b["user"].s().isEmpty()) "Not set" else "Set", 16, 600) }) { field("user", "OAuth client ID") } }
            item { SRow("be_csec", "OAuth client secret", right = { T(if (b["pass"].s().isEmpty()) "Not set" else "Saved", 16, 600) }) { field("pass", "OAuth client secret", mask = true) } }
            item { SRow("be_gsign", if (b["token"].s().isEmpty()) "Sign in with Google" else "Signed in · sign in again", "FluidTV only gets access to the files it creates (drive.file).") {
                if (b["user"].s().isEmpty() || b["pass"].s().isEmpty()) ctl.toast("Add the client ID and secret first") else ctl.push("gsign", "i" to i)
            } }
        }
        if (t == "FTP") item { Note("Plain FTP sends your password unencrypted. The backup file itself is still encrypted unless encryption is Off. Prefer FTPS or SFTP.") }
        if (t == "Fluid server") item { SRow("be_srv", "Server", ctl.D("server.url").s().ifEmpty { "Not connected" }, right = { T("›", 18, 700) }) { ctl.push("server") } }
        if (net) {
            item { SRow("be_host", "Address", right = { T(b["host"].s().ifEmpty { "Not set" }, 16, 600) }) { field("host", "Address (like nas.local or 192.168.1.20)") } }
            item { SRow("be_port", "Port", right = { T("${b["port"].i(0)}" + if (b["port"].i(0) == PORTS[t]) " (default)" else " (custom)", 16, 600) }) { field("port", "Port", num = true) } }
            item { SRow("be_user", if (t == "S3-compatible") "Access key ID" else "Username", right = { T(b["user"].s().ifEmpty { "Not set" }, 16, 600) }) { field("user", if (t == "S3-compatible") "Access key ID" else "Username") } }
            if (t == "SFTP") item { SRow("be_auth", "Sign in with", right = { T(b["auth"].s("Password"), 16, 600) }) { ctl.updateBkPlace(i) { it.put("auth", if (b["auth"].s() == "SSH key") "Password" else "SSH key") } } }
            item { SRow("be_pass", when { t == "S3-compatible" -> "Secret key"; b["auth"].s() == "SSH key" -> "SSH private key"; t == "Nextcloud" -> "App password"; else -> "Password" },
                right = { T(if (b["pass"].s().isNotEmpty()) "Saved" else "Not set", 16, 600) }) { field("pass", if (b["auth"].s() == "SSH key") "Paste the private key (send it from your phone)" else "Password or token", mask = true) } }
        }
        if (t != "Fluid server") item { SRow("be_folder", if (t == "S3-compatible") "Bucket and folder" else if (t == "SMB (Windows share)") "Share and folder" else "Folder", right = { T(b["folder"].s().ifEmpty { "/" }, 16, 600) }) { field("folder", "Folder") } }
        item { SecHead("Actions") }
        item { SRow("be_test", "Test connection") { ctl.bkTest(i) } }
        item { SRow("be_now", "Back up here now") { ctl.bkNow(i) } }
        item { SRow("be_dup", "Make a copy of this place") { ctl.setBkPlaces(ctl.bkPlaces().toMutableList().apply { add(i + 1, b.put("name", b["name"].s() + " copy").put("last", 0)) }); ctl.toast("Made ${b["name"].s()} copy") } }
        item { SRow("be_rm", "Remove this place", danger = true) {
            val old = ctl.bkPlaces(); ctl.setBkPlaces(old.filterIndexed { k, _ -> k != i }); ctl.pop(); ctl.undoable("Removed ${b["name"].s()}") { ctl.setBkPlaces(old) }
        } }
    }
}

@Composable
fun BkMenu(l: Layer) {
    val ctl = LocalCtl.current
    val i = l.d["i"] as Int
    val b = ctl.bkPlaces().getOrNull(i) ?: run { ctl.pop(); return }
    MenuCard(b["name"].s(), b["type"].s(), listOf(
        (if (b["on"].b()) "Turn off" else "Turn on") to { ctl.pop(); ctl.updateBkPlace(i) { it.put("on", if (b["on"].b()) 0 else 1) } },
        "Back up here now" to { ctl.pop(); ctl.bkNow(i) }, "Test connection" to { ctl.pop(); ctl.bkTest(i) },
        "Edit" to { ctl.pop(); ctl.push("bkedit", "i" to i) },
        "Make a copy" to { ctl.pop(); ctl.setBkPlaces(ctl.bkPlaces().toMutableList().apply { add(i + 1, b.put("name", b["name"].s() + " copy").put("last", 0)) }) },
        "Remove" to { ctl.pop(); val old = ctl.bkPlaces(); ctl.setBkPlaces(old.filterIndexed { k, _ -> k != i }); ctl.undoable("Removed ${b["name"].s()}") { ctl.setBkPlaces(old) } },
    ), danger = setOf(5))
}

@Composable
fun BkVersions() {
    val ctl = LocalCtl.current
    val list by produceState<List<Triple<Int, String, Long>>?>(null) {
        value = withContext(Dispatchers.IO) {
            ctl.bkPlaces().withIndex().filter { it.value["on"].b() }.flatMap { (i, b) -> runCatching { Dests.of(ctl, b).list().filter { it.first.endsWith(".fluidbak") }.map { Triple(i, it.first, it.second) } }.getOrDefault(emptyList()) }
                .distinctBy { it.second }.sortedByDescending { it.second }.take(40)
        }
    }
    Side("Restore an earlier version", "From your backup places, newest first", 620) {
        val L = list
        if (L == null) item { Note("Looking in your backup places…") }
        else if (L.isEmpty()) item { Note("No backups found in the places that are on.") }
        else itemsIndexed(L) { k, (i, n, size) ->
            SRow("bv$k", n.removePrefix("fluidtv-").removeSuffix(".fluidbak"), "${ctl.bkPlaces()[i]["name"].s()} · ${fmtSize(size)}", def = k == 0) {
                ctl.scope.launch {
                    val r = withContext(Dispatchers.IO) { runCatching { Dests.of(ctl, ctl.bkPlaces()[i]).get(n) } }
                    r.onSuccess { ctl.restoreBytes(it) }.onFailure { ctl.toast("Could not download it: ${it.message}") }
                }
            }
        }
    }
}

@Composable
fun RecKey() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val words = remember(ctl.refocus) { Keys.words(ctl.ctx) }
    CardBox("Your recovery key", "Unlocks your backups if you forget your PIN. Write it down or scan it, and keep it somewhere safe. FluidTV never sends it anywhere.", 980) {
        Row(Modifier.padding(horizontal = 16.u), horizontalArrangement = Arrangement.spacedBy(24.u)) {
            Column(Modifier.width(620.u)) {
                words.chunked(4).forEachIndexed { r, row ->
                    Row { row.forEachIndexed { c, w -> Row(Modifier.width(155.u).padding(vertical = 3.u)) { T("${r * 4 + c + 1}", 12, 600, look.tmut, Modifier.width(26.u)); T(w, 17, 700) } } }
                }
            }
            Qr(words.joinToString(" "), 220)
        }
        Spacer(Modifier.height(14.u))
        Row(Modifier.padding(horizontal = 16.u), horizontalArrangement = Arrangement.spacedBy(10.u)) {
            Btn("Done", "rk1", def = true) { ctl.pop() }
            Btn("Make a new key", "rk2") {
                ctl.push("choice", "t" to "Make a new key?", "sub" to "Old backups keep needing the old key. Your other TVs must be added again from Settings › TVs and sync.",
                    "opts" to listOf(Triple("Make a new key", "The old one stops working for new backups", "key"), Triple("Cancel", "", "undo")), "cb" to { v: String ->
                        if (v == "Make a new key") { Keys.set(ctl.ctx, io.github.lin8x.fluidtv.data.Crypto.random(32)); if (ctl.hasPin()) ctl.toast("New key made. Set your ${ctl.pwName()} again to protect it with your PIN.") else ctl.toast("A new key was made. The old one stops working for new backups."); ctl.refocus++ }
                    })
            }
        }
    }
}

@Composable
fun ServerCard() {
    val ctl = LocalCtl.current
    val url = ctl.D("server.url").s()
    CardBox("Your FluidTV server", if (url.isEmpty()) "The Docker companion server on your network: backups, sync between TVs, sharing files with your PC." else "Connected to $url", 640) {
        SRow("sv0", "Find it on my network", "Looks for a FluidTV server with mDNS, then fluidtv.local", def = true) {
            ctl.toast("Looking…"); ctl.scope.launch { val f = ServerFinder.find(ctl.ctx); if (f == null) ctl.toast("No FluidTV server found. Type its address instead.") else { ctl.pop(); ctl.connectServer(f) } }
        }
        SRow("sv1", "Type its address", "Like 192.168.1.5:8686") { ctl.push("kb", "t" to "Server address", "v" to "http://", "url" to true, "cb" to { v: String -> ctl.pop(); ctl.connectServer(v) }) }
        if (url.isNotEmpty()) SRow("sv2", "Disconnect", danger = true) { ctl.pop(); ctl.set("D.server", mapOf("url" to "", "token" to "", "name" to "")); ctl.toast("Disconnected") }
    }
}

/** Google device sign-in: open the URL on another device and type the code. */
@Composable
fun GoogleSignIn(l: Layer) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val i = l.d["i"] as Int
    val b = ctl.bkPlaces().getOrNull(i) ?: run { ctl.pop(); return }
    var info by remember { mutableStateOf<List<String>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val r = withContext(Dispatchers.IO) { runCatching { io.github.lin8x.fluidtv.feature.Drive.start(b["user"].s()) } }
        r.onFailure { err = it.message }.onSuccess { inf ->
            info = inf
            val every = (inf[3].toLongOrNull() ?: 5) * 1000
            repeat(180) {
                kotlinx.coroutines.delay(every)
                val tok = withContext(Dispatchers.IO) { runCatching { io.github.lin8x.fluidtv.feature.Drive.poll(b["user"].s(), b["pass"].s(), inf[2]) } }
                tok.onFailure { err = it.message; return@LaunchedEffect }
                tok.getOrNull()?.let { t -> ctl.updateBkPlace(i) { it.put("token", t).put("st", "ok") }; ctl.pop(); ctl.toast("Signed in to Google Drive"); return@LaunchedEffect }
            }
        }
    }
    CardBox("Sign in with Google", "On your phone or computer, open the address and type the code. FluidTV never sees your Google password.", 820) {
        val inf = info
        Row(Modifier.padding(horizontal = 16.u), horizontalArrangement = Arrangement.spacedBy(24.u)) {
            if (inf != null) Qr(inf[0], 200)
            Column {
                T(inf?.get(0) ?: err ?: "Asking Google for a code…", 22, 800, if (err != null) look.tmut else look.tfg, lines = 2)
                if (inf != null) T(inf[1], 44, 800, look.acc)
                if (inf != null) T("Waiting for you to confirm…", 15, 500, look.tmut)
            }
        }
        Box(Modifier.padding(16.u)) { Btn("Cancel", "gsx", def = true) { ctl.pop() } }
    }
}
