package io.github.lin8x.fluidtv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import io.github.lin8x.fluidtv.FluidApp
import io.github.lin8x.fluidtv.data.WID
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.l
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.feature.wmo
import java.text.DateFormat
import java.util.Date

fun clockText(ctl: Ctl, minute: Long): String {
    val d = Date(minute * 60_000)
    return if (ctl.bool("h24")) android.text.format.DateFormat.format("HH:mm", d).toString()
    else android.text.format.DateFormat.format("h:mm", d).toString() + " " + android.text.format.DateFormat.format("a", d)
}

fun todayText(minute: Long): String = android.text.format.DateFormat.format("EEEE, MMMM d", Date(minute * 60_000)).toString()

fun secName(ctl: Ctl): String = if (!ctl.D("sec").b()) "Off" else if (ctl.D("via").s() == "Tor") "Tor" else when (ctl.D("vpnSetup").s()) {
    "VPN app" -> ctl.D("vpnApp").s().ifEmpty { "My VPN" }
    "WireGuard file" -> "WireGuard"
    else -> ctl.D("vm.srv").s().ifEmpty { "My VPN" }
}

/** What OK does on each widget. */
fun widgetOpen(ctl: Ctl, k: String) {
    when (k) {
        "bt" -> ctl.push("btlist")
        "profile" -> if (ctl.decoy) ctl.decoyExit() else ctl.push("who")
        "settings" -> ctl.openSet()
        "notif" -> ctl.push("notif")
        "weather" -> ctl.push("weather")
        "network", "vpn" -> { ctl.clearL(); ctl.go("network") }
        "clock" -> ctl.push("qp")
        "system" -> { ctl.clearL(); ctl.go("monitor") }
        "pc" -> wakePc(ctl)
        "backup" -> ctl.openSec("Backup and server")
        "playing" -> FluidApp.app.live.playing?.pkg?.let { p -> ctl.ctx.packageManager.getLaunchIntentForPackage(p)?.let { ctl.activity?.startActivity(it) } } ?: ctl.toast("Nothing is playing")
        "cal" -> ctl.toast(FluidApp.app.live.cal.next?.let { "${it.first} · ${it.second}" } ?: "No calendar events. Add a calendar link in Settings › Widgets.")
        "photo" -> ctl.push("saver", "photos" to true)
    }
}

fun wakePc(ctl: Ctl) {
    val mac = ctl.D("pc.mac").s()
    if (mac.isBlank()) { ctl.toast("Add your PC's network address in Settings › Widgets › Gaming PC"); return }
    io.github.lin8x.fluidtv.feature.Wol.send(mac, ctl.D("pc.ip").s())
    ctl.toast("Wake-on-LAN sent to ${ctl.D("pc.name").s().ifEmpty { "your PC" }}")
}

/** Small top-bar widget (mockup wTop). Returns false when it has nothing to show. */
@Composable
fun TopChip(k: String, cls: String = "") {
    val ctl = LocalCtl.current; val look = LocalLook.current; val live = FluidApp.app.live
    val content: (@Composable () -> Unit)? = when (k) {
        "bt" -> if (live.bt.isEmpty()) null else ({
            val low = live.bt.filter { it.battery in 0..20 }.sortedBy { it.battery }
            val one = live.bt.singleOrNull()
            Glyph("bt", Modifier.size(20.u))
            if (one != null) { Glyph(one.glyph, Modifier.size(20.u)); T(if (one.battery >= 0) "${one.battery}%" else one.name, 16) }
            else T("${live.bt.size}", 16)
            if (one == null && low.isNotEmpty()) { Glyph(low[0].glyph, Modifier.size(20.u), Color(0xFFFF6B6B)); T("${low[0].battery}%", 16, color = Color(0xFFFF6B6B)) }
        })
        "profile" -> ({ Avatar(ctl.P0, 26); T(ctl.P0.n, 16) })
        "clock" -> ({ T(clockText(ctl, live.minute), 18, 700, look.clk) })
        "notif" -> ({ Glyph("bell", Modifier.size(20.u)); if (live.notes.isNotEmpty() && !ctl.bool("dnd")) T("${live.notes.size}", 16) })
        "weather" -> live.weather?.let { w -> { Glyph(wmo(w.code).second, Modifier.size(20.u)); T("${w.temp}°", 16) } }
        "network" -> ({ Glyph("updown", Modifier.size(20.u)); T("%.1f Mb/s".format(live.netDown.last()), 16) })
        "playing" -> live.playing?.let { p -> { Glyph("note", Modifier.size(20.u)); T(p.title, 16, modifier = Modifier.width(180.u)) } }
        "cal" -> FluidApp.app.live.cal.next?.let { e -> { Glyph("cal", Modifier.size(20.u)); T("${e.first} ${e.second}", 16, modifier = Modifier.width(200.u)) } }
        "system" -> ({ val s = remember(live.minute) { live.sys() }; Glyph("pulse", Modifier.size(20.u)); T("${s.memUsed * 100 / s.memTotal.coerceAtLeast(1)}% memory", 16) })
        "pc" -> if (ctl.D("pc.mac").s().isBlank()) null else ({ Box(Modifier.size(10.u).clip(CircleShape).background(if (FluidApp.app.live.pcOnline) Color(0xFF2FBF71) else look.tmut)); T(if (FluidApp.app.live.pcOnline) "PC online" else "PC asleep", 16) })
        "backup" -> ({ Box(Modifier.size(10.u).clip(CircleShape).background(if (ctl.D("bkLast").l() > 0) Color(0xFF2FBF71) else look.tmut)); T(if (ctl.D("bkLast").l() > 0) "Backed up" else "No backup yet", 16) })
        "photo" -> ({ Glyph("image", Modifier.size(20.u)); T("Photos", 16) })
        "vpn" -> if (!ctl.D("sec").b()) null else ({ Glyph(if (ctl.D("via").s() == "Tor") "onion" else "shield", Modifier.size(20.u)); T(secName(ctl), 16) })
        else -> null
    }
    if (content == null) return
    ChipShell("w_$k", onClick = { widgetOpen(ctl, k) }, onMenu = if (k == "clock" || k == "profile") null else ({ ctl.push("wmenu", "w" to k) })) { content() }
}

@Composable
fun ChipShell(key: String, onMenu: (() -> Unit)? = null, onClick: () -> Unit, content: @Composable () -> Unit) {
    val look = LocalLook.current
    var f by remember { mutableStateOf(false) }
    Row(
        Modifier.scale(focusScale(f, 1.08f)).tv(key, onClick, onMenu, onFocus = { f = it }).clip(CircleShape)
            .background(if (f) look.sel else look.tbg.copy(alpha = .55f)).padding(horizontal = 13.u, vertical = 6.u),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.u),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalFg provides if (f) look.selfg else look.tfg) { content() }
    }
}

/** Top-bar widgets, then clock, search and settings (mockup topWidgets). */
@Composable
fun TopWidgets(skip: String? = null) {
    val ctl = LocalCtl.current
    if (ctl.decoy && ctl.wd("clock") == "Off") return
    Row(horizontalArrangement = Arrangement.spacedBy(10.u), verticalAlignment = Alignment.CenterVertically) {
        ctl.wOrder().filter { ctl.wd(it) == "Top bar" && it != skip && it != "clock" && ctl.wOK(it) }.forEach { TopChip(it) }
        if (ctl.wd("clock") == "Top bar") TopChip("clock")
        ChipShell("w_search", onClick = { ctl.push("kb", "t" to "Search apps, settings and the web", "v" to "", "cb" to { q: String -> if (q.isNotBlank()) ctl.push("usr", "q" to q.trim()) }) }) { Glyph("search", Modifier.size(20.u)) }
        ChipShell("w_settings", onClick = { ctl.openSet() }) { Glyph("gear", Modifier.size(20.u)) }
    }
}

@Composable
fun Avatar(p: io.github.lin8x.fluidtv.data.Profile, size: Int, fontSize: Int = (size * 0.5).toInt()) {
    Box(Modifier.size(size.u).clip(CircleShape).background(Color(p.c)), contentAlignment = Alignment.Center) {
        if (p.kind == "guest") Glyph("user", Modifier.size((size * .6).u), Color.White)
        else T(p.n.take(1).uppercase().ifEmpty { "?" }, fontSize, 800, Color.White)
    }
}

@Composable
fun Spark(values: List<Float>, color: Color, modifier: Modifier, max: Float = (values.maxOrNull() ?: 1f).coerceAtLeast(1f)) =
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val p = Path()
        values.forEachIndexed { k, v ->
            val x = k * size.width / (values.size - 1); val y = size.height - (v / max).coerceIn(0f, 1f) * size.height * .9f
            if (k == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        drawPath(p, color, style = Stroke(2.5.dp.toPx(), join = StrokeJoin.Round))
    }

/** A widget card for the home row or top area (mockup wCard). */
@Composable
fun WidgetCard(k: String, w: Int = 240, h: Int = 140, moving: Boolean = false) {
    val ctl = LocalCtl.current; val look = LocalLook.current; val live = FluidApp.app.live
    var f by remember { mutableStateOf(false) }
    val sc = focusScale(f, when (look.fx) { "Pop" -> 1.1f; "Outline" -> 1f; else -> 1.04f })
    Column(
        Modifier.scale(sc)
            .tv("wc_$k", { widgetOpen(ctl, k) }, onMenu = { ctl.push("wmenu", "w" to k) }, onFocus = { f = it; if (it) { ctl.curWidget = k; ctl.cur = null } })
            .size(w.u, h.u).clip(RoundedCornerShape(if (look.corner == "Sharp") 0.u else 20.u))
            .background(look.tbg.copy(alpha = .62f))
            .then(if (f || moving) Modifier.border(3.u, if (moving) look.acc else look.ring, RoundedCornerShape(if (look.corner == "Sharp") 0.u else 20.u)) else Modifier)
            .padding(16.u),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.u)) {
            Glyph(WID[k]!!.second, Modifier.size(18.u), look.tmut); T(WID[k]!!.first, 14, 700, look.tmut)
        }
        Spacer(Modifier.height(8.u))
        val unit = ctl.str("unit", "°F")
        when (k) {
            "bt" -> if (live.bt.isEmpty()) { T("Nothing connected", 20, 700); Small("Shows here when a Bluetooth device connects") } else {
                val low = live.bt.count { it.battery in 0..20 }
                Small("${live.bt.size} connected" + if (low > 0) " · $low low" else "")
                live.bt.sortedBy { it.battery }.take(2).forEach { d ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.u)) {
                        Glyph(d.glyph, Modifier.size(16.u)); T(d.name, 14, 600, modifier = Modifier.weight(1f))
                        if (d.battery >= 0) T("${d.battery}%", 14, 800, if (d.battery <= 20) Color(0xFFFF6B6B) else look.tfg)
                    }
                }
            }
            "profile" -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.u)) {
                Avatar(ctl.P0, 54); Column { T(ctl.P0.n, 20, 700); Small("${ctl.visibleProfiles().size} profiles · OK to switch") }
            }
            "weather" -> live.weather?.let { wx -> T("${wx.temp}°", 44, 800, look.clk); Small("${wmo(wx.code).first} · H ${wx.hi}° L ${wx.lo}°") }
                ?: run { T("—", 44, 800); Small(live.weatherErr ?: "Loading…") }
            "notif" -> { T("${live.notes.size}", 44, 800, look.clk); Small(live.notes.firstOrNull()?.let { if (ctl.bool("hideNotif")) "New notification" else "${it.title}: ${it.text}" } ?: "All caught up") }
            "network" -> {
                Small("↓ %.1f Mb/s · ↑ %.1f Mb/s".format(live.netDown.last(), live.netUp.last()))
                Box(Modifier.fillMaxWidth().height(36.u)) {
                    Spark(live.netDown, look.acc, Modifier.matchParentSize(), (live.netDown + live.netUp).max().coerceAtLeast(1f))
                    Spark(live.netUp, look.tmut, Modifier.matchParentSize(), (live.netDown + live.netUp).max().coerceAtLeast(1f))
                }
                Small(if (ctl.D("sec").b()) "Through ${secName(ctl)}" else live.connection().first)
            }
            "playing" -> live.playing?.let { p ->
                T(p.title, 20, 700); Small(listOf(p.sub, p.left).filter { it.isNotEmpty() }.joinToString(" · "))
                Box(Modifier.padding(top = 8.u).fillMaxWidth().height(4.u).clip(CircleShape).background(look.card2)) {
                    Box(Modifier.fillMaxWidth(p.progress).height(4.u).background(look.acc))
                }
            } ?: run { T("Nothing playing", 20, 700); Small("Needs notification access") }
            "cal" -> FluidApp.app.live.cal.next?.let { e -> T(e.second, 20, 700); Small(e.first) } ?: run { T("No events", 20, 700); Small("Add a calendar link in Widgets") }
            "system" -> { val s = remember(live.minute) { live.sys() }; T("${live.fmt(s.memUsed)} of ${live.fmt(s.memTotal)}", 20, 700); Small((s.tempC?.let { "$it°C · " } ?: "") + "FluidTV uses ${live.fmt(s.own)}") }
            "pc" -> { T(ctl.D("pc.name").s().ifEmpty { "Your PC" } + if (FluidApp.app.live.pcOnline) " online" else "", 20, 700); Small(if (ctl.D("pc.mac").s().isBlank()) "Set it up in Settings › Widgets" else "OK to wake and stream") }
            "backup" -> { val t = ctl.D("bkLast").l(); T(if (t > 0) "Backed up" else "Not backed up", 20, 700); Small(if (t > 0) ago(t) + " · encrypted" else "Add a place in Backup and server") }
            "clock" -> { T(clockText(ctl, live.minute), 44, 800, look.clk); Small(todayText(live.minute)) }
            "photo" -> PhotoFrame(Modifier.fillMaxWidth().height((h - 60).u))
            "vpn" -> { T(secName(ctl), 20, 700); Small(if (ctl.D("killsw").b()) "Kill switch on" else "Kill switch off") }
        }
    }
}

@Composable
private fun Small(s: String) = T(s, 14, 500, LocalLook.current.tmut, lines = 2)

fun ago(t: Long): String {
    val m = (System.currentTimeMillis() - t) / 60_000
    return when { m < 1 -> "Just now"; m < 60 -> "$m min ago"; m < 1440 -> "${m / 60} h ago"; else -> "${m / 1440} days ago" }
}

