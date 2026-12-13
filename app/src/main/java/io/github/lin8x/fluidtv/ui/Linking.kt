package io.github.lin8x.fluidtv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import io.github.lin8x.fluidtv.FluidApp
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.feature.Link
import io.github.lin8x.fluidtv.feature.ServerFinder
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/* Devices and linking (mockup v7.4): linked devices, linking, the server how-to, Steam Link, this TV. */

/** This TV's address on the home network, or "". */
fun tvIp(): String = runCatching { FluidApp.app.live.connection().third.split('|').firstOrNull().orEmpty() }.getOrDefault("")

const val STEAM_LINK = "com.valvesoftware.steamlink"
const val MOONLIGHT = "com.limelight"

/** What the Devices and linking screens show: the server's linked devices, refreshed when opened. */
object LinkUi {
    val devices = mutableStateListOf<JsonObject>()
    var err by mutableStateOf<String?>(null)
    /** The server and every other linked device (not this TV). */
    fun count(ctl: Ctl): Int = (if (ctl.D("server.url").s().isNotEmpty()) 1 else 0) +
        devices.count { it["id"]?.jsonPrimitive?.content != ctl.D("tvId").s() } + (if (ctl.D("pc.mac").s().isNotEmpty()) 1 else 0)
    suspend fun refresh(ctl: Ctl) {
        if (ctl.D("server.url").s().isEmpty()) { devices.clear(); err = null; return }
        runCatching { Link.devices(ctl) }.onSuccess { devices.clear(); devices.addAll(it); err = null }.onFailure { err = it.message }
    }
}

/** Puts Steam Link in Favourites (or takes it out). Opening it wakes the PC first when that's on. */
fun steamTile(ctl: Ctl, on: Boolean) {
    val it = ctl.items.values.firstOrNull { it.pkg == STEAM_LINK }
    if (it == null) { if (on) ctl.toast("Install Steam Link first (Set up Steam Link shows how)"); return }
    val pins = ctl.list("pins")
    ctl.set("pins", kotlinx.serialization.json.JsonArray((if (on) (pins - it.id) + it.id else pins - it.id).map { io.github.lin8x.fluidtv.data.js(it) }))
}

private fun seenAgo(ms: Long): String {
    if (ms <= 0) return "never"
    val s = (System.currentTimeMillis() - ms) / 1000
    return when { s < 60 -> "Now"; s < 3600 -> "${s / 60} min ago"; s < 86400 -> "${s / 3600} h ago"; else -> "${s / 86400} days ago" }
}

private fun kindLabel(k: String) = when (k) { "phone" -> "Phone"; "pc" -> "PC"; "server" -> "FluidTV server"; "gaming" -> "Gaming PC"; else -> "TV" }
private fun kindGlyph(k: String) = when (k) { "phone" -> "phone"; "pc", "gaming" -> "pad"; "server" -> "layers"; else -> "play" }

/** One card's worth: what kind of device, where, and how it's doing. */
data class DevCard(val id: String, val name: String, val kind: String, val address: String, val status: String, val ok: Boolean)

private fun cards(ctl: Ctl): List<DevCard> = buildList {
    val srv = ctl.D("server.url").s()
    if (srv.isNotEmpty()) add(DevCard("server", ctl.D("server.name").s().ifEmpty { "FluidTV server" }, "server", srv.substringAfter("://"),
        if (LinkUi.err == null) "✓ Connected · LAN · Now" else "Offline · changes are queued", LinkUi.err == null))
    val me = ctl.D("tvId").s()
    LinkUi.devices.forEach { d ->
        val id = d["id"]?.jsonPrimitive?.content ?: return@forEach
        if (id == me) return@forEach
        val last = d["last"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
        val on = System.currentTimeMillis() - last < 120_000
        add(DevCard(id, ctl.D("devNames").obj()[id].s().ifEmpty { d["name"]?.jsonPrimitive?.content ?: "Device" }, d["kind"]?.jsonPrimitive?.content ?: "tv",
            "through your server", if (on) "✓ Connected · Now" else "Offline · last seen ${seenAgo(last).lowercase()} · changes are queued", on))
    }
    if (ctl.D("pc.mac").s().isNotEmpty()) {
        val awake = runCatching { io.github.lin8x.fluidtv.feature.Wol.online(ctl.D("pc.ip").s()) }.getOrDefault(false)
        add(DevCard("gaming", ctl.D("pc.name").s().ifEmpty { "Gaming PC" }, "gaming", ctl.D("pc.ip").s(),
            if (awake) "✓ Connected · LAN · Now" else "☾ Asleep · wakes when you open Steam", awake))
    }
}

// ---------------------------------------------------------------- Linked devices

@Composable
fun DevicesScreen() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    LaunchedEffect(Unit) { LinkUi.refresh(ctl) }
    var all by remember { mutableStateOf(emptyList<DevCard>()) }
    LaunchedEffect(LinkUi.devices.size, LinkUi.err) { all = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { cards(ctl) } }
    Box(Modifier.fillMaxSize().background(look.tbg)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 64.u, vertical = 44.u)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T("Linked devices", 40, 800)
                    T("Each one has its own key. They reconnect by themselves.", 17, 500, look.tmut)
                }
                Btn("+ Link a device", "dv_add", def = all.isEmpty()) { ctl.push("link") }
                Spacer(Modifier.width(12.u))
                Btn("Done", "dv_done") { ctl.pop() }
            }
            Spacer(Modifier.height(26.u))
            if (all.isEmpty()) T(if (ctl.D("server.url").s().isEmpty()) "Nothing linked yet. Link your FluidTV server first: your phone and PCs link through it." else "Only this TV so far.", 18, 500, look.tmut)
            all.chunked(3).forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.u), modifier = Modifier.padding(bottom = 20.u)) {
                    row.forEachIndexed { k, c -> DeviceCard(c, def = r == 0 && k == 0) { ctl.push("devpanel", "c" to c) } }
                }
            }
        }
    }
}

@Composable
private fun DeviceCard(c: DevCard, def: Boolean, onClick: () -> Unit) {
    val look = LocalLook.current
    var f by remember { mutableStateOf(false) }
    Column(Modifier.width(370.u).tv("dv_${c.id}", onClick, def = def, onFocus = { f = it }).clip(RoundedCornerShape(20.u))
        .background(if (f) look.sel else look.card).padding(20.u)) {
        val fg = if (f) look.selfg else look.tfg
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.u)) {
            Box(Modifier.size(52.u).clip(RoundedCornerShape(14.u)).background(if (f) fg.copy(alpha = .15f) else look.card2), contentAlignment = Alignment.Center) {
                Glyph(kindGlyph(c.kind), Modifier.size(28.u), fg)
            }
            Column { T(c.name, 19, 800, fg); T(kindLabel(c.kind) + " · " + c.address, 14, 500, fg.copy(alpha = .75f)) }
        }
        Spacer(Modifier.height(12.u))
        T(c.status, 15, 700, if (f) fg else if (c.ok) Color(0xFF5FD38D) else look.tmut, lines = 2)
    }
}

/** A device's side panel: Test connection (live), Wake (gaming PC), Name, Details, Remove. */
@Composable
fun DevicePanel(l: Layer) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val c = l.d["c"] as DevCard
    val steps = remember { mutableStateListOf<Link.Step>() }
    var testing by remember { mutableStateOf(false) }
    Side(c.name, kindLabel(c.kind) + " · " + c.address) {
        item { T(c.status, 16, 700, if (c.ok) Color(0xFF5FD38D) else look.tmut, Modifier.padding(start = 16.u, bottom = 8.u)) }
        item {
            SRow("dp_test", "Test connection", if (c.kind == "gaming") "Checks the PC answers on your network." else "Checks every step from this TV to it.", def = true) {
                if (testing) return@SRow
                testing = true; steps.clear()
                ctl.scope.launch {
                    if (c.kind == "gaming") {
                        val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { io.github.lin8x.fluidtv.feature.Wol.online(ctl.D("pc.ip").s()) }
                        steps += Link.Step("Found on your network", ok, if (ok) c.address else "Asleep or off: Wake it now")
                    } else Link.test(ctl).forEach { s -> steps += s; kotlinx.coroutines.delay(250) } // shown one by one, as they finish
                    testing = false
                }
            }
        }
        if (steps.isNotEmpty() || testing) item {
            Column(Modifier.padding(start = 16.u, end = 16.u, bottom = 8.u), verticalArrangement = Arrangement.spacedBy(6.u)) {
                steps.forEach { s ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.u)) {
                        T(if (s.ok) "✓" else "✗", 17, 800, if (s.ok) Color(0xFF5FD38D) else Color(0xFFFF6B6B))
                        Column { T(s.label, 16, 600); if (s.detail.isNotEmpty()) T(s.detail, 13, 500, look.tmut, lines = 2) }
                    }
                }
                if (testing) T("Checking…", 15, 600, look.tmut)
            }
        }
        if (c.kind == "gaming") item { SRow("dp_wake", "Wake it now", "Sends Wake-on-LAN to your PC.") { wakePc(ctl) } }
        if (c.kind != "server") item {
            SRow("dp_name", "Name", right = { T(c.name, 16, 600) }) {
                ctl.push("kb", "t" to "Name", "v" to c.name, "cb" to { x: String ->
                    if (c.kind == "gaming") ctl.set("D.pc.name", x.trim()) else ctl.set("D.devNames", JsonObject(ctl.D("devNames").obj() + (c.id to io.github.lin8x.fluidtv.data.js(x.trim()))))
                    ctl.toast("Renamed")
                })
            }
        }
        item { SecHead("Details") }
        item { SRow("dp_addr", "Address", right = { T(c.address, 15, 500) }) }
        item { SRow("dp_conn", "Connection", right = { T(if (c.kind == "gaming") "LAN · Wake-on-LAN" else "LAN · reconnects by itself", 15, 500) }) }
        if (c.kind == "server" && ctl.D("server.fp").s().isNotEmpty()) item {
            SRow("dp_fp", "Certificate", "SHA-256 fingerprint: compare it with fluidtv-server status.") { }
            T(ctl.D("server.fp").s().chunked(4).joinToString(" "), 14, 600, look.tmut, Modifier.padding(start = 16.u, end = 16.u, bottom = 8.u), lines = 4)
        }
        item {
            SRow("dp_rm", "Remove this device", "It stops connecting right away and its key no longer works.", danger = true) {
                ctl.pop(); ctl.pop()
                // Removed for real after 5 seconds, so Undo is a true undo.
                var undone = false
                ctl.undoable("Removed ${c.name}") { undone = true; ctl.toast("Kept ${c.name}") }
                ctl.scope.launch {
                    kotlinx.coroutines.delay(5_500)
                    if (undone) return@launch
                    when (c.kind) {
                        "server" -> { listOf("url", "token", "fp", "name").forEach { k -> ctl.set("D.server.$k", "") }; LinkUi.devices.clear() }
                        "gaming" -> listOf("mac", "ip", "name").forEach { k -> ctl.set("D.pc.$k", "") }
                        else -> runCatching { Link.remove(ctl, c.id) }.onFailure { ctl.toast("Couldn't remove it: ${it.message}") }
                    }
                    LinkUi.refresh(ctl)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Link a device

/** Link a device: Find nearby / Show QR code / Type it in, then Check the code. */
@Composable
fun LinkDialog(l: Layer) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    var tab by remember { mutableStateOf((l.d["tab"] as? Int) ?: 0) }
    val tabs = listOf("Find nearby", "Show QR code", "Type it in")
    CardBox("Link a device", null, 1000) {
        Row(Modifier.padding(horizontal = 16.u), horizontalArrangement = Arrangement.spacedBy(10.u)) {
            tabs.forEachIndexed { i, t -> Chip(t, "lk_t$i", cur = tab == i, def = tab == i) { tab = i } }
        }
        Spacer(Modifier.height(16.u))
        Box(Modifier.padding(horizontal = 16.u).fillMaxWidth().height(430.u)) {
            when (tab) {
                0 -> FindNearby()
                1 -> ShowQr()
                else -> TypeItIn()
            }
        }
    }
}

@Composable
private fun FindNearby() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val found = remember { mutableStateListOf<ServerFinder.Found>() }
    var scanning by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        ServerFinder.scan(ctl.ctx) { f -> ctl.scope.launch { if (found.none { it.address == f.address }) found += f } }
        scanning = false
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.u)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.u)) {
            Box(Modifier.size(10.u).clip(CircleShape).background(if (scanning) look.acc else look.tmut))
            T(if (scanning) "Looking for FluidTV servers and devices on your network…" else "Done looking. ${found.size} found.", 16, 600, look.tmut)
        }
        found.forEachIndexed { i, f ->
            SRow("lk_f$i", f.name, def = i == 0, glyph = kindGlyph(f.kind), right = { foc -> T(kindLabel(f.kind) + " · " + f.address.substringAfter("://"), 14, 500, if (foc) look.selfg else look.tmut); Spacer(Modifier.width(12.u)); T("Connect", 15, 800) }) {
                askCode(ctl, f.address, f.fp, f.name)
            }
        }
        if (!scanning && found.isEmpty()) T("Nothing found. Some routers block discovery between devices: use Type it in with the address from fluidtv-server status.", 15, 500, look.tmut, lines = 3)
        Spacer(Modifier.height(6.u))
        T("Routers with \"client isolation\" or a guest network can hide devices from each other. Type it in always works.", 13, 500, look.tmut, lines = 2)
    }
}

/** The pairing code comes from the server's log or fluidtv-server pair; then Check the code. */
fun askCode(ctl: Ctl, address: String, fp: String, name: String) {
    ctl.push("kb", "t" to "Pairing code (from the server's log or fluidtv-server pair)", "v" to "", "num" to true, "max" to 6, "cb" to { code: String ->
        checkCode(ctl, address, code, fp, name)
    })
}

/** Gets the certificate it'll be pinning, then shows the match code to compare. */
fun checkCode(ctl: Ctl, address: String, code: String, fp0: String, name: String) {
    ctl.scope.launch {
        val base = address.trim().let { if ("://" in it) it else "https://$it" }
        val fp = fp0.ifEmpty { if (base.startsWith("https")) Link.peek(base).orEmpty() else "" }
        ctl.push("lkcheck", "addr" to base, "code" to code, "fp" to fp, "name" to name)
    }
}

@Composable
fun CheckCode(l: Layer) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val fp = l.d["fp"] as String; val code = l.d["code"] as String; val name = (l.d["name"] as String).ifEmpty { "FluidTV server" }
    var busy by remember { mutableStateOf(false) }
    CardBox("Check the code", if (fp.isEmpty()) "This server doesn't use TLS (it's behind a proxy or from before 0.2.4), so there's no code to compare." else "Is the same code on the other screen (the server's log, fluidtv-server pair, or the other device)?", 640) {
        if (fp.isNotEmpty()) {
            T(Link.matchCode(fp, code).chunked(3).joinToString(" "), 64, 800, look.acc, Modifier.padding(horizontal = 16.u, vertical = 10.u))
            T("Certificate " + Link.shortFp(fp), 14, 600, look.tmut, Modifier.padding(horizontal = 16.u))
        }
        Spacer(Modifier.height(16.u))
        Row(Modifier.padding(horizontal = 16.u), horizontalArrangement = Arrangement.spacedBy(12.u)) {
            Btn(if (busy) "Linking…" else "They match", "lc_ok", def = true, pri = true) {
                if (busy) return@Btn
                busy = true
                ctl.scope.launch {
                    runCatching { Link.claim(ctl, l.d["addr"] as String, code, fp) }
                        .onSuccess { closeLinking(ctl); ctl.toast("Linked ${it.name}. It reconnects by itself from now on."); LinkUi.refresh(ctl) }
                        .onFailure { busy = false; ctl.toast(it.message ?: "Couldn't link") }
                }
            }
            Btn("Not this one", "lc_no") { ctl.pop(); ctl.toast("Not linked. Check you picked the right server.") }
        }
    }
}

@Composable
private fun ShowQr() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    var inv by remember { mutableStateOf<Link.Invite?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        if (ctl.D("server.url").s().isEmpty()) err = "Link your FluidTV server first (Find nearby or Type it in). Then phones and PCs link by scanning this."
        else runCatching { Link.invite(ctl) }.onSuccess { inv = it }.onFailure { err = it.message }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(30.u), verticalAlignment = Alignment.CenterVertically) {
        val i = inv
        if (i != null) Qr("fluidtv://pair?v=1&" + i.addresses.joinToString("&") { "a=" + java.net.URLEncoder.encode(it, "UTF-8") } +
            "&c=${i.code}&f=${i.fp}&s=${i.secret}&n=" + java.net.URLEncoder.encode(i.name, "UTF-8"), 300)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.u)) {
            if (i == null) T(err ?: "Making a code…", 17, 500, look.tmut, lines = 4)
            else {
                T("Scan this with the phone or PC you want to link.", 18, 700, lines = 2)
                T("Address", 14, 700, look.tmut); T(i.addresses.firstOrNull().orEmpty(), 18, 600)
                T("One-time code", 14, 700, look.tmut); T(i.code.chunked(3).joinToString(" "), 34, 800, look.acc)
                T("Works for 10 minutes, once.", 15, 500, look.tmut)
            }
        }
    }
    LaunchedEffect(inv) { if (inv != null) ctl.refocus++ }
}

@Composable
private fun TypeItIn() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    var addr by remember { mutableStateOf("") }; var code by remember { mutableStateOf("") }; var fp by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(6.u)) {
        SRow("lk_addr", "Address and port", def = true, right = { T(addr.ifEmpty { "like 192.168.1.20:8686" }, 16, 600) }) {
            ctl.push("kb", "t" to "Address and port", "v" to addr, "url" to true, "cb" to { x: String -> addr = x.trim() })
        }
        SRow("lk_code", "Pairing code", right = { T(code.ifEmpty { "6 digits" }, 16, 600) }) {
            ctl.push("kb", "t" to "Pairing code", "v" to code, "num" to true, "max" to 6, "cb" to { x: String -> code = x })
        }
        SRow("lk_fp", "Certificate fingerprint (optional)", "From fluidtv-server status. Without it you compare the match code instead.", right = { T(fp.take(16).ifEmpty { "optional" }, 16, 600) }) {
            ctl.push("kb", "t" to "Certificate fingerprint", "v" to fp, "cb" to { x: String -> fp = x.filter { it.isLetterOrDigit() }.lowercase() })
        }
        Spacer(Modifier.height(10.u))
        Btn("Connect", "lk_go", pri = true) {
            if (addr.isBlank() || code.length < 6) { ctl.toast("Type the address and the 6-digit code"); return@Btn }
            checkCode(ctl, addr, code, fp, "")
        }
        T("The server prints its address and a pairing code when it starts, and again with fluidtv-server pair.", 14, 500, look.tmut, lines = 2)
    }
}

// ---------------------------------------------------------------- How to run the server

@Composable
fun ServerHowTo() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val cards = listOf(
        Triple("Docker", "Linux or a NAS. On a Mac or Windows use -p 8686:8686 -e FLUIDTV_PUBLIC=<its address>", "docker run -d --name fluidtv --network host -v fluidtv:/data ghcr.io/lin8x/fluidtv-launcher"),
        Triple("Linux", "Installs a systemd service", "curl -fsSL https://github.com/Lin8x/FluidTV-Launcher/releases/latest/download/install.sh | sh -s -- --server"),
        Triple("macOS", "Download FluidTV-Server-macOS, then", "./fluidtv-server install"),
        Triple("Windows", "Unzip FluidTV-Server-Windows, then as administrator", "fluidtv-server.exe install"),
    )
    Box(Modifier.fillMaxSize().background(look.tbg)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 64.u, vertical = 40.u)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T("Run a FluidTV server", 40, 800)
                    T("On a computer or NAS that stays on. It listens on port 8686.", 17, 500, look.tmut)
                }
                Btn("Link a server", "sh_link", def = true) { ctl.pop(); ctl.push("link") }
                Spacer(Modifier.width(12.u)); Btn("Done", "sh_done") { ctl.pop() }
            }
            Spacer(Modifier.height(22.u))
            cards.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.u), modifier = Modifier.padding(bottom = 20.u)) {
                    row.forEach { (t, sub, cmd) ->
                        Column(Modifier.width(570.u).clip(RoundedCornerShape(20.u)).background(look.card).padding(20.u)) {
                            T(t, 22, 800); T(sub, 14, 500, look.tmut)
                            Spacer(Modifier.height(10.u))
                            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.u)).background(Color(0x40000000)).padding(12.u)) {
                                androidx.compose.foundation.text.BasicText(cmd, style = androidx.compose.ui.text.TextStyle(color = look.tfg, fontSize = 15.f, fontFamily = FontFamily.Monospace), maxLines = 3)
                            }
                        }
                    }
                }
            }
            T("When it starts, it prints its address and a pairing code (\"FluidTV server listening on https://…:8686 · pair code …\"). Run fluidtv-server status any time to see them again. Then press Link a server.", 16, 500, look.tmut, lines = 3)
        }
    }
}

// ---------------------------------------------------------------- Steam Link

@Composable
fun SteamSetup() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val installed = ctl.items.values.any { it.pkg == STEAM_LINK }
    CardBox("Set up Steam Link", "Play your PC's Steam games on this TV. Your PC does the work; the TV shows the picture.", 900) {
        val steps = listOf(
            Triple("Steam Link is installed", if (installed) "Ready." else "Get it from the Play Store on the TV, or install the APK.", installed),
            Triple("Turn on your PC and open Steam", "FluidTV can wake it with Wake-on-LAN if your PC has it on.", false),
            Triple("Pair", "Open Steam Link here, pick your PC, and type the 4-digit PIN it shows into Steam on the PC.", false),
            Triple("Done", "Steam gets a tile on Home that wakes your PC and starts Big Picture.", ctl.D("steamTile").b()),
        )
        steps.forEachIndexed { i, (t, d, ok) ->
            Row(Modifier.padding(horizontal = 16.u, vertical = 6.u), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.u)) {
                Box(Modifier.size(34.u).clip(CircleShape).background(if (ok) Color(0xFF2FBF71) else look.card2), contentAlignment = Alignment.Center) {
                    T(if (ok) "✓" else "${i + 1}", 16, 800, Color.White)
                }
                Column(Modifier.weight(1f)) { T(t, 17, 700); T(d, 14, 500, look.tmut, lines = 2) }
            }
        }
        Spacer(Modifier.height(10.u))
        Row(Modifier.padding(horizontal = 16.u), horizontalArrangement = Arrangement.spacedBy(10.u)) {
            if (!installed) Btn("Get Steam Link", "st_get", def = true, pri = true) { openStore(ctl, STEAM_LINK) }
            Btn("Wake my PC", "st_wake") { wakePc(ctl) }
            if (installed) Btn("Open Steam Link", "st_open", def = true, pri = true) {
                ctl.set("D.steamTile", 1); steamTile(ctl, true)
                ctl.items.values.firstOrNull { it.pkg == STEAM_LINK }?.let { ctl.pop(); ctl.openItem(it) }
            }
            Btn("Use Moonlight instead", "st_moon") { useMoonlight(ctl) }
        }
    }
}

fun openStore(ctl: Ctl, pkg: String) {
    val act = ctl.activity ?: return
    runCatching { act.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=$pkg"))) }
        .onFailure { ctl.toast("No app store here: install it from a USB drive, or with Obtainium") }
}

fun useMoonlight(ctl: Ctl) {
    val it = ctl.items.values.firstOrNull { it.pkg == MOONLIGHT }
    if (it != null) { ctl.clearL(); ctl.openItem(it) } else openStore(ctl, MOONLIGHT)
}

// ---------------------------------------------------------------- This TV: ADB from your PC

@Composable
fun AdbTv() {
    val ctl = LocalCtl.current
    CardBox("Set up with a computer (ADB)", "Once, from any computer on the same Wi-Fi. It lets FluidTV use the Home button and lifts Android's \"Restricted setting\" block.", 1180) {
        AdbSteps()
        Spacer(Modifier.height(10.u))
        AdbRecovery()
        Spacer(Modifier.height(12.u))
        Btn("Done", "at_done", def = true) { ctl.pop() }
    }
}

/** The numbered ADB steps with this TV's address and the one command to paste (the same on every ADB screen). */
@Composable
fun AdbSteps(replace: Boolean = false) {
    val look = LocalLook.current
    val ip = tvIp()
    val cmd = adbCommand(ip, replace)
    Row(Modifier.padding(horizontal = 16.u), horizontalArrangement = Arrangement.spacedBy(26.u)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.u)) {
            ADB_STEPS.forEachIndexed { i, t ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.u)) { T("${i + 1}", 18, 800, look.acc); T(t, 16, 500, lines = 3) }
                if (i == 2) Box(Modifier.padding(start = 26.u).clip(RoundedCornerShape(10.u)).background(look.card2).padding(horizontal = 14.u, vertical = 10.u)) {
                    androidx.compose.foundation.text.BasicText(cmd, style = androidx.compose.ui.text.TextStyle(color = look.tfg, fontSize = 15.f, fontFamily = FontFamily.Monospace), maxLines = 3)
                }
            }
            T("Network debugging lets a computer on your home Wi-Fi change this TV's settings while it's on. Turn it off again in Developer options when you're done. Other devices connected to that computer too? The command picks this TV by its address.", 14, 500, look.tmut, lines = 3)
            T(if (ip.isNotEmpty()) "This TV: $ip" else "This TV's address: Settings › Network & Internet › your Wi-Fi", 20, 800)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Qr(cmd, 210)
            T("Scan to copy the command", 13, 600, look.tmut, Modifier.padding(top = 6.u))
        }
    }
}

/** "If FluidTV freezes or misbehaves": the same script restarts, updates or undoes, filled in for this TV. */
@Composable
fun AdbRecovery() {
    val look = LocalLook.current; val ip = tvIp()
    Column(Modifier.padding(horizontal = 16.u), verticalArrangement = Arrangement.spacedBy(4.u)) {
        T("If FluidTV freezes or misbehaves, paste one of these on the computer:", 15, 700)
        listOf("Restart FluidTV (keeps the Home button working)" to adbCommand(ip, flag = "--restart"),
            "Update to the newest version" to adbCommand(ip, flag = "--update"),
            "Put Google TV's home screen back" to adbCommand(ip, undo = true)).forEach { (t, c) ->
            T(t, 13, 600, look.tmut)
            androidx.compose.foundation.text.BasicText(c, style = androidx.compose.ui.text.TextStyle(color = look.tfg, fontSize = 12.f, fontFamily = FontFamily.Monospace), maxLines = 2)
        }
    }
}

/** The steps on the ADB help screen (and docs/adb.md says the same). */
val ADB_STEPS = listOf(
    "On this TV: Settings › System › About. Press OK on \"Android TV OS build\" 7 times, until it says you're a developer.",
    "Settings › System › Developer options: turn on Network debugging. (No Network debugging? Turn on Wireless debugging; the computer asks for its code.)",
    "On a computer on the same Wi-Fi, open a terminal (Mac: Terminal. Windows: Git Bash, see docs/adb.md) and paste this:",
    "A box appears on this TV: pick \"Always allow from this computer\", then OK.",
    "When the computer says Done, press Home on your remote.",
)

/** The one command to paste on the computer, with this TV's address when we know it (it finds the TV by itself otherwise). */
fun adbCommand(ip: String, replace: Boolean = false, undo: Boolean = false, flag: String? = null): String {
    val args = listOfNotNull(ip.ifEmpty { null }?.let { "--ip $it" }, if (replace) "--replace" else null, if (undo) "--undo" else null, flag)
    return "curl -fsSL https://raw.githubusercontent.com/Lin8x/FluidTV-Launcher/main/scripts/adb-setup.sh | bash" + if (args.isEmpty()) "" else " -s -- " + args.joinToString(" ")
}

/** Closes the linking screens, back to wherever linking started (Settings, setup). */
fun closeLinking(ctl: Ctl) {
    while (ctl.layers.lastOrNull()?.t in setOf("lkcheck", "link", "kb")) ctl.pop()
}
