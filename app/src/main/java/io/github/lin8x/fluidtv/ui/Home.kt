package io.github.lin8x.fluidtv.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import io.github.lin8x.fluidtv.FluidApp
import io.github.lin8x.fluidtv.data.Item
import io.github.lin8x.fluidtv.data.WID
import io.github.lin8x.fluidtv.data.l
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.s

@Composable
fun HomeScreen() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    if (ctl.cur == null || ctl.item(ctl.cur) == null) ctl.homeCats().firstOrNull()?.it?.firstOrNull()?.let { ctl.cur = it }
    // "Nothing selected" (Left past the first tile): everything stays, nothing is focused.
    Box(Modifier.fillMaxSize()) {
        when (ctl.str("mode", "Fluid")) {
            "X" -> XMode(); "P" -> PMode(); "S" -> SMode(); else -> FluidMode()
        }
    }
}

/** Description under the title: what the app is, and when you last used it. */
fun heroDesc(ctl: Ctl, it: Item): String {
    if (it.src != "android") return it.desc
    val t = ctl.S["recent"].obj()[it.id].l()
    return if (t > 0) "Last opened ${ago(t).lowercase()}" + (if (it.game) " · Game" else "") else it.desc
}

/** Left/Right handling shared by all home tiles: move mode, then "just the wallpaper". */
fun tileLR(ctl: Ctl, ci: Any?, id: String, index: Int): (Int) -> Boolean = { d ->
    val m = ctl.mv
    when {
        m != null && !m.w && m.ci == ci && ctl.ciList(ci).getOrNull(m.ix) == id -> { ctl.moveStep(d); true }
        d < 0 && index == 0 && ctl.bool("peek") && !ctl.decoy && ctl.layers.isEmpty() -> { ctl.peek = true; true }
        else -> false
    }
}

/**
 * The one left inset every Home row uses (app rows, favourites, widgets, row titles), in dp. Rows
 * scroll with the same padding on both sides, so tiles and widgets share one vertical edge.
 */
const val HOME_INSET = 64

/**
 * How a Home row scrolls to the focused tile: not at all while it fits between the insets. When it
 * would go past the right inset, the row moves by whole tiles ([gap] apart), so the leftmost visible
 * tile always sits exactly on the left inset, never half cut off; going back, the first tile returns
 * to exactly the inset. Pure, for the unit test.
 */
fun rowScrollDistance(offset: Float, size: Float, container: Float, inset: Float, gap: Float = 0f): Float {
    if (offset < inset) return offset - inset
    val pitch = size + gap
    val room = container - 2 * inset - size // how far right of the inset the tile may sit
    if (room < 0f || pitch <= 0f) return offset - inset
    if (offset + size <= container - inset + .5f) {
        // Inside the insets. At rest tiles sit on the grid (inset + whole tiles); off the grid means a
        // slide is still under way (Compose asks again every frame), so finish it on the grid.
        val rem = (offset - inset) % pitch
        return if (rem < 1f || rem > pitch - 1f) 0f else rem
    }
    val k = kotlin.math.floor(room / pitch) // whole tiles that fit to its left
    return offset - (inset + k * pitch)
}

@Composable
private fun rowBring(insetDp: Int, gapDp: Int): androidx.compose.foundation.gestures.BringIntoViewSpec {
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { insetDp.u.toPx() }
    val gpx = with(androidx.compose.ui.platform.LocalDensity.current) { gapDp.u.toPx() }
    val ms = LocalLook.current.dur2Ms
    return remember(px, gpx, ms) {
        object : androidx.compose.foundation.gestures.BringIntoViewSpec {
            @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
            override val scrollAnimationSpec: androidx.compose.animation.core.AnimationSpec<Float> =
                if (ms == 0) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween(ms, easing = androidx.compose.animation.core.FastOutSlowInEasing)
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = rowScrollDistance(offset, size, containerSize, px, gpx)
        }
    }
}

/**
 * A Home row: [HOME_INSET] on both sides, scrolls only to keep the focused tile inside the insets,
 * and slides back to its first tile when focus leaves it, so rows you aren't in all line up.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun HomeRow(st: androidx.compose.foundation.lazy.LazyListState, top: Int, bottom: Int, gap: Int, modifier: Modifier = Modifier, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    val ctl = LocalCtl.current
    var had by remember { mutableStateOf(false) }
    var focusedIn by remember { mutableStateOf(false) }
    LaunchedEffect(focusedIn) { if (!focusedIn && had && ctl.mv == null) st.animateScrollToItem(0) }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides rowBring(HOME_INSET, gap)) {
        androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth()) {
            // Room after the last tile, so the row can always stop on a whole tile (the leftmost one
            // on the inset) instead of being held back by the end of the row with a half tile showing.
            val end = maxOf(HOME_INSET.u, maxWidth - (HOME_INSET * 2).u)
            // Once scrolled, the tile before the first whole one would peek into the margin as a cut-off
            // sliver: hide what's left of the inset (minus room for the focused tile's ring).
            val scrolled by remember { androidx.compose.runtime.derivedStateOf { st.firstVisibleItemIndex > 0 || st.firstVisibleItemScrollOffset > 0 } }
            val edge = with(androidx.compose.ui.platform.LocalDensity.current) { (HOME_INSET - 20).u.toPx() }
            LazyRow(
                Modifier.fillMaxWidth()
                    .drawWithContent { if (scrolled) clipRect(left = edge, top = -size.height, bottom = size.height * 2) { this@drawWithContent.drawContent() } else drawContent() }
                    .focusRestorer().onFocusChanged { focusedIn = it.hasFocus; if (it.hasFocus) had = true }
                    .semantics { testTagsAsResourceId = true }.testTag("homerow"), st,
                contentPadding = PaddingValues(start = HOME_INSET.u, end = end, top = top.u, bottom = bottom.u),
                horizontalArrangement = Arrangement.spacedBy(gap.u), verticalAlignment = Alignment.Top, content = content,
            )
        }
    }
}

@Composable
fun TileRow(r: Row, top: Int, bottom: Int, gap: Int, tile: @Composable (Int, String) -> Unit) {
    val ctl = LocalCtl.current
    val st = rememberLazyListState()
    HomeRow(st, top, bottom, gap) { itemsIndexed(r.it, key = { _, id -> id }) { k, id -> tile(k, id) } }
    // Keep the moving tile on screen.
    LaunchedEffect(ctl.mv) { val m = ctl.mv; if (m != null && !m.w && m.ci == r.ci) st.animateScrollToItem((m.ix - 1).coerceAtLeast(0)) }
}

/** The rows and the widget row, in the order the settings ask for. */
@Composable
fun HomeRows(hc: List<Row>, top: Int, padTop: Int, padBottom: Int, gap: Int, wCard: Pair<Int, Int>, tile: @Composable (Row, Int, Int, String) -> Unit) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val wr = ctl.wOrder().filter { ctl.wd(it) == "Home row" && ctl.wOK(it) }
    data class Sec(val key: String, val row: Row?)
    val secs = buildList {
        val wpos = ctl.str("wPos", "After favourites")
        if (wr.isNotEmpty() && wpos == "Top") add(Sec("wrow", null))
        hc.forEachIndexed { r, c ->
            add(Sec("r${c.ci}", c))
            if (wr.isNotEmpty() && wpos == "After favourites" && r == 0) add(Sec("wrow", null))
        }
        if (wr.isNotEmpty() && (wpos == "Bottom" || (wpos == "After favourites" && hc.isEmpty()))) add(Sec("wrow", null))
    }
    val st = rememberLazyListState()
    var focusedSec by remember { mutableIntStateOf(-1) }
    LaunchedEffect(focusedSec) { if (focusedSec >= 0) st.animateScrollToItem(focusedSec) }
    LazyColumn(Modifier.fillMaxSize().padding(top = top.u), st, contentPadding = PaddingValues(bottom = 400.u)) {
        itemsIndexed(secs, key = { _, s -> s.key }) { si, s ->
            Column(Modifier.onFocusChanged { if (it.hasFocus) focusedSec = si }) {
                if (s.row == null) {
                    if (look.rowt_) T("Widgets", 19, 700, look.rowt, Modifier.padding(start = HOME_INSET.u))
                    HomeRow(rememberLazyListState(), padTop, padBottom, gap) {
                        itemsIndexed(wr, key = { _, k -> k }) { _, k ->
                            WidgetCard(k, wCard.first, wCard.second, moving = ctl.mv?.let { it.w && ctl.wOrder().getOrNull(it.ix) == k } == true)
                        }
                    }
                } else {
                    if (look.rowt_) T(s.row.n, 19, 700, look.rowt, Modifier.padding(start = HOME_INSET.u))
                    TileRow(s.row, padTop, padBottom, gap) { k, id -> tile(s.row, si, k, id) }
                }
            }
        }
    }
}

/** Top-area widgets floating over the wallpaper. */
@Composable
fun AreaWidgets(modifier: Modifier = Modifier, w: Int = 220, h: Int = 130) {
    val ctl = LocalCtl.current
    val ks = ctl.wOrder().filter { ctl.wd(it) == "Top area" && ctl.wOK(it) }
    if (ks.isEmpty()) return
    LazyRow(modifier.focusRestorer(), horizontalArrangement = Arrangement.spacedBy(16.u)) {
        itemsIndexed(ks, key = { _, k -> k }) { _, k -> WidgetCard(k, w, h) }
    }
}

// ---------------------------------------------------------------- Fluid

@Composable
fun FluidMode() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val hc = ctl.homeCats()
    val heroH = when (ctl.str("hero", "Large")) { "Small" -> 260; "Off" -> 0; else -> 400 }
    Box(Modifier.fillMaxSize()) {
        if (heroH > 0) Hero(heroH) else Spacer(Modifier.height(84.u))
        Box(Modifier.fillMaxWidth().padding(top = 26.u, end = 52.u), contentAlignment = Alignment.TopEnd) { TopWidgets() }
        if (hc.isEmpty()) EmptyHome(Modifier.padding(top = (if (heroH > 0) heroH else 120).u))
        HomeRows(hc, if (heroH > 0) heroH - 34 else 84, 22, 18, 28, 240 to 140) { r, _, k, id ->
            Tile(id, r.ci, prog = true, cont = r.smart == "Recently used", onLR = tileLR(ctl, r.ci, id, k), def = r == hc.firstOrNull() && k == 0)
        }
    }
}

@Composable
fun EmptyHome(m: Modifier) {
    val ctl = LocalCtl.current
    Column(m.padding(start = HOME_INSET.u)) {
        T(if (ctl.repo.loaded.value) "Nothing on your home screen yet" else "Finding your apps…", 22, 700)
        T("Press Menu on any app in All apps to add it to a row, or open Customize.", 16, 500, LocalLook.current.tmut)
        Spacer(Modifier.height(16.u))
        Row(horizontalArrangement = Arrangement.spacedBy(12.u)) {
            Btn("All apps", "e_apps", def = true) { ctl.go("apps") }
            Btn("Customize", "e_cats") { ctl.go("cats") }
        }
    }
}

/** The hero's colour wash and artwork: follows the app focus rests on, in its own layer. */
@Composable
private fun BoxScope.HeroBack() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val it = ctl.item(settledCur(ctl))
    val (c1, c2) = when {
        ctl.peek -> lerp(Color.Black, look.acc, .22f) to Color.Black
        ctl.tintOn -> itemColors(ctl, it)
        else -> lerp(look.tbg, look.acc, .35f) to lerp(look.tbg, look.acc, .15f)
    }
    val ca = androidx.compose.animation.animateColorAsState(c1, tween(if (look.durMs == 0) 0 else 150), label = "h1")
    val cb = androidx.compose.animation.animateColorAsState(c2, tween(if (look.durMs == 0) 0 else 150), label = "h2")
    Box(Modifier.matchParentSize().graphicsLayer().drawBehind {
        drawRect(Brush.linearGradient(listOf(ca.value.copy(alpha = .9f), cb.value.copy(alpha = .55f), Color.Transparent)))
    })
    val ov = it?.let { x -> tileLook(ctl, look, x).img }
    if (ov != null) UserImage(ov, Modifier.matchParentSize().alpha(.6f))
}

@Composable
fun Hero(h: Int) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val it = ctl.item(ctl.cur)
    val wk = ctl.curWidget
    Box(Modifier.fillMaxWidth().height(h.u)) {
        HeroBack()
        Box(Modifier.matchParentSize().graphicsLayer().background(Brush.verticalGradient(.45f to Color.Transparent, 1f to look.tbg.copy(alpha = .85f))))
        val area = ctl.str("wArea", "Right")
        Column(Modifier.align(Alignment.BottomStart).padding(start = HOME_INSET.u, bottom = (if (h < 300) 56 else 84).u).width(640.u)) {
            if (ctl.peek) {
                T("Nothing selected", 15, 600, Color.White.copy(alpha = .88f))
                T(greeting(ctl), if (h < 300) 40 else 56, 800, Color.White, lh = 1.05f, lines = 1)
                T(peekDetails(ctl), 18, 500, Color.White.copy(alpha = .9f), lines = 2)
            } else if (wk != null) {
                T("Widget", 15, 600, Color.White.copy(alpha = .88f)); T(WID[wk]?.first ?: "", 56, 800, Color.White, lh = 1.05f)
                T(WDESC[wk] ?: "", 18, 500, Color.White.copy(alpha = .9f), lines = 2)
            } else if (it != null) {
                T(it.kind, 15, 600, Color.White.copy(alpha = .88f))
                T(ctl.nm(it.id), if (h < 300) 40 else 56, 800, Color.White, lh = 1.05f, lines = 1)
                T(heroDesc(ctl, it), 18, 500, Color.White.copy(alpha = .9f), lines = 2)
                val p = tileProgress(it)
                if (p != null && look.bars != "Off") Box(Modifier.padding(top = 14.u).size(260.u, 5.u).clip(CircleShape).background(Color(0x40FFFFFF))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(p).background(look.bar))
                }
            }
            if (area == "Under the title") AreaWidgets(Modifier.padding(top = 16.u))
        }
        if (area != "Under the title") AreaWidgets(Modifier.align(if (area == "Left") Alignment.BottomStart else Alignment.BottomEnd)
            .padding(start = if (area == "Left") 700.u else 0.u, end = 52.u, bottom = 70.u))
    }
}

val WDESC = mapOf(
    "profile" to "OK opens Who's watching? to switch profile", "clock" to "OK opens quick settings", "notif" to "OK opens your notifications",
    "weather" to "OK opens the full forecast", "network" to "OK opens the network monitor", "playing" to "OK goes back to what is playing",
    "cal" to "OK shows the next event", "system" to "OK opens the system monitor", "pc" to "OK wakes your PC", "backup" to "OK shows backup settings",
    "photo" to "OK starts the photo slideshow", "vpn" to "OK opens the network monitor",
    "bt" to "How many Bluetooth devices are connected, and any with a low battery. OK lists them all",
)

// ---------------------------------------------------------------- X

@Composable
fun XMode() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val hc = ctl.homeCats()
    val (w0, h0) = tileDim(look); val w = (w0 * 1.1f).toInt(); val h = (h0 * 1.1f).toInt()
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = HOME_INSET.u, end = 52.u, top = 22.u).height(52.u), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.u)) {
            if (ctl.wd("profile") == "Top bar") ChipShell("w_profile", onClick = { widgetOpen(ctl, "profile") }) { Avatar(ctl.P0, 30); T(ctl.P0.n, 16, 700) }
            listOf("Home" to "home", "All apps" to "apps", "Settings" to "settings").forEachIndexed { k, (t, g) ->
                Pill(t, "xp$k", cur = k == 0) { ctl.clearL(); ctl.go(g) }
            }
            Spacer(Modifier.weight(1f)); TopWidgets(skip = "profile")
        }
        val xw = maxOf(h, 140) to maxOf((h * 1.6f).toInt(), 240)
        Column(Modifier.padding(top = 84.u)) {
            val area = ctl.wOrder().any { ctl.wd(it) == "Top area" && ctl.wOK(it) }
            if (area) {
                if (look.rowt_) T("At a glance", 19, 700, look.rowt, Modifier.padding(start = HOME_INSET.u, top = 8.u))
                AreaWidgets(Modifier.padding(start = HOME_INSET.u, top = 16.u, bottom = 10.u), xw.second, xw.first)
            }
            HomeRows(hc, 0, 16, 26, 14, xw.second to xw.first) { r, si, k, id ->
                val big = si == hc.indexOfFirst { true }.coerceAtLeast(0) && r == hc.firstOrNull() && k == 0
                Tile(id, r.ci, w0 = if (big) w * 2 + 14 else w, h0 = h, lb = true, prog = true, cont = r.smart == "Recently used", onLR = tileLR(ctl, r.ci, id, k), def = big)
            }
        }
    }
}

@Composable
fun Pill(text: String, key: String, cur: Boolean = false, onClick: () -> Unit) {
    val look = LocalLook.current
    var f by remember { mutableStateOf(false) }
    Box(Modifier.scale(focusScale(f)).tv(key, onClick, onFocus = { f = it }).clip(CircleShape)
        .background(if (f) look.sel else if (cur) look.card2 else Color.Transparent).padding(horizontal = 18.u, vertical = 8.u)) {
        T(text, 16, if (cur) 800 else 600, if (f) look.selfg else if (cur) look.tfg else look.tmut)
    }
}

// ---------------------------------------------------------------- P

/** Full-screen art behind P mode, from the focused app. Its own scope: focus moves redraw only this. */
@Composable
private fun PBackdrop() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val it = ctl.item(settledCur(ctl))
    val (c1, c2) = if (ctl.tintOn && !ctl.peek) itemColors(ctl, it) else lerp(Color.Black, look.acc, .22f) to Color.Black
    Box(Modifier.fillMaxSize().alpha(.55f).background(Brush.linearGradient(listOf(lerp(look.tbg, c1, .85f), lerp(look.tbg, c2, .55f)))))
    it?.let { x -> tileLook(ctl, look, x).img }?.let { UserImage(it, Modifier.fillMaxSize().alpha(.55f)) }
}

/** The focused app's name (S mode), in its own scope. */
@Composable
private fun CurTitle(m: Modifier) {
    val ctl = LocalCtl.current
    T(if (ctl.peek) greeting(ctl) else ctl.cur?.let { ctl.nm(it) } ?: "", 40, 800, modifier = m)
}

@Composable
fun PMode() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val hc = ctl.homeCats()
    val pw = ctl.wOrder().filter { ctl.wd(it) == "Home row" && ctl.wOK(it) }
    if (ctl.pCat > hc.size || (ctl.pCat == hc.size && pw.isEmpty())) ctl.pCat = 0
    Box(Modifier.fillMaxSize()) {
        PBackdrop()
        Row(Modifier.fillMaxWidth().padding(start = (HOME_INSET - 12).u, end = 52.u, top = 22.u).height(52.u), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(4.u)) {
                hc.forEachIndexed { k, c -> PTab(c.n, "pt$k", k == ctl.pCat) { ctl.pCat = k } }
                if (pw.isNotEmpty()) PTab("Widgets", "ptw", ctl.pCat == hc.size) { ctl.pCat = hc.size }
            }
            Spacer(Modifier.weight(1f)); TopWidgets()
        }
        Box(Modifier.padding(top = 66.u)) {
            if (ctl.pCat == hc.size) {
                HomeRow(rememberLazyListState(), 18, 50, 18) {
                    itemsIndexed(pw, key = { _, k -> k }) { _, k -> WidgetCard(k) }
                }
            } else hc.getOrNull(ctl.pCat)?.let { r ->
                val (w0, h0) = tileDim(look); val f = minOf(.82f, 150f / h0)
                androidx.compose.runtime.key(r.ci) {
                    TileRow(r, 18, 50, 18) { k, id ->
                        Tile(id, r.ci, key = "p$id", w0 = (w0 * f).toInt(), h0 = (h0 * f).toInt(), onLR = tileLR(ctl, r.ci, id, k), def = k == 0)
                    }
                }
            }
        }
        PInfo(hc.size, hc.getOrNull(ctl.pCat)?.ci)
    }
}

/** P mode's title, description and Open button for the focused app, in their own scope. */
@Composable
private fun BoxScope.PInfo(cats: Int, ci: Any?) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val it = ctl.item(ctl.cur)
    Column(Modifier.padding(start = HOME_INSET.u, top = 286.u).width(660.u)) {
        if (ctl.peek) {
            T("Nothing selected", 15, 600); T(greeting(ctl), 56, 800, lh = 1.05f); T(peekDetails(ctl), 18, 500, look.tmut, lines = 2)
        } else if (ctl.pCat == cats && ctl.curWidget == null) {
            T("Widgets", 15, 600); T("Your widgets", 56, 800, lh = 1.05f)
            T("Press Down to reach them. Menu on a widget moves it or changes where it sits.", 18, 500, look.tmut, lines = 2)
        } else if (ctl.curWidget != null) {
            T("Widget", 15, 600); T(WID[ctl.curWidget!!]?.first ?: "", 56, 800, lh = 1.05f); T(WDESC[ctl.curWidget!!] ?: "", 18, 500, look.tmut, lines = 2)
        } else if (it != null) {
            T(it.kind, 15, 600); T(ctl.nm(it.id), 56, 800, lh = 1.05f); T(heroDesc(ctl, it), 18, 500, look.tmut, lines = 2)
        }
    }
    AreaWidgets(Modifier.align(Alignment.BottomEnd).padding(end = 52.u, bottom = 52.u))
    Row(Modifier.padding(start = HOME_INSET.u, top = 462.u), horizontalArrangement = Arrangement.spacedBy(14.u)) {
        if (it != null && !ctl.peek) {
            Btn(if (it.go != null) "Open ${ctl.nm(it.id)}" else "Open", "pOpen") { ctl.openItem(it) }
            Btn("•••", "pOpt") { ctl.push("imenu", "i" to it.id, "ci" to ci) }
        }
    }
}

@Composable
private fun PTab(t: String, key: String, cur: Boolean, onFocus: () -> Unit) {
    val look = LocalLook.current
    var f by remember { mutableStateOf(false) }
    Box(Modifier.tv(key, onFocus, onFocus = { f = it; if (it) onFocus() }).clip(CircleShape)
        .background(if (f) look.sel else if (cur) look.card2 else Color.Transparent).padding(horizontal = 16.u, vertical = 8.u)) {
        T(t, 18, 700, if (f) look.selfg else look.tfg.copy(alpha = if (cur) 1f else .62f))
    }
}

// ---------------------------------------------------------------- S

@Composable
fun SMode() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val all = remember(ctl.S, ctl.items) { ctl.homeCats().flatMap { it.it }.distinct() }
    val (w0, h0) = tileDim(look); val sf = minOf(1.3f, 250f / h0); val sw = (w0 * sf).toInt(); val sh = (h0 * sf).toInt()
    val btn = listOf(Triple("bell", "Notifications", "notif"), Triple("folder", "Files", "shared"), Triple("updown", "Network", "network"),
        Triple("phone", "Phone", "phone"), Triple("gear", "Settings", "settings"), Triple("power", "Sleep", "sleep"))
        .let { if (ctl.decoy) it.filter { b -> b.third in setOf("settings", "sleep") } else it }
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = HOME_INSET.u, end = 52.u, top = 26.u), verticalAlignment = Alignment.CenterVertically) {
            if (ctl.wd("profile") != "Off") Row(horizontalArrangement = Arrangement.spacedBy(14.u)) {
                ctl.visibleProfiles().forEach { p -> SAvatar(p, p.id == ctl.pid) }
            }
            Spacer(Modifier.weight(1f)); TopWidgets(skip = "profile")
        }
        CurTitle(Modifier.padding(start = HOME_INSET.u, top = 120.u))
        // Widgets as chips under the title
        Row(Modifier.padding(start = HOME_INSET.u, top = 176.u), horizontalArrangement = Arrangement.spacedBy(10.u)) {
            ctl.wOrder().filter { it != "profile" && ctl.wOK(it) && (ctl.wd(it) == "Top area" || ctl.wd(it) == "Home row") }.forEach { TopChip(it) }
        }
        val r = Row("All", "s", all)
        Box(Modifier.padding(top = 220.u)) {
            TileRow(r, 16, 30, 18) { k, id ->
                Tile(id, "s", key = "s$id", w0 = sw, h0 = sh, onLR = tileLR(ctl, "s", id, k), def = k == 0)
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 76.u), horizontalArrangement = Arrangement.spacedBy(34.u)) {
            btn.forEachIndexed { k, (g, t, a) -> RoundBtn(g, t, "sb$k") { if (a == "settings") ctl.openSet() else ctl.go(a) } }
        }
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 64.u, vertical = 20.u), horizontalArrangement = Arrangement.spacedBy(20.u)) {
            Glyph("user", Modifier.size(18.u), look.tmut); T(ctl.P0.n, 14, 600, look.tmut); Spacer(Modifier.weight(1f))
            T("OK Start", 14, 600, look.tmut); T("Menu Options", 14, 600, look.tmut)
        }
    }
}

@Composable
private fun SAvatar(p: io.github.lin8x.fluidtv.data.Profile, me: Boolean) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    var f by remember { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.scale(focusScale(f, 1.12f)).tv("sa${p.id}", { ctl.pickProfile(p.id, fromHome = true) }, onFocus = { f = it })
            .then(if (me || f) Modifier.background(if (f) look.ring else look.card2, CircleShape).padding(3.u) else Modifier)) { Avatar(p, 48) }
        if (f) T(p.n, 13, 700, modifier = Modifier.padding(top = 4.u))
    }
}

@Composable
private fun RoundBtn(g: String, t: String, key: String, onClick: () -> Unit) {
    val look = LocalLook.current
    var f by remember { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.scale(focusScale(f, 1.12f)).tv(key, onClick, onFocus = { f = it }).size(64.u).clip(CircleShape)
            .background(if (f) look.sel else look.card2), contentAlignment = Alignment.Center) {
            Glyph(g, Modifier.size(28.u), if (f) look.selfg else look.tfg)
        }
        T(t, 13, 600, if (f) look.tfg else look.tmut, Modifier.padding(top = 6.u))
    }
}

/** "Good evening, Sam" (no name for Guest). */
fun greeting(ctl: Ctl): String {
    val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    val g = when { h < 12 -> "Good morning"; h < 18 -> "Good afternoon"; else -> "Good evening" }
    val p = ctl.P0
    return if (p.kind == "guest" || p.n.isBlank()) g else "$g, ${p.n}"
}

/** "Sunday, December 6 · Aurora · Press Right to pick something again" */
fun peekDetails(ctl: Ctl): String {
    val day = java.text.SimpleDateFormat("EEEE, MMMM d", java.util.Locale.getDefault()).format(java.util.Date())
    val bg = ctl.S["bg"].obj()
    val wall = when (bg["type"].s("Ambient")) { "Gradient" -> bg["grad"].s("Your wallpaper"); "Colour" -> bg["col"].s("Your wallpaper"); "Photo" -> "Landscape"; else -> "Your wallpaper" }
    return "$day · $wall · Press Right to pick something again"
}
