package io.github.lin8x.fluidtv.ui

import android.view.KeyEvent as AKey
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// ---------------------------------------------------------------- glyphs

private sealed class GOp(val fill: String?, val stroke: String?, val sw: Float, val cap: StrokeCap, val join: StrokeJoin, val alpha: Float) {
    class P(val path: Path, f: String?, s: String?, w: Float, c: StrokeCap, j: StrokeJoin, a: Float) : GOp(f, s, w, c, j, a)
    class R(val x: Float, val y: Float, val w: Float, val h: Float, val rx: Float, f: String?, s: String?, sw: Float, a: Float) : GOp(f, s, sw, StrokeCap.Butt, StrokeJoin.Miter, a)
    class C(val cx: Float, val cy: Float, val r: Float, f: String?, s: String?, sw: Float, a: Float) : GOp(f, s, sw, StrokeCap.Butt, StrokeJoin.Miter, a)
}

private val glyphCache = HashMap<String, List<GOp>>()
private val elRe = Regex("""<(path|rect|circle)\s+([^>]*?)/>""")
private val atRe = Regex("""([a-z-]+)="([^"]*)"""")

private fun parseGlyph(src: String): List<GOp> = elRe.findAll(src).map { m ->
    val a = atRe.findAll(m.groupValues[2]).associate { it.groupValues[1] to it.groupValues[2] }
    val fill = a["fill"]?.takeIf { it != "none" } ?: if (a["fill"] == null && a["stroke"] == null) "currentColor" else null
    val stroke = a["stroke"]?.takeIf { it != "none" }
    val sw = a["stroke-width"]?.toFloatOrNull() ?: 1f
    val alpha = a["opacity"]?.toFloatOrNull() ?: 1f
    fun f(k: String) = a[k]?.toFloatOrNull() ?: 0f
    when (m.groupValues[1]) {
        "path" -> GOp.P(PathParser().parsePathString(a["d"] ?: "").toPath(), fill, stroke, sw,
            if (a["stroke-linecap"] == "round") StrokeCap.Round else StrokeCap.Butt,
            if (a["stroke-linejoin"] == "round") StrokeJoin.Round else StrokeJoin.Miter, alpha)
        "rect" -> GOp.R(f("x"), f("y"), f("width"), f("height"), f("rx"), fill, stroke, sw, alpha)
        else -> GOp.C(f("cx"), f("cy"), f("r"), fill, stroke, sw, alpha)
    }
}.toList()

/** "#0003" style colours from the SVG: #RGB, #RGBA, #RRGGBB, #RRGGBBAA. */
private fun svgColor(v: String, cur: Color): Color {
    if (v == "currentColor") return cur
    val h = v.removePrefix("#")
    fun x(s: String) = s.toInt(16)
    return when (h.length) {
        3 -> Color(x(h.substring(0, 1)) * 17, x(h.substring(1, 2)) * 17, x(h.substring(2, 3)) * 17)
        4 -> Color(x(h.substring(0, 1)) * 17, x(h.substring(1, 2)) * 17, x(h.substring(2, 3)) * 17, x(h.substring(3, 4)) * 17)
        6 -> Color(x(h.substring(0, 2)), x(h.substring(2, 4)), x(h.substring(4, 6)))
        8 -> Color(x(h.substring(0, 2)), x(h.substring(2, 4)), x(h.substring(4, 6)), x(h.substring(6, 8)))
        else -> cur
    }
}

fun DrawScope.drawGlyph(name: String, color: Color) {
    val ops = glyphCache.getOrPut(name) { GLYPH_SRC[name]?.let(::parseGlyph) ?: emptyList() }
    val k = size.minDimension / 120f
    translate((size.width - 120f * k) / 2f, (size.height - 120f * k) / 2f) {
        scale(k, k, Offset.Zero) {
            ops.forEach { o ->
                listOfNotNull(o.fill?.let { it to false }, o.stroke?.let { it to true }).forEach { (col, isStroke) ->
                    val cl = svgColor(col, color).let { it.copy(alpha = it.alpha * o.alpha) }
                    val style = if (isStroke) Stroke(o.sw, cap = o.cap, join = o.join) else androidx.compose.ui.graphics.drawscope.Fill
                    when (o) {
                        is GOp.P -> drawPath(o.path, cl, style = style)
                        is GOp.R -> drawRoundRect(cl, Offset(o.x, o.y), Size(o.w, o.h), CornerRadius(o.rx), style = style)
                        is GOp.C -> drawCircle(cl, o.r, Offset(o.cx, o.cy), style = style)
                    }
                }
            }
        }
    }
}

@Composable
fun Glyph(name: String, modifier: Modifier = Modifier, color: Color = LocalFg.current) =
    Canvas(modifier) { drawGlyph(name, color) }

// ---------------------------------------------------------------- text

@Composable
fun T(
    text: String, size: Int = 17, weight: Int = 600, color: Color = LocalFg.current, modifier: Modifier = Modifier,
    lines: Int = 1, align: TextAlign = TextAlign.Start, lh: Float = 1.25f,
) = BasicText(
    text, modifier,
    style = TextStyle(color = color, fontSize = size.f, fontWeight = FontWeight(weight), fontFamily = Jakarta, textAlign = align, lineHeight = (size * lh).f),
    maxLines = lines, overflow = TextOverflow.Ellipsis,
)

// ---------------------------------------------------------------- focus

private fun isOk(k: Int) = k == AKey.KEYCODE_DPAD_CENTER || k == AKey.KEYCODE_ENTER || k == AKey.KEYCODE_NUMPAD_ENTER || k == AKey.KEYCODE_BUTTON_A

/**
 * Makes something reachable with the D-pad.
 * OK clicks, holding OK (or the Menu key) opens its options, Left and Right can change a value.
 * [key] lets the screen remember and restore focus here.
 */
@Composable
fun Modifier.tv(
    key: String, onClick: () -> Unit = {}, onMenu: (() -> Unit)? = null, onLR: ((Int) -> Boolean)? = null,
    def: Boolean = false, onFocus: ((Boolean) -> Unit)? = null, trackBounds: Boolean = false,
): Modifier {
    val ctl = LocalCtl.current
    val root = LocalFocusRoot.current
    val fr = remember(key, root) { FocusRequester() }
    var long by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    DisposableEffect(key, root) {
        root.reqs[key] = fr
        if (def) root.def = key
        onDispose { if (root.reqs[key] === fr) root.reqs.remove(key) }
    }
    var m = this.focusRequester(fr)
        .onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) { root.last = key; ctl.menuHandler = onMenu }
            onFocus?.invoke(it.isFocused)
        }
    if (trackBounds) m = m.onGloballyPositioned { if (focused) ctl.focusBounds = it.boundsInRoot() }
    return m.onPreviewKeyEvent { e ->
        val code = e.nativeKeyEvent.keyCode
        when {
            isOk(code) -> {
                if (e.type == KeyEventType.KeyDown) {
                    if (e.nativeKeyEvent.repeatCount == 0) ctl.okDown = true
                    if (e.nativeKeyEvent.repeatCount >= 1 && !long && !ctl.swallowOkUp) {
                        long = true; ctl.swallowOkUp = true
                        if (onMenu != null) onMenu()
                    }
                } else if (e.type == KeyEventType.KeyUp) {
                    // After a long press the release may land on whatever the menu focused: ignore it.
                    if (ctl.swallowOkUp) ctl.swallowOkUp = false
                    else if (!long && ctl.okDown) onClick()
                    long = false; ctl.okDown = false
                }
                true
            }
            onLR != null && e.type == KeyEventType.KeyDown && (code == AKey.KEYCODE_DPAD_LEFT || code == AKey.KEYCODE_DPAD_RIGHT) ->
                onLR(if (code == AKey.KEYCODE_DPAD_LEFT) -1 else 1)
            else -> false
        }
    }.focusable()
}

/** Gives a screen or layer its own focus memory and puts focus back when it becomes the top. */
@Composable
fun FocusHost(root: FocusRoot, active: Boolean, content: @Composable () -> Unit) {
    val ctl = LocalCtl.current
    CompositionLocalProvider(LocalFocusRoot provides root) { content() }
    LaunchedEffect(active, ctl.refocus, root) {
        if (!active) { if (root.everActive && root.saved == null) root.saved = root.last; return@LaunchedEffect }
        repeat(4) { withFrameNanos { }; if (root.restore()) return@LaunchedEffect }
        // Nothing remembered or marked default: take the first focusable thing.
        runCatching { root.reqs.values.firstOrNull()?.requestFocus() }
    }
}

// ---------------------------------------------------------------- building blocks

fun Modifier.bg(c: Color, r: Dp = 0.dp) = if (r == 0.dp) background(c) else background(c, RoundedCornerShape(r))

@Composable
fun focusScale(focused: Boolean, to: Float = 1.06f): Float {
    val look = LocalLook.current
    return androidx.compose.animation.core.animateFloatAsState(
        if (focused) to else 1f,
        if (look.durMs == 0) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween(look.durMs), label = "fs",
    ).value
}

/** A pill chip like the mockup's .chip. */
@Composable
fun Chip(text: String, key: String, cur: Boolean = false, hi: Boolean = false, def: Boolean = false, onMenu: (() -> Unit)? = null, onClick: () -> Unit) {
    val look = LocalLook.current
    var f by remember { mutableStateOf(false) }
    val bgc = when { f -> look.sel; cur || hi -> look.card2; else -> look.card }
    Box(
        Modifier.scale(focusScale(f)).tv(key, onClick, onMenu = onMenu, def = def, onFocus = { f = it })
            .clip(CircleShape).background(bgc).padding(horizontal = 18.u, vertical = 8.u),
    ) { T(text, 16, if (cur) 700 else 600, if (f) look.selfg else look.tfg) }
}

/** A round-ended button like the mockup's .btn. */
@Composable
fun Btn(text: String, key: String, def: Boolean = false, pri: Boolean = false, onClick: () -> Unit) {
    val look = LocalLook.current
    var f by remember { mutableStateOf(false) }
    Box(
        Modifier.scale(focusScale(f)).tv(key, onClick, def = def, onFocus = { f = it }).height(54.u).clip(CircleShape)
            .background(if (f) look.sel else if (pri) look.card2 else look.card).padding(horizontal = 30.u),
        contentAlignment = Alignment.Center,
    ) { T(text, 18, 700, if (f) look.selfg else look.tfg) }
}

/** One settings-style row: label (with optional help), and something on the right. */
@Composable
fun SRow(
    key: String, label: String, help: String? = null, def: Boolean = false, danger: Boolean = false,
    glyph: String? = null, onMenu: (() -> Unit)? = null, onLR: ((Int) -> Boolean)? = null,
    right: @Composable RowScope.(Boolean) -> Unit = {}, onClick: () -> Unit = {},
) {
    val look = LocalLook.current
    var f by remember { mutableStateOf(false) }
    val fg = if (f) look.selfg else if (danger) Color(0xFFFF6B6B) else look.tfg
    Row(
        Modifier.fillMaxWidth().tv(key, onClick, onMenu, onLR, def, { f = it }).clip(RoundedCornerShape(14.u))
            .background(if (f) look.sel else Color.Transparent).heightIn(min = 54.u).padding(horizontal = 16.u, vertical = 10.u),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.u),
    ) {
        if (glyph != null) Glyph(glyph, Modifier.size(26.u), fg)
        Column(Modifier.weight(1f)) {
            T(label, 17, 600, fg, lines = 2)
            if (help != null && f) T(help, 14, 500, fg.copy(alpha = .8f), lines = 6, lh = 1.35f)
        }
        CompositionLocalProvider(LocalFg provides fg) { right(f) }
    }
}

@Composable
fun Toggle(on: Boolean, focused: Boolean) {
    val look = LocalLook.current
    val track = if (on) (if (focused) look.selfg.copy(alpha = .9f) else look.acc) else look.card2
    Box(Modifier.size(52.u, 30.u).clip(CircleShape).background(track)) {
        Box(Modifier.padding(3.u).offset(x = if (on) 22.u else 0.u).size(24.u).clip(CircleShape)
            .background(if (on) (if (focused) look.sel else Color(0xFF07090F)) else look.tfg.copy(alpha = .8f)))
    }
}

@Composable
fun Note(text: String) = T(text, 14, 500, LocalLook.current.tmut, Modifier.padding(horizontal = 16.u, vertical = 8.u), lines = 12, lh = 1.4f)

@Composable
fun SecHead(text: String) = T(text.uppercase(), 13, 800, LocalLook.current.tmut, Modifier.padding(start = 16.u, top = 18.u, bottom = 6.u))

/** Darkened backdrop behind a card or panel. Back closes it. */
@Composable
fun Scrim() = Box(Modifier.fillMaxSize().background(Color(0x8C000000)))

/** Right-hand panel (mockup .side). */
@Composable
fun Side(title: String, sub: String? = null, width: Int = 500, content: LazyListScope.() -> Unit) {
    val look = LocalLook.current
    Box(Modifier.fillMaxSize()) {
        Scrim()
        Column(
            Modifier.align(Alignment.CenterEnd).width(width.u).fillMaxHeight().background(look.tbg.copy(alpha = .96f))
                .border(1.dp, look.card2).padding(top = 34.u, start = 24.u, end = 24.u),
        ) {
            T(title, 28, 800, modifier = Modifier.padding(start = 16.u))
            if (sub != null) T(sub, 15, 500, look.tmut, Modifier.padding(start = 16.u, top = 4.u, bottom = 12.u), lines = 3)
            LazyColumn(Modifier.weight(1f), rememberLazyListState(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 60.u), content = content)
        }
    }
}

/** Centred card (mockup .card). */
@Composable
fun CardBox(title: String?, sub: String? = null, width: Int = 460, content: @Composable ColumnScope.() -> Unit) {
    val look = LocalLook.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Scrim()
        Column(
            Modifier.width(width.u).clip(RoundedCornerShape(26.u)).background(look.tbg.copy(alpha = .97f))
                .border(1.dp, look.card2, RoundedCornerShape(26.u)).padding(start = 20.u, end = 20.u, top = 26.u, bottom = 20.u),
        ) {
            if (title != null) T(title, 24, 800, modifier = Modifier.padding(horizontal = 16.u), lines = 2)
            if (sub != null) T(sub, 15, 500, look.tmut, Modifier.padding(horizontal = 16.u, vertical = 6.u), lines = 6, lh = 1.4f)
            Spacer(Modifier.height(8.u))
            content()
        }
    }
}

@Composable
fun Hint(vararg parts: Pair<String?, String>, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    Row(modifier.padding(start = 64.u, bottom = 20.u), horizontalArrangement = Arrangement.spacedBy(18.u)) {
        parts.forEach { (b, t) ->
            Row { if (b != null) T("$b ", 14, 800, look.tfg); T(t, 14, 500, look.tmut) }
        }
    }
}

@Composable
fun Header(title: String, sub: String?, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    Column(modifier.padding(start = 64.u, top = 34.u)) {
        T(title, 40, 800)
        if (sub != null) T(sub, 17, 500, look.tmut, lines = 2)
    }
}

@Composable
fun BoxScope.Fill(content: @Composable BoxScope.() -> Unit) = Box(Modifier.matchParentSize(), content = content)
