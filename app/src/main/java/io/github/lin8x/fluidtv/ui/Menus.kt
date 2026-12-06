package io.github.lin8x.fluidtv.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.KeyEvent as AKey
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import io.github.lin8x.fluidtv.FluidApp
import io.github.lin8x.fluidtv.feature.requestPerm
import io.github.lin8x.fluidtv.data.SWATCHES
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.js
import io.github.lin8x.fluidtv.data.l
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.data.strs
import io.github.lin8x.fluidtv.data.with
import io.github.lin8x.fluidtv.feature.wmo

@Suppress("UNCHECKED_CAST")
fun <T> Layer.cb(): T? = d["cb"] as? T

/** A menu card of plain rows: (label, action). */
@Composable
fun MenuCard(title: String, sub: String?, rows: List<Pair<String, () -> Unit>>, width: Int = 460, danger: Set<Int> = emptySet()) =
    CardBox(title, sub, width) {
        rows.forEachIndexed { k, (t, a) -> SRow("m$k", t, def = k == 0, danger = k in danger, onClick = a) }
    }

// ---------------------------------------------------------------- item and widget menus

@Composable
fun ItemMenu(l: Layer) {
    val ctl = LocalCtl.current
    val id = l.d["i"] as String; val ci = l.d["ci"]
    val it = ctl.item(id) ?: run { ctl.pop(); return }
    val c = (ci as? Int)?.let { ctl.cats().getOrNull(it) }
    val pinned = ctl.list("pins").contains(id)
    val isCat = c != null
    val more = l.d["more"] == true
    val rows = if (!more) buildList {
        add("Open" to "open"); add((if (pinned) "Remove from favourites" else "Add to favourites") to "pin")
        if (ci == "pin" || (isCat && c?.get("smart") == null)) add("Move" to "move")
        add("Edit icon and name" to "icon"); add("Add to category…" to "addcat")
        if (it.go == null) add("App info" to "info")
        add("More options…" to "more")
    } else buildList {
        add("Set as auto-start app" to "auto")
        if (it.src == "android") add((if (ctl.list("bgKeep").contains(id)) "Let Free up memory clear it" else "Keep running in background") to "keep")
        if (isCat && c?.get("smart") == null) add("Remove from ${c?.get("n").s()}" to "rm")
        add((if (ctl.list("hidden").contains(id)) "Unhide app" else "Hide app") to "hide")
        if (isCat) { add("Hide this row" to "hiderow"); add("Remove this row" to "delrow") }
        add("Tile size: ${ctl.ov(id)["span"].s("Normal")}" to "span")
        if (it.go == null) add((when (it.src) { "android" -> "Uninstall"; "web" -> "Remove web app"; else -> "Remove from FluidTV" }) to "un")
    }
    CardBox(ctl.nm(id), if (more) "More options" else it.kind) {
        rows.forEachIndexed { k, (t, a) -> SRow("m${if (more) "x" else ""}$k", t, def = k == 0, danger = a == "un") { ctl.itemAction(l, a) } }
    }
}

@Composable
fun WidgetMenu(l: Layer) {
    val ctl = LocalCtl.current
    val k = l.d["w"] as String
    val rows = buildList {
        add("Open" to "open")
        if (ctl.wd(k) == "Home row") { add("Move" to "move"); add("Put in the top bar" to "top") } else add("Put in the widget row" to "row")
        if (ctl.wd(k) != "Top area") add("Float in the top area" to "area")
        add("Remove from home" to "off"); add("All widget settings" to "set")
    }
    MenuCard(io.github.lin8x.fluidtv.data.WID[k]?.first ?: k, "Widget", rows.map { (t, a) -> t to { ctl.widgetAction(k, a) } })
}

@Composable
fun AddCat(l: Layer) {
    val ctl = LocalCtl.current
    val id = l.d["i"] as String
    CardBox("Add ${ctl.nm(id)} to…", "OK adds or removes") {
        ctl.cats().forEachIndexed { k, c ->
            if (c["smart"] == null) {
                val on = c["it"].strs().contains(id)
                SRow("ac$k", c["n"].s(), def = k == 0, onClick = { ctl.updateCat(k) { x -> x.with("it", js(if (on) x["it"].strs() - id else x["it"].strs() + id)) } }, right = { f -> Toggle(on, f) })
            }
        }
    }
}

@Composable
fun CatPick(l: Layer) {
    val ctl = LocalCtl.current
    CardBox(l.d["t"] as? String ?: "Pick a category", l.d["sub"] as? String) {
        ctl.cats().forEachIndexed { k, c -> if (c["smart"] == null) SRow("cp$k", c["n"].s(), def = k == 0) { ctl.pop(); l.cb<(Any) -> Unit>()?.invoke(k) } }
        SRow("cpn", "+ New category \"Photos\"") { ctl.pop(); l.cb<(Any) -> Unit>()?.invoke("new") }
    }
}

@Composable
fun NewCat() {
    val ctl = LocalCtl.current
    val o = listOf("Empty category", "Smart: Recently added", "Smart: Most used", "Smart: Games", "Smart: Recently used")
    MenuCard("New category", "Start empty, or let it fill itself", o.mapIndexed { k, t ->
        t to {
            ctl.pop()
            if (k == 0) ctl.push("kb", "t" to "Name the new category", "v" to "", "cb" to { n: String ->
                ctl.set("cats", ctl.cats() + js(mapOf("n" to n.trim().ifEmpty { "New category" }, "it" to emptyList<String>())).obj())
                ctl.cmCat = ctl.cats().lastIndex; ctl.toast("Added. Fill it from Categories.")
            }) else {
                val smart = listOf("", "Recently added", "Most used", "Games", "Recently used")[k]
                ctl.set("cats", ctl.cats() + js(mapOf("n" to smart, "it" to emptyList<String>(), "smart" to smart)).obj())
                ctl.cmCat = ctl.cats().lastIndex; ctl.toast("Added $smart")
            }
        }
    })
}

@Composable
fun CatMenu(l: Layer) {
    val ctl = LocalCtl.current
    val ci = l.d["c"] as Int
    val c = ctl.cats().getOrNull(ci) ?: run { ctl.pop(); return }
    val rows = listOf("Rename" to "ren", "Move up" to "up", "Move down" to "down", (if (c["off"].b()) "Show on home" else "Hide from home") to "off", "Remove" to "del")
    MenuCard(c["n"].s(), if (c["smart"] != null) "Smart category" else "${c["it"].strs().size} items", rows.map { (t, a) ->
        t to {
            ctl.pop()
            val cats = ctl.cats().toMutableList()
            when (a) {
                "ren" -> ctl.push("kb", "t" to "Rename category", "v" to c["n"].s(), "cb" to { n: String -> if (n.isNotBlank()) ctl.updateCat(ci) { it.with("n", js(n.trim())) } })
                "up", "down" -> { val j = ci + if (a == "up") -1 else 1; if (j in cats.indices) { val t = cats[ci]; cats[ci] = cats[j]; cats[j] = t; ctl.set("cats", cats); ctl.cmCat = j } }
                "off" -> ctl.updateCat(ci) { it.with("off", js(if (c["off"].b()) 0 else 1)) }
                "del" -> { val all = ctl.cats(); ctl.set("cats", all.filterIndexed { k, _ -> k != ci }); ctl.cmCat = (ci - 1).coerceAtLeast(0); ctl.undoable("Removed ${c["n"].s()}") { ctl.set("cats", all) } }
            }
        }
    }, danger = setOf(4))
}

// ---------------------------------------------------------------- app picker

@Composable
fun AppPick(l: Layer) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val one = l.d["one"] == true
    @Suppress("UNCHECKED_CAST") val sel = (l.d["sel"] as? List<String>) ?: emptyList()
    val sys = l.d["sys"] == true
    val list = remember(ctl.items) { ctl.items.values.filter { (it.go == null || sys) }.sortedBy { ctl.nm(it.id).lowercase() }.map { it.id } }
    Box(Modifier.fillMaxSize().background(look.tbg.copy(alpha = .97f))) {
        Header(l.d["t"] as? String ?: "Pick apps", (l.d["sub"] as? String ?: "") + if (one) "" else " · OK ticks or unticks · Back when done")
        Row(Modifier.padding(start = 64.u, top = 120.u), horizontalArrangement = Arrangement.spacedBy(10.u)) {
            Chip("‹ ${if (one) "Cancel" else "Done"}", "apb") { ctl.back() }
            if (l.d["off"] == true) Chip("Off", "apoff", cur = sel.isEmpty()) { ctl.pop(); l.cb<(String?) -> Unit>()?.invoke(null) }
        }
        LazyVerticalGrid(GridCells.Adaptive(200.u), Modifier.padding(top = 170.u), contentPadding = PaddingValues(start = 64.u, end = 64.u, bottom = 60.u),
            horizontalArrangement = Arrangement.spacedBy(24.u), verticalArrangement = Arrangement.spacedBy(20.u)) {
            items(list, key = { it }) { id ->
                val on = sel.contains(id)
                Tile(id, null, key = "ap$id", w0 = 180, h0 = 101, picked = on, nameAlways = true, def = id == list.first(),
                    onClick = {
                        if (one) { ctl.pop(); l.cb<(String?) -> Unit>()?.invoke(id) }
                        else l.d["sel"] = if (on) sel - id else sel + id
                    }, onMenu = {})
            }
        }
    }
}

// ---------------------------------------------------------------- keyboard

@Composable
fun Keyboard(l: Layer) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val num = l.d["num"] == true; val mask = l.d["mask"] == true; val url = l.d["url"] == true
    val max = (l.d["max"] as? Int) ?: if (num) 12 else 300
    var v by remember { mutableStateOf(l.d["v"] as? String ?: "") }
    var sym by remember { mutableStateOf(false) }; var cap by remember { mutableStateOf(false) }
    fun done() { ctl.pop(); l.cb<(String) -> Unit>()?.invoke(v) }
    fun type(s: String) { if (v.length < max) v = (v + s).take(max); l.d["v"] = v }
    ctl.kbInput = { s -> if (s == "\b") v = v.dropLast(1) else if (s == "\n") done() else type(s) }
    val rows: List<List<Pair<String, String>>> = if (num) listOf("123", "456", "789").map { r -> r.map { "$it" to "$it" } } +
        listOf(listOf("⌫" to "bs", "0" to "0", (l.d["ok"] as? String ?: "Done") to "ok"))
    else {
        val base = if (sym) listOf("1234567890", "!@#$%&*()?", "-_=+[]{};'", "\",<>\\|~^`€") else listOf("1234567890", "qwertyuiop", "asdfghjkl@", "zxcvbnm./:")
        base.map { r -> r.map { ch -> val c = if (cap && !sym) ch.uppercaseChar() else ch; "$c" to "$c" } } +
            listOf(buildList {
                add((if (sym) "ABC" else "#+=") to "sym"); add("⇧" to "shift"); add("Space" to " ")
                if (url) add(".com" to ".com"); add("⌫" to "bs"); add((l.d["ok"] as? String ?: "Done") to "ok")
            })
    }
    CardBox(l.d["t"] as? String ?: "", null, if (num) 460 else 780) {
        Box(Modifier.padding(horizontal = 16.u).fillMaxWidth().height(60.u).clip(RoundedCornerShape(14.u)).background(look.card)
            .border(2.dp, look.acc, RoundedCornerShape(14.u)).padding(horizontal = 18.u), contentAlignment = Alignment.CenterStart) {
            T((if (mask) "•".repeat(v.length) else v) + "▏", 24, 600)
        }
        Spacer(Modifier.height(14.u))
        Column(
            Modifier.padding(horizontal = 16.u).onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val ne = e.nativeKeyEvent
                when {
                    ne.keyCode == AKey.KEYCODE_DEL -> { v = v.dropLast(1); true }
                    ne.keyCode == AKey.KEYCODE_ENTER && ne.device?.isVirtual == false && ne.source and android.view.InputDevice.SOURCE_KEYBOARD != 0 && ne.isPrintingKey.not() && ne.keyCharacterMap?.keyboardType == android.view.KeyCharacterMap.FULL -> { done(); true }
                    ne.isPrintingKey && ne.keyCharacterMap?.keyboardType == android.view.KeyCharacterMap.FULL -> { val ch = ne.unicodeChar; if (ch != 0 && (!num || ch.toChar().isDigit())) type(ch.toChar().toString()); true }
                    else -> false
                }
            },
            verticalArrangement = Arrangement.spacedBy(8.u),
        ) {
            var idx = 0
            rows.forEachIndexed { ri, r ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.u)) {
                    r.forEach { (label, act) ->
                        val k = idx++
                        val wide = when (act) { " " -> if (url) 3f else 4f; "ok" -> if (num) 1f else 2f; "sym" -> 2f; else -> 1f }
                        Key(label, "k$k", Modifier.width((if (num) 128 else 62).u * wide + 8.u * (wide - 1)), def = label == "5" || (k == 11 && !num),
                            on = act == "shift" && cap) {
                            when (act) {
                                "ok" -> done(); "bs" -> v = v.dropLast(1); "sym" -> sym = !sym; "shift" -> cap = !cap
                                else -> type(act)
                            }
                        }
                    }
                }
            }
        }
        T("You can also type with a keyboard or your paired phone.", 14, 500, look.tmut, Modifier.padding(start = 16.u, top = 14.u))
    }
}

@Composable
private fun Key(label: String, key: String, m: Modifier, def: Boolean = false, on: Boolean = false, onClick: () -> Unit) {
    val look = LocalLook.current
    var f by remember { mutableStateOf(false) }
    Box(m.scale(focusScale(f, 1.08f)).tv(key, onClick, def = def, onFocus = { f = it }).height(54.u).clip(RoundedCornerShape(12.u))
        .background(if (f) look.sel else if (on) look.card2 else look.card), contentAlignment = Alignment.Center) {
        T(label, 20, 700, if (f) look.selfg else look.tfg)
    }
}

// ---------------------------------------------------------------- choice

@Composable
fun Choice(l: Layer) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    @Suppress("UNCHECKED_CAST") val opts = l.d["opts"] as List<Triple<String, String, String?>>
    val cur = l.d["cur"] as? String
    CardBox(l.d["t"] as? String, l.d["sub"] as? String, 560) {
        opts.forEachIndexed { k, (v, desc, g) ->
            SRow("ch$k", v + if (v == cur) "  · Current" else "", desc, def = if (cur != null) v == cur else k == 0, glyph = g) {
                ctl.pop(); l.cb<(String) -> Unit>()?.invoke(v)
            }
        }
        if (opts.isEmpty()) Note("Nothing left to pick.")
    }
}

// ---------------------------------------------------------------- app info

@Composable
fun AppInfo(l: Layer) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val id = l.d["i"] as String
    val it = ctl.item(id) ?: run { ctl.pop(); return }
    val pi = remember(id) { it.pkg?.let { p -> runCatching { ctl.ctx.packageManager.getPackageInfo(p, android.content.pm.PackageManager.GET_PERMISSIONS) }.getOrNull() } }
    val last = ctl.S["recent"].obj()[id].l()
    val rows = listOf(
        "Version" to (pi?.versionName ?: if (it.src == "web") "Web app" else "FluidTV"),
        "Installed" to (pi?.firstInstallTime?.let { t -> ago(t) } ?: "—"),
        "Last opened" to (if (last > 0) ago(last) else "—"),
        "Runs in background" to (if (ctl.list("bgKeep").contains(id)) "Kept" else "When Android allows"),
        "Permissions" to (pi?.requestedPermissions?.size?.let { n -> "$n requested" } ?: if (it.src == "web") "Network only" else "None"),
        "Package" to (it.pkg ?: it.url ?: it.id),
    )
    CardBox(null, null, 780) {
        Row(Modifier.padding(horizontal = 16.u), horizontalArrangement = Arrangement.spacedBy(24.u)) {
            Tile(id, null, w0 = 200, h0 = 113, isStatic = true)
            Column {
                T(ctl.nm(id), 26, 800); T(it.kind + if (ctl.nm(id) != it.name) " · originally ${it.name}" else "", 15, 500, look.tmut)
                Spacer(Modifier.height(10.u))
                rows.chunked(2).forEach { pair ->
                    Row { pair.forEach { (a, b) -> Column(Modifier.width(250.u).padding(bottom = 8.u)) { T(a, 13, 600, look.tmut); T(b, 16, 700) } } }
                }
            }
        }
        Spacer(Modifier.height(12.u))
        Row(Modifier.padding(horizontal = 16.u), horizontalArrangement = Arrangement.spacedBy(10.u)) {
            Btn("Open", "ai0", def = true) { ctl.clearL(); ctl.openItem(it) }
            if (it.pkg != null) Btn("Android app settings", "ai1") { ctl.openAndroidSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${it.pkg}")) }
            Btn("Edit icon and name", "ai2") { ctl.pop(); ctl.push("icon", "i" to id) }
            Btn(when (it.src) { "android" -> "Uninstall"; "web" -> "Remove web app"; else -> "Remove" }, "ai3") { ctl.clearL(); ctl.uninstall(id) }
        }
        T("Clear cache and Force stop are in Android app settings. Android does not let a home screen do them directly.", 13, 500, look.tmut, Modifier.padding(16.u), lines = 2)
    }
}

// ---------------------------------------------------------------- icon editor

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IconEditor(l: Layer) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val id = l.d["i"] as String
    val it = ctl.item(id) ?: run { ctl.pop(); return }
    val o = ctl.ov(id)
    val tl = tileLook(ctl, look, it)
    CardBox("Edit icon and name", "Pick a built-in style, any symbol and colour, an icon pack, or your own photo, and give it any name or text.", 1120) {
        Row(Modifier.padding(horizontal = 16.u), horizontalArrangement = Arrangement.spacedBy(28.u)) {
            Column(Modifier.width(300.u)) {
                Tile(id, null, w0 = if (look.shape == "Poster") 130 else if (look.shape == "Square") 170 else 240, h0 = if (look.shape == "Poster") 195 else if (look.shape == "Square") 170 else 135, isStatic = true)
                Spacer(Modifier.height(14.u)); T(ctl.nm(id), 18, 700)
                Spacer(Modifier.height(12.u))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.u), verticalArrangement = Arrangement.spacedBy(8.u)) {
                    Chip(if (o["img"] != null) "Change photo…" else "Choose a photo…", "img", def = true) {
                        ctl.push("imgpick", "cb" to { p: String -> ctl.setOv(id, "img", p) })
                    }
                    if (o["img"] != null) Chip("Clear photo", "clr") { ctl.setOv(id, "img", null) }
                    Chip("Name", "ren") { ctl.push("kb", "t" to "Rename ${ctl.nm(id)}", "v" to ctl.nm(id), "cb" to { n: String -> if (n.isNotBlank()) ctl.setOv(id, "n", n.trim()) }) }
                    Chip("Text on tile", "lt") { ctl.push("kb", "t" to "Text on the tile (leave empty for none)", "v" to (o["lt"].s()), "cb" to { n: String -> ctl.setOv(id, "lt", n.trim().ifEmpty { null }) }) }
                    if (it.pkg != null) Chip("Icon pack…", "pk") { ctl.pickIconPack(id) }
                    Chip("Reset", "rst") { ctl.setKeys(listOf("ov", id), null) }
                }
            }
            LazyColumn(Modifier.heightIn(max = 520.u)) {
                item { Group("Style") {
                    listOf("Default", "Original", "Tinted", "Mono", "Glass", "Outline", "Pastel").forEach { s ->
                        Chip(s, "st$s", cur = (o["st"].s("Default")) == s) { ctl.setOv(id, "st", if (s == "Default") null else s) }
                    }
                } }
                item { Group("Colour") {
                    SWATCHES.forEachIndexed { k, (c1, c2) ->
                        Swatch("sw$k", Brush.linearGradient(listOf(Color(c2), Color(c1))), tl.c1 == Color(c1)) { ctl.setOv(id, "c1", c1.toString()); ctl.setOv(id, "c2", c2.toString()) }
                    }
                } }
                item { Group("Symbol") {
                    GLYPH_SRC.keys.filter { it !in setOf("user", "info", "updown", "sun", "album", "undo") }.forEach { g ->
                        GlyphPick("g$g", g, tl.glyph == g) { ctl.setOv(id, "g", g) }
                    }
                } }
                item { Group("Artwork") {
                    listOf("None", "Stripes", "Burst", "Waves", "Dots", "Mesh").forEach { a -> Chip(a, "ar$a", cur = tl.art == a) { ctl.setOv(id, "art", a) } }
                } }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Group(t: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(bottom = 14.u)) {
        T(t, 15, 700, LocalLook.current.tmut, Modifier.padding(bottom = 8.u))
        FlowRow(Modifier.width(720.u), horizontalArrangement = Arrangement.spacedBy(8.u), verticalArrangement = Arrangement.spacedBy(8.u)) { content() }
    }
}

@Composable
private fun Swatch(key: String, b: Brush, cur: Boolean, onClick: () -> Unit) {
    val look = LocalLook.current
    var f by remember { mutableStateOf(false) }
    Box(Modifier.scale(focusScale(f, 1.15f)).tv(key, onClick, onFocus = { f = it }).size(44.u).clip(CircleShape).background(b)
        .then(if (f || cur) Modifier.border(3.u, if (f) look.ring else look.tfg, CircleShape) else Modifier))
}

@Composable
private fun GlyphPick(key: String, g: String, cur: Boolean, onClick: () -> Unit) {
    val look = LocalLook.current
    var f by remember { mutableStateOf(false) }
    Box(Modifier.scale(focusScale(f, 1.15f)).tv(key, onClick, onFocus = { f = it }).size(48.u).clip(RoundedCornerShape(10.u))
        .background(if (f) look.sel else if (cur) look.card2 else look.card), contentAlignment = Alignment.Center) {
        Glyph(g, Modifier.size(28.u), if (f) look.selfg else look.tfg)
    }
}

// ---------------------------------------------------------------- small panels

@Composable
fun BtList() {
    val ctl = LocalCtl.current; val look = LocalLook.current; val live = FluidApp.app.live
    val L = live.bt.sortedBy { if (it.battery < 0) 999 else it.battery }
    Side("Bluetooth", "${L.size} connected · lowest battery first") {
        itemsIndexed(L) { k, x ->
            SRow("bt$k", x.name, x.kind + if (x.battery in 0..20) " · charge soon" else "", def = k == 0, glyph = x.glyph,
                onClick = { ctl.toast("${x.name} · ${x.kind}" + if (x.battery >= 0) " · ${x.battery}% battery" else "") }, right = {
                if (x.battery >= 0) T("${x.battery}%", 17, 800, if (x.battery <= 20) Color(0xFFFF6B6B) else LocalFg.current)
            })
        }
        if (L.isEmpty()) item { Note("Nothing is connected. Pair controllers, headphones and keyboards in Android settings.") }
        item { SRow("btadd", "Pair a new device", glyph = "bt", def = L.isEmpty()) { ctl.openAndroidSettings(Settings.ACTION_BLUETOOTH_SETTINGS) } }
        item { SRow("btnet", "See them in Network › Devices") { ctl.netTab = 2; ctl.clearL(); ctl.go("network") } }
        item { SRow("btset", "Widget settings") { ctl.clearL(); ctl.openSec("Widgets") } }
    }
}

@Composable
fun WeatherCard() {
    val ctl = LocalCtl.current; val look = LocalLook.current; val live = FluidApp.app.live
    val w = live.weather
    val unit = if (ctl.str("unit", "°F") == "°F") "mph" else "km/h"
    CardBox("Weather", if (w != null) "${w.city} · from Open-Meteo, only your city is sent" else (live.weatherErr ?: "Loading…"), 820) {
        if (w != null) Row(Modifier.padding(horizontal = 16.u), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(40.u)) {
            Column { T("${w.temp}°", 72, 800, look.clk); T("${wmo(w.code).first} · feels like ${w.feels}° · wind ${w.wind} $unit", 15, 500, look.tmut) }
            Row(horizontalArrangement = Arrangement.spacedBy(22.u)) {
                w.days.forEach { (d, code, hl) -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    T(d, 15, 600, look.tmut); Glyph(wmo(code).second, Modifier.size(30.u).padding(vertical = 4.u)); T("${hl.first}°", 17, 800); T("${hl.second}°", 15, 500, look.tmut)
                } }
            }
        }
        Spacer(Modifier.height(16.u))
        Row(Modifier.padding(horizontal = 16.u), horizontalArrangement = Arrangement.spacedBy(10.u)) {
            Btn("Close", "wxc", def = true) { ctl.pop() }
            Btn("Change city", "wxl") { ctl.push("kb", "t" to "Your city", "v" to ctl.D("loc").s(), "cb" to { v: String -> if (v.isNotBlank()) { ctl.set("D.loc", v.trim()); live.refreshWeather(true) } }) }
            Btn("Refresh", "wxr") { live.refreshWeather(true) }
        }
    }
}

@Composable
fun NotifPanel() {
    val ctl = LocalCtl.current; val look = LocalLook.current; val live = FluidApp.app.live
    val hide = ctl.bool("hideNotif")
    val access = io.github.lin8x.fluidtv.service.NotifListener.instance != null
    Side("Notifications", "From your TV apps and FluidTV" + if (hide) " · message text hidden" else "") {
        item { SRow("ndnd", "Do not disturb", def = live.notes.isEmpty(), onClick = { ctl.set("dnd", if (ctl.bool("dnd")) 0 else 1) }, right = { f -> Toggle(ctl.bool("dnd"), f) }) }
        if (!access) item { SRow("nacc", "Allow notification access", "Android needs this before FluidTV can show your apps' notifications.") { ctl.requestPerm("notif") } }
        itemsIndexed(live.notes.toList(), key = { _, n -> n.key }) { k, n ->
            var f by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().tv("nc${n.key}", {
                live.removed(n.key); io.github.lin8x.fluidtv.service.NotifListener.instance?.dismiss(n.key)
                runCatching { n.intent?.send() }.onFailure { ctl.toast("Opening ${n.app}") }
            }, onMenu = { live.removed(n.key); io.github.lin8x.fluidtv.service.NotifListener.instance?.dismiss(n.key) }, def = k == 0, onFocus = { f = it })
                .clip(RoundedCornerShape(16.u)).background(if (f) look.sel else look.card).padding(14.u),
                horizontalArrangement = Arrangement.spacedBy(14.u)) {
                NoteIcon(n, 44)
                Column {
                    val fg = if (f) look.selfg else look.tfg
                    T("${n.app} · ${ago(n.time).lowercase()}", 13, 600, fg.copy(alpha = .75f))
                    T(if (hide) "New notification" else n.title, 17, 700, fg)
                    T(if (hide) "Open to read" else n.text, 15, 500, fg.copy(alpha = .85f), lines = 3)
                }
            }
            Spacer(Modifier.height(10.u))
        }
        if (live.notes.isEmpty() && access) item { Note("All caught up.") }
        if (live.notes.isNotEmpty()) item {
            SRow("nclr", "Clear all") {
                val old = live.notes.toList(); live.notes.clear(); io.github.lin8x.fluidtv.service.NotifListener.instance?.dismissAll()
                ctl.toast("Cleared")
            }
        }
        item { Note("Menu on a notification dismisses it.") }
    }
}

@Composable
fun QuickPanel() {
    val ctl = LocalCtl.current; val look = LocalLook.current; val live = FluidApp.app.live
    val conn = remember { live.connection() }
    data class Q(val g: String, val t: String, val s: String, val on: Boolean, val a: () -> Unit)
    val all = listOf(
        Q("wifi", "Wi-Fi", conn.first, true) { ctl.openAndroidSettings(Settings.ACTION_WIFI_SETTINGS) },
        Q("speaker", "Sound", "Output", false) { ctl.openAndroidSettings(Settings.ACTION_SOUND_SETTINGS) },
        Q("moon", "Sleep timer", ctl.sleepLabel(), ctl.sleepAt > 0) { ctl.cycleSleep() },
        Q("bell", "Do not disturb", if (ctl.bool("dnd")) "On" else "Off", ctl.bool("dnd")) { ctl.set("dnd", if (ctl.bool("dnd")) 0 else 1) },
        Q("onion", "Secure connection", secName(ctl), ctl.D("sec").b()) { ctl.toggleSecure() },
        Q("power", "Wake PC", ctl.D("pc.name").s().ifEmpty { "Not set" }, false) { wakePc(ctl) },
        Q("updown", "Network", "%.1f Mb/s".format(live.netDown.last()), false) { ctl.clearL(); ctl.go("network") },
        Q("user", "Profiles", ctl.P0.n, false) { ctl.clearL(); ctl.push("who") },
        Q("lock", "Lock now", ctl.pwName(), false) { if (ctl.hasPin()) ctl.lockNow() else ctl.toast("Set a ${ctl.pwName()} first in Settings › Lock") },
        Q("image", "Screenshot", "Files › ${ctl.D("stDir.shots").s()}", false) { ctl.clearL(); ctl.later(300) { ctl.screenshot() } },
        Q("rec", if (ctl.recOn) "Stop recording" else "Record screen", if (ctl.recOn) "Recording" else ctl.D("recQ").s(), ctl.recOn) { ctl.clearL(); ctl.toggleRecording() },
        Q("gear", "Settings", "", false) { ctl.clearL(); ctl.openSet() },
    )
    val q = if (ctl.decoy) all.filter { it.t in setOf("Wi-Fi", "Sound", "Sleep timer", "Do not disturb", "Settings", "Screenshot") } else all
    Box(Modifier.fillMaxSize()) {
        Scrim()
        Column(Modifier.fillMaxWidth().background(look.tbg.copy(alpha = .96f)).padding(start = 52.u, end = 52.u, top = 28.u, bottom = 30.u)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(14.u)) {
                T("Quick panel", 28, 800); T("${clockText(ctl, live.minute)} · ${todayText(live.minute)}", 16, 600, look.tmut)
            }
            Spacer(Modifier.height(18.u))
            FlowRowCompat(q.size) { k ->
                val x = q[k]
                var f by remember { mutableStateOf(false) }
                Column(Modifier.scale(focusScale(f)).tv("q$k", x.a, def = k == 0, onFocus = { f = it }).size(156.u, 112.u).clip(RoundedCornerShape(20.u))
                    .background(if (f) look.sel else if (x.on) look.acc.copy(alpha = .35f) else look.card).padding(horizontal = 16.u, vertical = 14.u),
                    verticalArrangement = Arrangement.SpaceBetween) {
                    Glyph(x.g, Modifier.size(26.u), if (f) look.selfg else look.tfg)
                    Column { T(x.t, 15, 700, if (f) look.selfg else look.tfg); T(x.s, 13, 500, (if (f) look.selfg else look.tmut), lines = 1) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FlowRowCompat(n: Int, gap: Int = 14, content: @Composable (Int) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(gap.u), verticalArrangement = Arrangement.spacedBy(gap.u)) { repeat(n) { content(it) } }

@Composable
fun SearchResults(l: Layer) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val q = (l.d["q"] as String).lowercase()
    val apps = remember(q) { ctl.items.values.filter { ctl.vis(it.id) && ctl.nm(it.id).lowercase().contains(q) }.take(8).map { it.id } }
    val sets = remember(q) { SettingsModel.search(ctl, q).take(8) }
    Box(Modifier.fillMaxSize().background(look.tbg.copy(alpha = .97f))) {
        Header("\"${l.d["q"]}\"", "Apps, settings and the web")
        LazyColumn(Modifier.padding(top = 130.u), contentPadding = PaddingValues(start = 64.u, end = 64.u, bottom = 60.u)) {
            if (apps.isNotEmpty()) {
                item { T("Apps", 19, 700, look.rowt) }
                item {
                    androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(vertical = 20.u), horizontalArrangement = Arrangement.spacedBy(24.u)) {
                        items(apps, key = { it }) { id -> Tile(id, null, key = "u$id", def = id == apps.first(), onClick = { ctl.clearL(); ctl.item(id)?.let(ctl::openItem) }) }
                    }
                }
            }
            if (sets.isNotEmpty()) {
                item { T("Settings", 19, 700, look.rowt) }
                itemsIndexed(sets) { k, r -> Box(Modifier.width(640.u)) { SRow("us$k", r.label, r.section, def = apps.isEmpty() && k == 0) { ctl.clearL(); ctl.openSec(r.section, r.label) } } }
            }
            if (ctl.D("br.on").b()) item {
                Box(Modifier.width(640.u).padding(top = 10.u)) {
                    SRow("uw", "Search the web for \"${l.d["q"]}\"", "${ctl.D("br.engine").s()} in FluidTV Browser", def = apps.isEmpty() && sets.isEmpty()) {
                        ctl.clearL(); ctl.openWeb(searchUrl(ctl, l.d["q"] as String))
                    }
                }
            }
        }
    }
}

fun searchUrl(ctl: Ctl, q: String): String {
    val e = Uri.encode(q)
    return when (ctl.D("br.engine").s()) {
        "Startpage" -> "https://www.startpage.com/do/search?q=$e"; "Brave Search" -> "https://search.brave.com/search?q=$e"
        "Google" -> "https://www.google.com/search?q=$e"; else -> "https://duckduckgo.com/?q=$e"
    }
}

@Composable
fun PhotoView(l: Layer) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        (l.d["src"] as? String)?.let { UserImage(it, Modifier.fillMaxSize(), androidx.compose.ui.layout.ContentScale.Fit) }
    }
}

