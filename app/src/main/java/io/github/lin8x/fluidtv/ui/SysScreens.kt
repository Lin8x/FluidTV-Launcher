package io.github.lin8x.fluidtv.ui

import android.app.ActivityManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import io.github.lin8x.fluidtv.feature.requestPerm
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import io.github.lin8x.fluidtv.BuildConfig
import io.github.lin8x.fluidtv.FluidApp
import io.github.lin8x.fluidtv.R
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.feature.Tor
import io.github.lin8x.fluidtv.feature.Update
import io.github.lin8x.fluidtv.feature.Vpn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar

@Composable
private fun Gauge(title: String, value: String, sub: String? = null, frac: Float? = null, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    Column(modifier.clip(RoundedCornerShape(18.u)).background(look.card).padding(18.u)) {
        T(title, 14, 600, look.tmut); T(value, 24, 800, lines = 2)
        if (sub != null) T(sub, 14, 500, look.tmut, lines = 2)
        if (frac != null) Box(Modifier.padding(top = 10.u).fillMaxWidth().height(6.u).clip(CircleShape).background(look.card2)) {
            Box(Modifier.fillMaxWidth(frac.coerceIn(0f, 1f)).height(6.u).background(look.bar))
        }
    }
}

private fun midnight(): Long = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis

/** Bytes today by uid (Wi-Fi and Ethernet). Needs Usage access. */
fun dataToday(ctx: Context): Map<Int, Pair<Long, Long>> {
    val nsm = ctx.getSystemService(NetworkStatsManager::class.java) ?: return emptyMap()
    val out = HashMap<Int, Pair<Long, Long>>()
    listOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_ETHERNET).forEach { t ->
        runCatching {
            @Suppress("DEPRECATION") val s = nsm.querySummary(t, null, midnight(), System.currentTimeMillis())
            val b = NetworkStats.Bucket()
            while (s.hasNextBucket()) { s.getNextBucket(b); val o = out[b.uid] ?: (0L to 0L); out[b.uid] = (o.first + b.rxBytes) to (o.second + b.txBytes) }
            s.close()
        }
    }
    return out
}

@Composable
fun NetworkScreen() {
    val ctl = LocalCtl.current; val look = LocalLook.current; val live = FluidApp.app.live
    val tabs = listOf("Overview", "Apps", "Devices", "Settings")
    val conn = remember(live.minute) { live.connection() }
    val ipgw = conn.third.split('|')
    Box(Modifier.fillMaxSize()) {
        Header("Network", "What your TV is connected to, and what goes in and out")
        Box(Modifier.align(Alignment.TopEnd).padding(top = 30.u, end = 52.u)) { TopWidgets() }
        Row(Modifier.padding(start = 64.u, top = 118.u).focusGroup(), horizontalArrangement = Arrangement.spacedBy(10.u)) {
            tabs.forEachIndexed { k, t -> Chip(t, "ntab$k", cur = k == ctl.netTab, def = k == ctl.netTab) { ctl.netTab = k } }
            if (ctl.netTab == 2) Chip("Add Bluetooth device", "nbt") { ctl.openAndroidSettings(Settings.ACTION_BLUETOOTH_SETTINGS) }
            else Chip("Android network settings", "nand") { ctl.openAndroidSettings(Settings.ACTION_WIRELESS_SETTINGS) }
        }
        Box(Modifier.padding(start = 64.u, top = 176.u, end = 64.u).fillMaxSize()) {
            when (ctl.netTab) {
                0 -> Row(horizontalArrangement = Arrangement.spacedBy(20.u)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.u)) {
                        Column(Modifier.clip(RoundedCornerShape(18.u)).background(look.card).padding(18.u)) {
                            T("Live traffic · last half minute", 14, 600, look.tmut)
                            Row(horizontalArrangement = Arrangement.spacedBy(26.u)) { T("↓ %.1f Mb/s".format(live.netDown.last()), 22, 800); T("↑ %.1f Mb/s".format(live.netUp.last()), 22, 800, look.tmut) }
                            Box(Modifier.fillMaxWidth().height(100.u).padding(top = 8.u)) {
                                val mx = (live.netDown + live.netUp).max().coerceAtLeast(1f)
                                Spark(live.netDown, look.acc, Modifier.matchParentSize(), mx); Spark(live.netUp, look.tmut, Modifier.matchParentSize(), mx)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(14.u)) {
                            Gauge("Connection", conn.first, conn.second, modifier = Modifier.weight(1f))
                            val today = remember(live.minute) { if (ctl.repo.hasUsage()) dataToday(ctl.ctx).values.let { v -> v.sumOf { it.first } to v.sumOf { it.second } } else null }
                            Gauge("Today", today?.let { "↓ ${fmtSize(it.first)} · ↑ ${fmtSize(it.second)}" } ?: "—", if (today == null) "Needs Usage access" else null, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(14.u)) {
                            Gauge("Address", ipgw.getOrElse(0) { "—" }.ifEmpty { "—" }, "Gateway ${ipgw.getOrElse(1) { "—" }}", modifier = Modifier.weight(1f))
                            Gauge("Route", if (!ctl.D("sec").b()) "Home connection" else if (ctl.D("via").s() == "Tor") "Tor · ${Tor.status}" else "${secName(ctl)} · ${Vpn.status}",
                                "DNS: ${privateDns(ctl)} · kill switch ${if (ctl.D("killsw").b()) "on" else "off"}", modifier = Modifier.weight(1f))
                        }
                    }
                    LazyColumn(Modifier.width(400.u)) {
                        item { SRow("nsec", "Secure connection", if (ctl.D("sec").b()) "Through ${secName(ctl)}" else "Off · normal home connection", def = true,
                            right = { f -> Toggle(ctl.D("sec").b(), f) }) { ctl.toggleSecure() } }
                        if (ctl.D("sec").b()) {
                            item { SRow("nvia", "Goes through", "Press OK to switch", right = { T(ctl.D("via").s(), 16, 600) }) { ctl.set("D.via", if (ctl.D("via").s() == "Tor") "My VPN" else "Tor"); ctl.setSecure(true) } }
                            item { SRow("nkill", "Kill switch", "Offline if it drops", right = { f -> Toggle(ctl.D("killsw").b(), f) }) { ctl.set("D.killsw", if (ctl.D("killsw").b()) 0 else 1) } }
                        }
                        item { SRow("nmore", "Secure connection settings") { ctl.openSec("Network") } }
                    }
                }
                1 -> {
                    val rows by produceState<List<Triple<String, Long, Long>>?>(null, live.minute) {
                        value = withContext(Dispatchers.IO) {
                            if (!ctl.repo.hasUsage()) null else dataToday(ctl.ctx).mapNotNull { (uid, v) ->
                                val pk = ctl.ctx.packageManager.getPackagesForUid(uid)?.firstOrNull() ?: return@mapNotNull null
                                Triple(runCatching { ctl.ctx.packageManager.getApplicationLabel(ctl.ctx.packageManager.getApplicationInfo(pk, 0)).toString() }.getOrDefault(pk), v.first, v.second)
                            }.groupBy { it.first }.map { (n, l) -> Triple(n, l.sumOf { it.second }, l.sumOf { it.third }) }.sortedByDescending { it.second + it.third }.take(30)
                        }
                    }
                    val r = rows
                    if (r == null) Column { T("Data per app needs Usage access.", 18, 600); Btn("Allow Usage access", "nua", def = true) { ctl.requestPerm("usage") } }
                    else LazyColumn {
                        item { Row(Modifier.padding(horizontal = 16.u)) { T("App · data used today", 14, 700, look.tmut, Modifier.weight(1f)); T("Down", 14, 700, look.tmut, Modifier.width(150.u)); T("Up", 14, 700, look.tmut, Modifier.width(150.u)) } }
                        itemsIndexed(r) { k, (n, d, u) -> SRow("na$k", n, def = k == 0, right = { T(fmtSize(d), 16, 600, modifier = Modifier.width(150.u)); T(fmtSize(u), 16, 600, modifier = Modifier.width(150.u)) }) {} }
                        item { Note("Blocking single apps would need Android's one VPN slot for itself, so FluidTV leaves that to your VPN.") }
                    }
                }
                2 -> LazyColumn {
                    val devs = live.bt.map { Triple(it.name, it.glyph, "Bluetooth · ${it.kind}" + if (it.battery >= 0) " · battery ${it.battery}%" else "") } +
                        listOfNotNull(
                            ipgw.getOrNull(1)?.takeIf { it.isNotEmpty() }?.let { Triple("Router", "wifi", "$it · gateway") },
                            ctl.D("server.url").s().takeIf { it.isNotEmpty() }?.let { Triple("FluidTV server", "shield", it) },
                            ctl.D("pc.ip").s().takeIf { it.isNotEmpty() }?.let { Triple(ctl.D("pc.name").s().ifEmpty { "Your PC" }, "power", "$it · ${if (live.pcOnline) "online" else "asleep"}") },
                        )
                    itemsIndexed(devs) { k, (n, g, s) -> SRow("nd$k", n, glyph = g, def = k == 0, right = { T(s, 15, 500, LocalFg.current.copy(alpha = .75f)) }) {} }
                    item { Note("Android does not let apps list every device on your Wi-Fi, so this shows the ones FluidTV knows: Bluetooth, your router, your server and your PC.") }
                }
                else -> LazyColumn(Modifier.width(760.u)) {
                    item { SRow("ns0", "Wi-Fi network", def = true, right = { T(conn.first, 16, 600) }) { ctl.openAndroidSettings(Settings.ACTION_WIFI_SETTINGS) } }
                    item { SRow("ns1", "IP settings and proxy", "Set in Android's Wi-Fi or Ethernet settings.", right = { T("Open ›", 16, 600) }) { ctl.openAndroidSettings(Settings.ACTION_WIRELESS_SETTINGS) } }
                    item { SRow("ns2", "Private DNS", "Android's Private DNS covers every app, FluidTV Browser included.", right = { T(privateDns(ctl), 16, 600) }) { ctl.openAndroidSettings(Settings.ACTION_WIRELESS_SETTINGS) } }
                    item { SRow("ns3", "Secure connection", right = { T(secName(ctl), 16, 600) }) { ctl.toggleSecure() } }
                    item { SRow("ns4", "Kill switch", right = { f -> Toggle(ctl.D("killsw").b(), f) }) { ctl.set("D.killsw", if (ctl.D("killsw").b()) 0 else 1) } }
                    item { SRow("ns5", "Android network settings", right = { T("Open ›", 16, 600) }) { ctl.openAndroidSettings(Settings.ACTION_WIRELESS_SETTINGS) } }
                    item { Note("Secure connection, VPN setup and the kill switch are in Settings › Privacy and security › Network.") }
                }
            }
        }
    }
}

@Composable
fun MonitorScreen() {
    val ctl = LocalCtl.current; val look = LocalLook.current; val live = FluidApp.app.live
    val s = remember(live.minute, ctl.refocus) { live.sys() }
    val recent = remember(ctl.items, ctl.refocus) {
        ctl.repo.recentPackages(1).mapNotNull { p -> ctl.items.values.firstOrNull { it.pkg == p } }.take(20)
    }
    Box(Modifier.fillMaxSize()) {
        Header("System monitor", "${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.RELEASE} · FluidTV uses ${live.fmt(s.own)}")
        Box(Modifier.align(Alignment.TopEnd).padding(top = 30.u, end = 52.u)) { TopWidgets() }
        Row(Modifier.padding(start = 64.u, top = 130.u, end = 52.u), horizontalArrangement = Arrangement.spacedBy(24.u)) {
            Column(Modifier.width(520.u), verticalArrangement = Arrangement.spacedBy(12.u)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.u)) {
                    Gauge("Memory", "${live.fmt(s.memUsed)} / ${live.fmt(s.memTotal)}", frac = s.memUsed.toFloat() / s.memTotal, modifier = Modifier.weight(1f))
                    Gauge("Storage", "${live.fmt(s.stoUsed)} / ${live.fmt(s.stoTotal)}", frac = s.stoUsed.toFloat() / s.stoTotal, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.u)) {
                    Gauge("Temperature", s.tempC?.let { "$it°C" } ?: "Not shared", frac = s.tempC?.let { it / 100f }, modifier = Modifier.weight(1f))
                    Gauge("Lite mode", if (ctl.lowRam) "Auto: on" else ctl.str("lite"), "Low-RAM device: ${if (ctl.lowRam) "yes" else "no"}", modifier = Modifier.weight(1f))
                }
                Column(Modifier.clip(RoundedCornerShape(18.u)).background(look.card).padding(18.u)) {
                    T("Network now · %.1f Mb/s down".format(live.netDown.last()), 14, 600, look.tmut)
                    Box(Modifier.fillMaxWidth().height(70.u)) { Spark(live.netDown, look.bar, Modifier.matchParentSize()) }
                }
                Btn("Free up memory", "mclean", def = true) { ctl.freeMemory() }
            }
            LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = PaddingValues(bottom = 100.u)) {
                item { T("Used in the last day", 15, 700, look.tmut, Modifier.padding(start = 16.u, bottom = 6.u)) }
                if (!ctl.repo.hasUsage()) item { SRow("mua", "Allow Usage access to see recently used apps") { ctl.requestPerm("usage") } }
                itemsIndexed(recent) { k, it ->
                    val keep = ctl.list("bgKeep").contains(it.id)
                    SRow("r$k", ctl.nm(it.id), if (keep) "Free up memory leaves it alone" else "Free up memory can clear it", right = { T(if (keep) "Kept" else "Clearable", 15, 600) }) { ctl.toggleKeep(it.id) }
                }
            }
        }
        Hint("OK" to "on an app: keep it, or let Free up memory clear it", null to "Force-stopping other apps needs the one-time ADB setup", modifier = Modifier.align(Alignment.BottomStart))
    }
}

/** Clears cached background apps (all a launcher may do), except the ones kept. */
fun Ctl.freeMemory() {
    val am = ctx.getSystemService(ActivityManager::class.java)
    val before = FluidApp.app.live.sys().memUsed
    val keep = list("bgKeep").mapNotNull { item(it)?.pkg }.toSet()
    val pk = (repo.recentPackages(2) + items.values.mapNotNull { it.pkg }).distinct().filter { it !in keep && it != ctx.packageName }
    pk.forEach { runCatching { am.killBackgroundProcesses(it) } }
    repo.clearArt(); System.gc()
    later(800) {
        val freed = (before - FluidApp.app.live.sys().memUsed).coerceAtLeast(0)
        toast("Cleared cached apps · ${FluidApp.app.live.fmt(freed)} freed"); refocus++
    }
}

@Composable
fun AboutScreen() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    Row(Modifier.fillMaxSize().padding(start = 90.u, end = 90.u, top = 80.u), horizontalArrangement = Arrangement.spacedBy(60.u)) {
        Image(painterResource(R.drawable.ic_logo), null, Modifier.size(150.u))
        Column(verticalArrangement = Arrangement.spacedBy(10.u)) {
            T("FluidTV Launcher", 40, 800)
            T("Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) · ${ctl.D("channel").s()} channel", 17, 600, look.tmut)
            T("Fast, ad-free home screen for Android TV. Open source under Apache-2.0. App ID io.github.lin8x.fluidtv. Source: github.com/Lin8x/FluidTV-Launcher", 16, 500, look.tmut, lines = 3)
            Column(Modifier.width(820.u).clip(RoundedCornerShape(18.u)).background(look.card).padding(18.u)) {
                T(Update.state, 19, 800)
                T(Update.latest?.notes?.take(400) ?: "Downloads are checked against the release's SHA256SUMS, and Android only installs them if they are signed with the same key as this app.", 14, 500, look.tmut, lines = 6)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.u)) {
                if (Update.latest != null) Btn("Install ${Update.latest!!.tag.removePrefix("v")}", "ab1", def = true, pri = true) { Update.install(ctl) }
                Btn("Check again", "ab2", def = Update.latest == null) { Update.check(ctl) }
                Btn("Channel: ${ctl.D("channel").s()}", "ab3") { ctl.set("D.channel", if (ctl.D("channel").s() == "Stable") "Beta" else "Stable") }
                Btn("Auto-check: ${if (ctl.D("autoUpd").b()) "On" else "Off"}", "ab4") { ctl.set("D.autoUpd", if (ctl.D("autoUpd").b()) 0 else 1) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.u)) {
                Btn("Release notes", "ab5") { ctl.push("doc", "v" to "notes") }
                Btn("Licences", "ab6") { ctl.push("doc", "v" to "lic") }
                Btn("Privacy", "ab7") { ctl.push("doc", "v" to "priv") }
                Btn("Source code", "ab8") { ctl.setAct("srcqr") }
                Btn("Welcome tour", "ab9") { ctl.setAct("tour") }
            }
        }
    }
}


/** Android's own Private DNS setting, read-only. */
fun privateDns(ctl: Ctl): String {
    val cr = ctl.ctx.contentResolver
    return when (Settings.Global.getString(cr, "private_dns_mode")) {
        "hostname" -> Settings.Global.getString(cr, "private_dns_specifier") ?: "Custom"
        "off" -> "Off"; else -> "Automatic"
    }
}
