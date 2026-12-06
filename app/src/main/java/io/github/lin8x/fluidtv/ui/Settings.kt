package io.github.lin8x.fluidtv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import io.github.lin8x.fluidtv.data.ACCENTS
import io.github.lin8x.fluidtv.data.EMPTY
import io.github.lin8x.fluidtv.data.PRESETS
import io.github.lin8x.fluidtv.data.at
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.defD
import io.github.lin8x.fluidtv.data.defProfiles
import io.github.lin8x.fluidtv.data.i
import io.github.lin8x.fluidtv.data.js
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.s
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// ---------------------------------------------------------------- values

/** The default for a key, for this profile's kind or for the TV. */
fun Ctl.initOf(k: String): JsonElement? =
    if (k.startsWith("D.")) defD().at(k.substring(2))
    else (defProfiles().firstOrNull { it.kind == P0.kind }?.s ?: EMPTY).at(k.removePrefix("Z."))

fun Ctl.canReset(r: SR): Boolean = when (r) {
    is Cy -> r.set == null && initOf(r.k) != null
    is Tg -> r.set == null && initOf(r.k) != null
    is Sl -> initOf(r.k) != null
    else -> false
}

private fun SR.key(): String? = when (this) { is Cy -> k; is Tg -> k; is Sl -> k; else -> null }

fun Ctl.resetRows(rows: List<SR>, label: String) {
    val keys = rows.mapNotNull { it.key() }
    val old = keys.map { it to g(it) }
    val changed = old.filter { (k, v) -> v.toString() != initOf(k).toString() }
    if (changed.isEmpty()) { toast("$label is already at its default"); return }
    keys.forEach { k -> initOf(k)?.let { set(k, it) } }
    undoable("$label back to default") { old.forEach { (k, v) -> if (v != null) set(k, v) } }
}

fun Ctl.rowValue(r: SR): String = when (r) {
    is Cy -> {
        val v = g(r.k)
        if (r.idx) r.o.getOrElse(v.i(0)) { "" } else v.s("").let { r.fmt?.invoke(it) ?: it }
    }
    is Sl -> "${g(r.k).i(r.min)}${r.u}"
    else -> ""
}

/** One step left (-1) or right (+1), or OK (+1). */
fun Ctl.setChange(r: SR, d: Int) {
    when (r) {
        is Pr -> { applyPreset(r.p); toast("${r.p} preset applied") }
        is Cy -> {
            val n = r.o.size
            val ix = if (r.idx) g(r.k).i(0) else r.o.indexOf(g(r.k).s()).coerceAtLeast(0)
            val nx = ((ix + d) % n + n) % n
            if (r.set != null) r.set.invoke(this, r.o[nx])
            else if (r.idx) set(r.k, nx) else set(r.k, r.o[nx])
            when (r.k) {
                "bg.type" -> if (str("bg.type") == "Your image" && str("bg.img").isEmpty()) setAct("pick:bg")
                "ss.b.type" -> if (str("ss.b.type") == "Your image" && str("ss.b.img").isEmpty()) setAct("pick:ss.b")
                "D.lockOn" -> if (D("lockOn").s() == "On start" && !hasPin()) { set("D.lockOn", "Off"); toast("Set a ${pwName()} first") }
                "D.stRoot" -> io.github.lin8x.fluidtv.feature.Files.root(this).mkdirs()
            }
        }
        is Tg -> { val nv = !bool(r.k); if (r.set != null) r.set.invoke(this, nv) else set(r.k, if (nv) 1 else 0) }
        is Sl -> set(r.k, (g(r.k).i(r.min) + d * r.step).coerceIn(r.min, r.max))
        is Ac -> setAct(r.a)
        else -> {}
    }
}

// ---------------------------------------------------------------- panel

@Composable
fun SettingsPanel(l: Layer) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val g = l.d["g"] as? Int
    val s = l.d["s"] as? String
    if (ctl.decoy && ctl.dprev == null) {
        Side("Settings", clockText(ctl, io.github.lin8x.fluidtv.FluidApp.app.live.minute)) {
            item { SRow("back", "‹ Close") { ctl.pop() } }
            item { SRow("sw", "Switch profile", glyph = "user", def = true) { ctl.decoyExit() } }
        }
        return
    }
    when {
        s == null && g == null -> Side("Settings", if (ctl.dprev != null) "Decoy home · only its look and home screen can change here" else "${ctl.P0.n}'s settings · select an option to see what it does") {
            item { SRow("back", "‹ Close") { ctl.pop() } }
            if (ctl.dprev != null) item { SRow("dpx", "Done with the decoy", "Back to your own home and settings", glyph = "undo", def = true) { ctl.dpExit() } }
            else item { SRow("search", "Search settings", glyph = "search", def = true) {
                ctl.push("kb", "t" to "Search settings", "v" to "", "cb" to { q: String -> if (q.isNotBlank()) ctl.push("sres", "q" to q.trim()) })
            } }
            SettingsModel.GROUPS.forEachIndexed { k, gr ->
                if (ctl.dprev != null && gr.n !in setOf("Appearance", "Home screen")) return@forEachIndexed
                item { SRow("grp:$k", gr.n, gr.d, glyph = gr.g, onClick = { l.d["g"] = k; l.root.last = null; l.root.saved = null; ctl.refocus++ }, right = { T("›", 20, 700) }) }
            }
            item { SRow("adv", "Show advanced options", "Rare options stay out of the way until you want them.", onClick = { ctl.set("adv", if (ctl.bool("adv")) 0 else 1) }, right = { f -> Toggle(ctl.bool("adv"), f) }) }
        }
        s == null -> {
            val gr = SettingsModel.GROUPS[g!!]
            Side(gr.n, gr.d) {
                item { SRow("back", "‹ Settings") { ctl.back() } }
                gr.secs.forEach { n ->
                    val sec = SettingsModel.sec(n) ?: return@forEach
                    if (sec.adv && !ctl.bool("adv")) return@forEach
                    item { SRow("sec:$n", sec.n, runCatching { sec.sum(ctl) }.getOrDefault(""), glyph = sec.g, def = n == gr.secs.first(),
                        onClick = { l.d["s"] = n; l.root.last = null; l.root.saved = null; ctl.refocus++ }, right = { T("›", 20, 700) }) }
                }
            }
        }
        else -> {
            val sec = SettingsModel.sec(s) ?: run { l.d["s"] = null; return }
            val rows = sec.rows(ctl).filter { it.whenF(ctl) && (!it.adv || ctl.bool("adv")) }
            Side(sec.n, "Left and right change a value · Menu resets one") {
                item { SRow("back", "‹ ${SettingsModel.GROUPS[SettingsModel.groupOf(s)].n}") { ctl.back() } }
                if (sec.prev) item { PreviewTiles() }
                if (sec.n == "Screensaver") item { Box(Modifier.padding(horizontal = 16.u, vertical = 8.u).size(420.u, 236.u).clip(RoundedCornerShape(14.u))) { Saver(preview = true) } }
                val firstFocus = rows.indexOfFirst { it !is Nt && it !is Hd }
                items(rows.size) { k -> SetRow(rows[k], k == firstFocus) }
                if (rows.any { ctl.canReset(it) }) item {
                    SRow("secreset", "Reset ${sec.n.lowercase()} to default", "Menu on any single option resets just that one", glyph = "undo") {
                        ctl.resetRows(rows.filter { ctl.canReset(it) }, sec.n)
                    }
                }
            }
        }
    }
}

@Composable
private fun SetRow(r: SR, first: Boolean) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    when (r) {
        is Hd -> SecHead(r.l)
        is Nt -> Note(r.l)
        is Pr -> {
            val p = PRESETS[r.p]
            SRow("r:${r.p}", r.p + if (ctl.str("preset") == r.p) " ✓" else "", p?.let { it.desc + if (it.like.isNotEmpty()) " · inspired by ${it.like}" else "" } ?: "Your own preset",
                def = first, onClick = { ctl.setChange(r, 1) }, right = { MiniPreset(r.p) })
        }
        else -> {
            val lr: ((Int) -> Boolean)? = if (r is Ac) null else ({ d -> ctl.setChange(r, d); true })
            SRow("r:${r.l}", r.l, r.h, def = first, danger = (r as? Ac)?.danger == true, onLR = lr,
                onMenu = { if (ctl.canReset(r)) ctl.resetRows(listOf(r), r.l) else ctl.toast("This one has no default to go back to") },
                onClick = { ctl.setChange(r, 1) }, right = { f ->
                when (r) {
                    is Cy -> T(if (f) "‹ ${ctl.rowValue(r)} ›" else ctl.rowValue(r), 16, 600, LocalFg.current.copy(alpha = if (f) 1f else .75f))
                    is Tg -> Toggle(ctl.bool(r.k), f)
                    is Sl -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.u)) {
                        val v = ctl.int(r.k, r.min)
                        Box(Modifier.width(120.u).height(6.u).clip(CircleShape).background(LocalFg.current.copy(alpha = .25f))) {
                            Box(Modifier.fillMaxWidth(((v - r.min).toFloat() / (r.max - r.min)).coerceIn(0f, 1f)).height(6.u).background(LocalFg.current))
                        }
                        T(ctl.rowValue(r), 16, 600, modifier = Modifier.width(56.u))
                    }
                    is Ac -> T((r.v?.let { runCatching { it(ctl) }.getOrDefault("") + " " } ?: "") + "›", 16, 600, LocalFg.current.copy(alpha = .8f))
                    else -> {}
                }
            })
        }
    }
}

@Composable
private fun PreviewTiles() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val ids = ctl.homeCats().flatMap { it.it }.distinct().take(3)
    val (w, h) = tileDim(look); val f = minOf(1f, 120f / w, 96f / h)
    Row(Modifier.padding(horizontal = 16.u, vertical = 14.u).height((h * f + 40).u), horizontalArrangement = Arrangement.spacedBy(22.u), verticalAlignment = Alignment.CenterVertically) {
        ids.forEach { Tile(it, null, w0 = (w * f).toInt(), h0 = (h * f).toInt(), isStatic = true, prog = true, cont = true) }
    }
}

@Composable
private fun MiniPreset(name: String) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val v: JsonObject = PRESETS[name]?.v ?: (ctl.D("myPresets") as? JsonObject)?.get(name)?.obj() ?: return
    val (w, h) = when (v["shape"].s()) { "Square" -> 22 to 22; "Poster" -> 16 to 24; else -> 30 to 18 }
    val shape = when (v["corner"].s()) { "Circle" -> CircleShape; "Pill" -> RoundedCornerShape(50); "Sharp" -> RoundedCornerShape(0); else -> RoundedCornerShape((v["radius"].i(12) / 4).u) }
    val cols = when {
        v["icon"].s() == "Mono" -> List(3) { Color(0x30FFFFFF) }
        v["icon"].s() == "Glass" -> listOf(Color(0x403F6CFF), Color(0x40E0467C), Color(0x4025C08F))
        v.at("e.duo").s() == "Accent" -> List(3) { look.acc }
        else -> listOf(Color(0xFF3F6CFF), Color(0xFFE0467C), Color(0xFF25C08F))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(5.u)) { cols.forEach { c -> Box(Modifier.size(w.u, h.u).clip(shape).background(c)) } }
}

@Composable
fun SettingsSearch(l: Layer) {
    val ctl = LocalCtl.current
    val res = remember(l) { SettingsModel.search(ctl, l.d["q"] as String) }
    CardBox("Results for \"${l.d["q"]}\"", "${res.size} settings found", 560) {
        androidx.compose.foundation.lazy.LazyColumn(Modifier.height(440.u)) {
            items(res.take(30).size) { k ->
                val r = res[k]
                SRow("sr$k", r.label, r.section, def = k == 0) { ctl.pop(); ctl.openSec(r.section, r.label) }
            }
            if (res.isEmpty()) item { Note("Try another word, like \"blur\" or \"PIN\".") }
        }
    }
}

@Composable private fun <T> remember(key: Any, f: () -> T): T = androidx.compose.runtime.remember(key) { f() }

