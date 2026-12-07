package io.github.lin8x.fluidtv.ui

import androidx.compose.foundation.background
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.js
import io.github.lin8x.fluidtv.data.l
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.data.strs
import io.github.lin8x.fluidtv.feature.Remote
import io.github.lin8x.fluidtv.feature.Sync
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray

fun Ctl.tvCount(): Int = Sync.tvs.size.coerceAtLeast(1)

fun Ctl.installSyncActs() {
    acts["tvs"] = { push("tvs") }
    acts["tvadd"] = { push("tvadd") }
    acts["synchow"] = { push("synchow") }
    acts["synchist"] = { push("synchist") }
    acts["syncnow"] = { scope.launch { runCatching { Sync.now(this@installSyncActs); Sync.refreshTvs(this@installSyncActs) }.onFailure { toast("Could not sync: ${it.message}") } } }
    acts["join"] = {
        push("kb", "t" to "Type the 6 words shown on your other TV (Settings › TVs and sync › Add another TV)", "v" to "", "cb" to { w: String ->
            if (w.isNotBlank()) scope.launch {
                runCatching { Sync.join(this@installSyncActs, w) }.onSuccess { clearL(); toast("Joined your TVs and copied your profiles, apps and layout. This TV keeps its own network.") }
                    .onFailure { toast("Could not join: ${it.message}. The words work for 10 minutes and need your FluidTV server.") }
            }
        })
    }
    Sync.install(this)
    scope.launch { runCatching { Sync.refreshTvs(this@installSyncActs) } }
}

@Composable
fun TvsScreen() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    LaunchedEffect(Unit) { runCatching { Sync.refreshTvs(ctl) } }
    val now = System.currentTimeMillis()
    Box(Modifier.fillMaxSize().background(look.tbg.copy(alpha = .98f))) {
        Row(Modifier.padding(start = 64.u, end = 52.u, top = 34.u), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("Your TVs", 40, 800)
                T("${ctl.tvCount()} TV${if (ctl.tvCount() == 1) "" else "s"} · " + when (ctl.D("syncMode").s()) { "Off" -> "sync is off"; "Everything" -> "everything is shared"; else -> "some things are shared" } +
                    if (ctl.D("server.url").s().isEmpty()) " · connect your FluidTV server to see your other TVs" else "", 16, 500, look.tmut)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.u)) {
                Chip("＋ Add a TV", "tva", hi = true) { ctl.push("tvadd") }
                Chip("Sync now", "tvn") { ctl.acts["syncnow"]?.invoke("") }
                Chip("Done", "tvx") { ctl.pop() }
            }
        }
        LazyVerticalGrid(GridCells.Adaptive(400.u), Modifier.padding(top = 140.u), contentPadding = PaddingValues(start = 64.u, end = 52.u, bottom = 80.u),
            horizontalArrangement = Arrangement.spacedBy(16.u), verticalArrangement = Arrangement.spacedBy(16.u)) {
            itemsIndexed(Sync.tvs.toList(), key = { _, t -> t.id }) { k, t ->
                var fo by remember { mutableStateOf(false) }
                val off = !t.me && now - t.last > 10 * 60_000
                Row(Modifier.scale(focusScale(fo, 1.03f)).tv("tv${t.id}", { ctl.push("tvinfo", "id" to t.id) }, def = k == 0, onFocus = { fo = it })
                    .clip(RoundedCornerShape(18.u)).background(if (fo) look.sel else look.card).padding(16.u), horizontalArrangement = Arrangement.spacedBy(14.u), verticalAlignment = Alignment.CenterVertically) {
                    val fg = if (fo) look.selfg else look.tfg
                    Glyph("remote", Modifier.size(34.u), fg)
                    Column {
                        T(t.name + if (t.me) "  · This TV" else "", 18, 800, fg); T("${t.model} · FluidTV ${t.version}", 14, 500, fg.copy(alpha = .8f))
                        T(if (t.me) (if (Sync.lastSync > 0) "✓ Synced ${ago(Sync.lastSync).lowercase()}" else "Not synced yet") else if (off) "Offline · last seen ${ago(t.last).lowercase()}" else "✓ In sync · ${ago(t.last).lowercase()}", 13, 700, fg.copy(alpha = .85f))
                    }
                }
            }
        }
        Hint("OK" to "details", "Back" to "done", modifier = Modifier.align(Alignment.BottomStart))
    }
}

@Composable
fun TvInfo(l: Layer) {
    val ctl = LocalCtl.current
    val t = Sync.tvs.firstOrNull { it.id == l.d["id"] } ?: run { ctl.pop(); return }
    val own = if (t.me) ctl.D("tvOwn").strs() else t.own
    Side(t.name, "${t.model} · FluidTV ${t.version}") {
        item { SecHead("Only on this TV") }
        item { Note("These stay on ${t.name} and are never sent to your other TVs.") }
        itemsIndexed(own) { k, x ->
            SRow("to$k", x, def = k == 0, right = { T(if (t.me && x !in listOf("Network", "Display and sound")) "Remove" else "", 15, 600) }) {
                if (t.me && x !in listOf("Network", "Display and sound")) { ctl.set("D.tvOwn", own - x); ctl.set("D.tvOwnKeys", ownKeys(own - x)); ctl.toast("$x now syncs with your other TVs") }
            }
        }
        if (t.me) item { SRow("addown", "＋ Keep something else only on this TV") {
            ctl.push("choice", "t" to "Keep only on ${t.name}", "sub" to "Pick something this TV keeps for itself",
                "opts" to listOf(Triple("Favourites", "Its own Favourites row", "star"), Triple("Wallpaper", "Its own background", "image"), Triple("Widgets", "Its own widgets", "layers"), Triple("Screensaver", "Its own screensaver", "moon"))
                    .filter { it.first !in own }, "cb" to { v: String -> ctl.set("D.tvOwn", own + v); ctl.set("D.tvOwnKeys", ownKeys(own + v)) })
        } }
        item { SecHead("Actions") }
        if (t.me) item { SRow("rn", "Name", right = { T(t.name, 16, 600) }) {
            ctl.push("kb", "t" to "Name this TV", "v" to t.name, "cb" to { v: String -> if (v.isNotBlank()) { ctl.set("D.tvName", v.trim()); ctl.acts["syncnow"]?.invoke("") } })
        } }
        item { SRow("sn", "Sync now") { ctl.acts["syncnow"]?.invoke("") } }
        if (t.me) item { SRow("cp", "Make all TVs match this one", "Sends this TV's whole setup as changes. Their own things above stay.") { ctl.pushEverything(); ctl.toast("All TVs will match ${t.name}. Undo in Sync history.") } }
        if (!t.me) item { SRow("rm", "Remove from your TVs", "It stops syncing right away. For a fresh key, use Make a new key in Encryption and add your other TVs again.", danger = true) {
            ctl.scope.launch { runCatching { Sync.removeTv(ctl, t.id) }.onSuccess { ctl.pop(); Sync.tvs.removeAll { it.id == t.id }; ctl.toast("${t.name} removed from your TVs") }.onFailure { ctl.toast("Could not remove: ${it.message}") } }
        } }
    }
}

/** Settings paths a TV keeps for itself (Favourites, Wallpaper...). Profile keys are filtered by prefix. */
private fun ownKeys(own: List<String>): List<String> = own.flatMap { when (it) { "Favourites" -> listOf("pins"); "Wallpaper" -> listOf("bg"); "Widgets" -> listOf("wd", "wOrder"); "Screensaver" -> listOf("ss", "saver"); else -> emptyList() } }

/** Re-sends every setting of every profile as a change, so the other TVs copy this one. */
fun Ctl.pushEverything() {
    profiles.toList().forEach { p -> p.s.forEach { (k, v) -> if (k !in setOf("seeded", "known")) changeHooks.forEach { h -> h(p.id, k, v) } } }
    d.forEach { (k, v) -> changeHooks.forEach { h -> h("D", k, v) } }
    acts["syncnow"]?.invoke("")
}

@Composable
fun TvAdd() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    var words by remember { mutableStateOf<String?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        if (ctl.D("server.url").s().isEmpty()) err = "Adding a TV goes through your FluidTV server. Connect it in Backup and server first."
        else runCatching { Sync.invite(ctl) }.onSuccess { words = it }.onFailure { err = "Could not reach your server: ${it.message}" }
    }
    CardBox("Add another TV", "On the new TV, install FluidTV and pick Copy from my other TV on the first screen. Then type these six words on it.", 860) {
        Row(Modifier.padding(horizontal = 16.u), horizontalArrangement = Arrangement.spacedBy(24.u)) {
            words?.let { Qr(it, 200) }
            Column {
                T(words?.replace(" ", " · ") ?: err ?: "Making a code…", 26, 800, if (err != null) look.tmut else look.acc, lines = 3)
                Spacer(Modifier.height(10.u))
                listOf("The new TV joins your sync group", "It copies profiles, apps, layout and look from here", "It keeps its own network and storage", "From then on, changes go both ways")
                    .forEachIndexed { k, s -> T("${k + 1}. $s", 15, 500, look.tmut) }
                T("The words work for 10 minutes and only once.", 14, 600, look.tmut, Modifier.padding(top = 8.u))
            }
        }
        Box(Modifier.padding(16.u)) { Btn("Done", "tvok", def = true) { ctl.pop() } }
    }
}

@Composable
fun SyncHow() {
    CardBox("How sync works", null, 900) {
        listOf(
            Triple("lock", "One key, only on your TVs", "Each change is encrypted on the TV before it leaves. Your server or backup place only stores locked files."),
            Triple("layers", "Small changes, not whole backups", "Each TV writes its own list of changes, like \"moved YouTube first\". TVs never overwrite each other's files."),
            Triple("bolt", "Fast with a server, fine without", "About three seconds through your server. Every 2 minutes through a backup place. An offline TV catches up when it is back."),
            Triple("undo", "No lost changes", "Changes to different things merge. If two TVs change the same thing, the newest wins and the other stays in Sync history."),
        ).forEach { (g, t, s) ->
            Row(Modifier.padding(horizontal = 16.u, vertical = 8.u), horizontalArrangement = Arrangement.spacedBy(16.u)) {
                Glyph(g, Modifier.size(30.u)); Column { T(t, 18, 800); T(s, 15, 500, LocalLook.current.tmut, lines = 3) }
            }
        }
    }
}

@Composable
fun SyncHist() {
    val ctl = LocalCtl.current
    val h = (ctl.D("syncHist") as? JsonArray).orEmpty().map { it.obj() }
    Side("Sync history", "Changes from all your TVs, newest first", 620) {
        if (h.isEmpty()) item { Note("Nothing yet. Changes show up here as they sync.") }
        itemsIndexed(h.take(60)) { k, e ->
            val who = if (e["local"].b()) "This TV" else Sync.tvs.firstOrNull { it.id == e["tv"].s() }?.name ?: "Another TV"
            SRow("sh$k", describe(ctl, e), "$who · ${ago(e["ts"].l()).lowercase()}", def = k == 0, right = { T("Undo", 15, 600) }) { Sync.undo(ctl, k) }
        }
    }
}

private fun describe(ctl: Ctl, e: kotlinx.serialization.json.JsonObject): String {
    val k = e["k"].s().replace('\u0000', '.'); val p = e["p"].s()
    val who = if (p == "D" || p == "P") "" else ctl.profiles.firstOrNull { it.id == p }?.n?.let { "$it: " } ?: ""
    val label = SettingsModel.SECS.asSequence().flatMap { s -> runCatching { s.rows(ctl) }.getOrDefault(emptyList()).asSequence() }
        .firstOrNull { r -> (r as? Cy)?.k?.removePrefix("D.") == k || (r as? Tg)?.k?.removePrefix("D.") == k || (r as? Sl)?.k?.removePrefix("D.") == k }?.l
    return who + (label ?: when { k.startsWith("cats") -> "Changed categories"; k.startsWith("pins") -> "Changed favourites"; k.startsWith("ov") -> "Edited an app's icon or name"; k == "hidden" -> "Hid or showed an app"; else -> k }) +
        (e["v"]?.let { v -> if (v is kotlinx.serialization.json.JsonPrimitive && v.content.length < 24) " → ${v.content}" else "" } ?: "")
}

// ---------------------------------------------------------------- phone

@Composable
fun PhoneScreen() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    LaunchedEffect(Unit) { Remote.start(ctl) }
    val minute = io.github.lin8x.fluidtv.FluidApp.app.live.minute
    val url = androidx.compose.runtime.remember(minute, Remote.code, Remote.running) { Remote.url(ctl) }
    val base = androidx.compose.runtime.remember(minute, Remote.running) { Remote.base(ctl) }
    val phones = (ctl.D("phones") as? JsonArray).orEmpty().map { it.obj() }
    Box(Modifier.fillMaxSize()) {
        Header("Phone", "Pair a phone to control the TV and send things to it. No account and no app needed.")
        Box(Modifier.align(Alignment.TopEnd).padding(top = 30.u, end = 52.u)) { TopWidgets() }
        Row(Modifier.padding(start = 64.u, top = 130.u, end = 52.u), horizontalArrangement = Arrangement.spacedBy(40.u)) {
            Column(Modifier.width(320.u)) {
                if (url != null) {
                    Qr(url, 280)
                    T(base ?: "", 28, 800, look.acc, Modifier.padding(top = 14.u), lines = 2)
                    T("Pairing code ${Remote.code}", 20, 700, modifier = Modifier.padding(top = 4.u))
                    T("Scan with your phone's camera, or type this address in your phone's browser and enter the code. Your phone must be on the same Wi-Fi as the TV.", 15, 500, look.tmut, Modifier.padding(top = 10.u), lines = 5)
                } else T("This TV is not on a network right now.", 18, 600)
            }
            androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f)) {
                if (phones.isEmpty()) item { Note("No phones paired yet.") }
                itemsIndexed(phones) { k, p ->
                    SRow("pp$k", p["n"].s(), "Paired · last used ${ago(p["last"].l()).lowercase()}", glyph = "phone", def = k == 0, right = { T("Remove", 15, 600) }) {
                        ctl.set("D.phones", phones.filterIndexed { j, _ -> j != k }); ctl.toast("${p["n"].s()} removed")
                    }
                }
                listOf("remote" to "Use as a remote", "kb" to "Type with your phone keyboard", "send" to "Send photos, videos and links to the TV", "find" to "Find my remote (plays a sound)").forEachIndexed { j, (k, l) ->
                    item { SRow("ph$j", l, def = phones.isEmpty() && j == 0, right = { f -> Toggle(ctl.D("ph.$k").b(), f) }) { ctl.set("D.ph.$k", if (ctl.D("ph.$k").b()) 0 else 1) } }
                }
                item { SRow("phadd", "Pair another phone", "Shows a new code. Up to 5 phones.") { Remote.newCode() } }
                item { Note("Inside FluidTV the phone works like the remote. In other apps Android only lets FluidTV press Back and Home. Mirroring phone notifications would need a FluidTV phone app, which does not exist yet.") }
            }
        }
    }
}

