package io.github.lin8x.fluidtv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.graphics.Color
import io.github.lin8x.fluidtv.feature.Downloads
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** "1.2 MB", "840 KB": one decimal for MB and GB, like the mockup. */
fun dlSize(b: Long): String = when {
    b >= 1_000_000_000 -> "%.1f GB".format(b / 1e9); b >= 10_000_000 -> "${b / 1_000_000} MB"
    b >= 1_000_000 -> "%.1f MB".format(b / 1e6); b >= 1000 -> "${b / 1000} KB"; else -> "$b B"
}

/** "Today 4:52 PM", "Yesterday 9:10 AM", "Dec 28". */
fun dlWhen(t: Long): String {
    val c = Calendar.getInstance(); val d = Calendar.getInstance().apply { timeInMillis = t }
    val clock = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(t))
    val days = ((c.apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis - d.timeInMillis) / 86_400_000L) + if (d.timeInMillis < c.timeInMillis) 1 else 0
    return when (days) { 0L -> "Today $clock"; 1L -> "Yesterday $clock"; else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(t)) }
}

/** The status line under a download's name. */
fun dlLine(it: Downloads.Item, p: Downloads.Prog?): String = when (it.status) {
    "running" -> if (p == null) "Starting…" else buildString {
        append(if (p.total > 0) "${dlSize(p.got)} of ${dlSize(p.total)}" else dlSize(p.got))
        if (p.total > 0 && p.bps > 0) { val s = (p.total - p.got) / p.bps; append(" · about " + if (s < 60) "${s.coerceAtLeast(1)} s left" else "${(s + 59) / 60} min left") }
    }
    "paused" -> "Paused · " + if (it.size > 0) "${dlSize(it.done)} of ${dlSize(it.size)}" else dlSize(it.done)
    "failed" -> "Failed · ${it.why}"
    else -> "${dlSize(it.size)} · ${dlWhen(it.time)}"
}

/** OK on a download: open a finished one (an APK goes to the installer), else pause, carry on or try again. */
fun Ctl.dlOk(it: Downloads.Item) = when (it.status) {
    "done" -> if (it.file.exists()) fOpen(it.file) else toast("${it.name} isn't in Files › Downloads any more")
    "running" -> { Downloads.pause(this, it); toast("Paused ${it.name}") }
    else -> Downloads.resume(this, it)
}

/** The browser's Downloads panel (mockup: Downloads · Saved to Files › Downloads). */
@Composable
fun DownloadsPanel() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val items = Downloads.list(ctl)
    Side("Downloads", "Saved to Files › Downloads", 620) {
        if (items.isEmpty()) item {
            Column(Modifier.padding(16.u)) {
                T("Nothing downloaded yet", 20, 700)
                T("Files you download in FluidTV Browser show up here and in Files › Downloads.", 15, 500, look.tmut, lines = 3)
                Box(Modifier.padding(top = 16.u)) { Btn("Done", "dlnone", def = true) { ctl.pop() } }
            }
        }
        itemsIndexed(items, key = { _, x -> x.id }) { k, x ->
            val p = Downloads.live[x.id]
            var f by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().padding(vertical = 4.u).tv("dl${x.id}", { ctl.dlOk(x) }, onMenu = { ctl.push("dlmenu", "id" to x.id) }, def = k == 0, onFocus = { f = it })
                .clip(RoundedCornerShape(16.u)).background(if (f) look.sel else look.card).padding(horizontal = 16.u, vertical = 12.u),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.u)) {
                val fg = if (f) look.selfg else look.tfg
                val kind = FK[kindOf(x.file)]!!
                Box(Modifier.size(44.u).clip(RoundedCornerShape(10.u)).background(Color(kind[2] as Long)), contentAlignment = Alignment.Center) { Glyph(kind[0] as String, Modifier.size(24.u), Color.White) }
                Column(Modifier.weight(1f)) {
                    T(x.name, 16, 700, fg, lines = 1)
                    T(dlLine(x, p), 13, 600, if (x.status == "failed" && !f) Color(0xFFFF6B6B) else fg.copy(alpha = .75f), lines = 1)
                    if (x.status == "running" || x.status == "paused") {
                        val frac = if (x.status == "running") p?.let { if (it.total > 0) it.got.toFloat() / it.total else 0f } ?: 0f else if (x.size > 0) x.done.toFloat() / x.size else 0f
                        Box(Modifier.padding(top = 6.u).fillMaxWidth().height(5.u).clip(CircleShape).background(if (f) look.selfg.copy(alpha = .25f) else look.card2)) {
                            Box(Modifier.fillMaxWidth(frac.coerceIn(0f, 1f)).height(5.u).background(if (f) look.selfg else if (x.status == "paused") look.tmut else look.acc))
                        }
                    }
                }
                T(when (x.status) {
                    "done" -> "Open"; "failed" -> "Retry"; "paused" -> "Resume"
                    else -> p?.takeIf { it.total > 0 }?.let { "${(it.got * 100 / it.total)}%" } ?: "…"
                }, 15, 800, if (f) look.selfg else look.acc, Modifier.width(70.u))
            }
        }
        if (items.isNotEmpty()) item { T("OK opens or pauses · Menu for more · Back closes", 13, 500, look.tmut, Modifier.padding(16.u)) }
    }
}

/** Menu on a download: what you can do with it. */
@Composable
fun DownloadMenu(l: Layer) {
    val ctl = LocalCtl.current
    val x = Downloads.list(ctl).firstOrNull { it.id == l.d["id"] } ?: run { ctl.pop(); return }
    val rows = buildList<Pair<String, () -> Unit>> {
        when (x.status) {
            "running" -> { add("Pause" to { ctl.pop(); Downloads.pause(ctl, x) }); add("Cancel" to { ctl.pop(); Downloads.cancel(ctl, x); ctl.toast("Cancelled ${x.name}") }) }
            "paused" -> { add("Resume" to { ctl.pop(); Downloads.resume(ctl, x) }); add("Cancel" to { ctl.pop(); Downloads.cancel(ctl, x); ctl.toast("Cancelled ${x.name}") }) }
            "failed" -> { add("Retry" to { ctl.pop(); Downloads.resume(ctl, x) }); add("Remove from list" to { ctl.pop(); Downloads.remove(ctl, x) }) }
            else -> {
                add("Open" to { ctl.pop(); ctl.dlOk(x) })
                add("Show in Files" to { ctl.clearL(); ctl.showInFiles(x.file) })
                add("Remove from list" to { ctl.pop(); Downloads.remove(ctl, x); ctl.toast("Removed from the list. The file is still in Files › Downloads") })
                add("Delete file" to { ctl.pop(); Downloads.deleteFile(ctl, x); ctl.toast("Deleted ${x.name}") })
            }
        }
    }
    MenuCard(x.name, dlLine(x, Downloads.live[x.id]), rows, danger = if (x.status == "done") setOf(rows.lastIndex) else emptySet())
}

/** Opens Files at [f]'s folder with [f] selected. */
fun Ctl.showInFiles(f: java.io.File) {
    filesOpen = f.parentFile; fs().pick = f; go("shared")
}
