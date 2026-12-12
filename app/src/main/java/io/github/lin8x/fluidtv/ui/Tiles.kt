package io.github.lin8x.fluidtv.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.lin8x.fluidtv.FluidApp
import io.github.lin8x.fluidtv.data.DIM
import io.github.lin8x.fluidtv.data.Item
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.rememberArt
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.data.sOrNull
import kotlin.math.min

/** Tile size in mockup pixels for the current shape and size. */
fun tileDim(look: Look): Pair<Int, Int> = DIM[look.shape]?.get(look.size) ?: (180 to 101)

fun tileShape(look: Look, w: Dp, h: Dp): Shape {
    val r = look.radius.u
    return when (look.corner) {
        "Sharp" -> RectangleShape
        "Pill" -> RoundedCornerShape(50)
        "Circle" -> CircleShape
        "Cut" -> CutCornerShape(r)
        "Leaf" -> RoundedCornerShape(topStart = r, topEnd = 4.u, bottomEnd = r, bottomStart = 4.u)
        "Squircle" -> RoundedCornerShape(minOf(r * 1.5f, min(w.value, h.value).dp * .36f))
        else -> RoundedCornerShape(r)
    }
}

/** Per-app look: user overrides on top of the profile's icon style. */
data class TileLook(val glyph: String, val c1: Color, val c2: Color, val style: String, val art: String, val img: String?, val label: String?, val span: String?)

fun tileLook(ctl: Ctl, look: Look, it: Item): TileLook {
    val ov = ctl.S["ov"].obj()[it.id].obj()
    val (c1, c2) = itemColors(ctl, it)
    return TileLook(ov["g"].sOrNull() ?: it.glyph, c1, c2, ov["st"].sOrNull() ?: look.icon, ov["art"].s("None"),
        ov["img"].sOrNull() ?: it.uri.takeIf { _ -> it.src == "photo" }, ov["lt"].sOrNull(), ov["span"].sOrNull())
}

/** Art inside a tile, without focus decoration. Used by tiles, previews and the opening splash. */
@Composable
fun TileArt(it: Item, tl: TileLook, w: Int, h: Int, modifier: Modifier = Modifier, label: String? = null) {
    val look = LocalLook.current; val ctl = LocalCtl.current
    val density = LocalDensity.current
    val pxW = with(density) { w.u.roundToPx() }.let { px -> when (ctl.str("img", "Balanced")) { "High" -> px; "Low" -> px / 2; else -> px * 3 / 4 } }.coerceIn(96, 640)
    val pack = ctl.ov(it.id)["pack"].sOrNull() ?: ctl.str("iconPack").takeIf { p -> p.isNotEmpty() }
    val wantBanner = tl.style == "Original" && look.shape == "Wide" && tl.img == null && pack == null
    val art by rememberArt(ctl.repo, it, wantBanner, if (look.lite) pxW / 2 else pxW, pack)
    val bg: Modifier = when (tl.style) {
        "Tinted" -> Modifier.background(Brush.linearGradient(listOf(lerp(Color.Black, look.acc, .72f), lerp(Color.Black, look.acc, .22f))))
        "Mono" -> Modifier.background(look.card2)
        "Glass" -> Modifier.background(tl.c2.copy(alpha = .2f))
        "Outline" -> Modifier.border(3.u, tl.c2, RectangleShape)
        "Pastel" -> Modifier.background(Brush.linearGradient(listOf(lerp(tl.c2, Color.White, .55f), lerp(tl.c2, Color.White, .3f))))
        else -> Modifier.background(Brush.linearGradient(listOf(tl.c2, tl.c1), Offset.Zero, Offset.Infinite))
    }
    val fg = when (tl.style) { "Mono" -> look.tfg; "Glass", "Outline" -> tl.c2; "Pastel" -> tl.c1; else -> Color.White }
    val filter = when {
        tl.style == "Mono" -> MONO
        look.sat != 100 || look.bri != 100 -> ColorFilter.colorMatrix(ColorMatrix().apply {
            setToSaturation(look.sat / 100f); val b = look.bri / 100f; timesAssign(ColorMatrix().apply { setToScale(b, b, b, 1f) })
        })
        else -> null
    }
    Box(modifier.fillMaxSize().then(bg), contentAlignment = Alignment.Center) {
        val a = art
        when {
            tl.img != null -> UserImage(tl.img, Modifier.fillMaxSize())
            a != null && a.banner -> Image(a.bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, colorFilter = filter)
            a != null -> Image(a.bmp, null, Modifier.size((min(w, h) * .52f).u), colorFilter = filter)
            else -> Glyph(tl.glyph, Modifier.size((min(w, h) * .46f).u), fg)
        }
        if (tl.art != "None") Canvas(Modifier.fillMaxSize()) { artPattern(tl.art) }
        if (label != null) T(label, if (w > 300) 30 else 16, if (w > 300) 800 else 700, Color.White,
            Modifier.align(Alignment.BottomStart).padding(start = 14.u, bottom = 12.u, end = 12.u), lines = 2)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.artPattern(a: String) {
    val w = size.width; val h = size.height
    when (a) {
        "Stripes" -> { var x = -h; while (x < w) { drawLine(Color(0x14FFFFFF), Offset(x, h), Offset(x + h, 0f), 14f); x += 28f } }
        "Burst" -> drawRect(Brush.radialGradient(listOf(Color(0x40FFFFFF), Color.Transparent), Offset(w * .75f, h * .2f), w * .45f))
        "Waves" -> { drawOval(Color(0x55000000), Offset(-w * .1f, h * .7f), Size(w * 1.2f, h * .8f)); drawOval(Color(0x44000000), Offset(-w * .1f, h * .85f), Size(w * 1.2f, h * .8f)) }
        "Dots" -> { var y = 7f; while (y < h) { var x = 7f; while (x < w) { drawCircle(Color(0x22FFFFFF), 2f, Offset(x, y)); x += 14f }; y += 14f } }
        "Mesh" -> { drawRect(Brush.radialGradient(listOf(Color(0x35FFFFFF), Color.Transparent), Offset(w * .2f, h * .2f), w * .5f)); drawRect(Brush.radialGradient(listOf(Color(0x55000000), Color.Transparent), Offset(w * .8f, h * .8f), w * .5f)) }
    }
}

/** Progress for a tile: only the app that is playing right now reports it. */
fun tileProgress(it: Item): Float? = FluidApp.app.live.playing?.takeIf { p -> p.pkg == it.pkg && p.progress > 0f }?.progress

/**
 * A home-screen tile with every look setting applied.
 * [w]/[h] are mockup pixels. [onLeftEdge] lets the first tile open "just the wallpaper".
 */
@Composable
fun Tile(
    id: String, ci: Any?, key: String = "t${ci}_$id", w0: Int? = null, h0: Int? = null, prog: Boolean = false, cont: Boolean = false,
    lb: Boolean = false, isStatic: Boolean = false, onClick: (() -> Unit)? = null, onMenu: (() -> Unit)? = null,
    onLR: ((Int) -> Boolean)? = null, picked: Boolean = false, def: Boolean = false, onFocus: ((Boolean) -> Unit)? = null,
    nameAlways: Boolean = false,
) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val it = ctl.item(id) ?: return
    val tl = tileLook(ctl, look, it)
    var (w, h) = if (w0 != null && h0 != null) w0 to h0 else tileDim(look)
    if (!isStatic && w0 == null) when (tl.span) { "Wide" -> w = w * 2 + 28; "Big" -> { w = (w * 1.5f).toInt(); h = (h * 1.5f).toInt() } }
    val shape = tileShape(look, w.u, h.u)
    var focused by remember { mutableStateOf(false) }
    val moving = ctl.mv?.let { m -> !m.w && m.ci == ci && ctl.ciList(ci).getOrNull(m.ix) == id } == true
    val f = focused && !isStatic && !ctl.peek
    val dur = look.durMs
    val spec = if (dur == 0) snap() else if (look.anim == "Fluid") spring(dampingRatio = .7f, stiffness = 900f) else tween<Float>(dur)
    // Smooth: shadows only under the focused tile, drawn small (Mali GPUs on 2 GB boxes pay a lot for many soft shadows).
    val lightShadows = look.smooth
    val targetScale = if (!f) 1f else when (look.fx) { "Lift" -> 1.06f; "Glow" -> 1.08f; "Shine" -> 1.12f; "Tilt" -> 1.08f; "Pop" -> 1.22f; "Spotlight" -> 1.1f; else -> 1f }
    val scale by animateFloatAsState(if (moving) 1.1f else targetScale, spec, label = "s")
    val lift by animateFloatAsState(if (f && look.fx == "Underline") -6f else if (moving) -12f else 0f, spec, label = "l")
    val breathe = if (f && look.fx == "Breathe" && dur > 0) rememberInfiniteTransition(label = "b").animateFloat(1f, 1.07f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "bb").value else 1f
    val shine = if (f && look.fx == "Shine" && dur > 0) rememberInfiniteTransition(label = "sh").animateFloat(-1f, 2f, infiniteRepeatable(tween(1800)), label = "shv").value else null
    val ring = when { moving -> look.acc; !f -> null; look.fx in setOf("Pop") -> null; else -> look.ring }
    val ringW = when (look.fx) { "Outline" -> 4; "Glow", "Shine" -> 2; else -> 3 }.u
    val showName = !isStatic && (nameAlways || look.names == "Always" || (look.names == "Focused" && f))
    val label = tl.label ?: if (lb) ctl.nm(id) else null
    val progress = if (prog && (look.bars == "Everywhere" || (look.bars == "Continue row only" && cont))) tileProgress(it) else null

    Column(Modifier.zIndex(if (f || moving) 3f else 0f), horizontalAlignment = Alignment.CenterHorizontally) {
        // Focus first, then the scale: the row scrolls by the tile's real bounds, not its grown ones,
        // so the first whole tile lands exactly on the row inset.
        var m = Modifier
            .then(
                if (isStatic) Modifier
                else Modifier.tv(key, onClick ?: { ctl.openItem(it) }, onMenu ?: { ctl.push("imenu", "i" to id, "ci" to ci); Unit }, onLR, def,
                    { fo -> focused = fo; if (fo) { ctl.cur = id; ctl.curWidget = null }; ctl.tintTile(fo); onFocus?.invoke(fo) }, trackBounds = true)
            )
            .graphicsLayer {
                scaleX = scale * breathe; scaleY = scale * breathe; translationY = lift * density * .75f
                if (f && look.fx == "Tilt") { rotationX = 4f; rotationY = -5f; cameraDistance = 12f * density }
            }
        // Spotlight dims everything around the focused tile.
        if (f && look.fx == "Spotlight") m = m.drawBehind { drawRect(Color(0x66000000), Offset(-4000f, -4000f), Size(8000f, 8000f)) }
        // Shadows
        m = when {
            look.shadow == "None" -> m
            lightShadows -> if (f) m.shadow(10.dp, shape) else m
            look.shadow == "Hard" -> m.drawBehind { translateShadow(shape, 6f, 6f, Color(0xAA000000)) }
            look.shadow == "Long" -> m.drawBehind { for (k in 1..5) translateShadow(shape, k * 3f, k * 3f, Color(0x14000000)) }
            look.shadow == "Glow" -> m.shadow(if (f) 22.dp else 12.dp, shape, ambientColor = look.acc, spotColor = look.acc)
            look.shadow == "Float" -> m.shadow(if (f) 26.dp else 14.dp, shape, spotColor = Color.Black)
            else -> m.shadow(if (f) 18.dp else 6.dp, shape)
        }
        if (f && look.fx in setOf("Glow")) m = m.shadow(30.dp, shape, ambientColor = look.ring, spotColor = look.ring)
        val strokeC = when (look.stroke) { "Thin" -> Color(0x88FFFFFF); "Thick" -> Color(0xBBFFFFFF); "Accent" -> look.acc; "Double" -> Color(0x99FFFFFF); else -> null }
        Box(m.testTag("tile").size(w.u, h.u).clip(shape).drawWithContent {
            drawContent()
            val o = shape.createOutline(size, layoutDirection, this)
            if (strokeC != null) drawOutline(o, strokeC, style = Stroke(when (look.stroke) { "Thick", "Accent" -> 4f; "Double" -> 2f; else -> 2f } * density))
            if (look.stroke == "Double") { val k = 5 * density; drawContext.transform.inset(k, k, k, k); drawOutline(shape.createOutline(size, layoutDirection, this), strokeC!!, style = Stroke(density * 2)); drawContext.transform.inset(-k, -k, -k, -k) }
            if (ring != null) drawOutline(o, ring, style = Stroke(ringW.toPx() * 2))
        }) {
            TileArt(it, tl, w, h, label = label)
            // Finish, wash, grain, inner shadow
            Canvas(Modifier.fillMaxSize()) {
                when (look.gloss) {
                    "Gloss" -> drawRect(Brush.verticalGradient(0f to Color(0x59FFFFFF), .48f to Color(0x14FFFFFF), .5f to Color.Transparent))
                    "Sheen" -> drawRect(Brush.linearGradient(listOf(Color.Transparent, Color(0x26FFFFFF), Color.Transparent), Offset(0f, 0f), Offset(size.width, size.height)))
                    "Matte" -> drawRect(Color(0x1A000000))
                }
                if (look.duo == "Accent") drawRect(look.acc, alpha = .75f, blendMode = BlendMode.Color)
                if (look.duo == "Sunset") drawRect(Brush.linearGradient(listOf(Color(0xFFFF7A45), Color(0xFFA160E8))), alpha = .7f, blendMode = BlendMode.Color)
                if (look.grain) grain(.6f)
                if (look.inner) {
                    val e = size.minDimension * .12f
                    drawRect(Brush.verticalGradient(listOf(Color(0x66000000), Color.Transparent), 0f, e))
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0x33FFFFFF)), size.height - e, size.height))
                }
                if (shine != null) drawRect(Brush.linearGradient(listOf(Color.Transparent, Color(0x55FFFFFF), Color.Transparent),
                    Offset(size.width * shine - size.width * .3f, 0f), Offset(size.width * shine + size.width * .3f, size.height)))
            }
            if (progress != null) ProgressBar(progress, tl.c2, Modifier.align(if (look.pbPos == "Top edge") Alignment.TopCenter else Alignment.BottomCenter))
            if (picked) Box(Modifier.fillMaxSize().background(look.acc.copy(alpha = .35f)), contentAlignment = Alignment.TopEnd) {
                T("✓", 22, 800, Color.White, Modifier.padding(8.u))
            }
        }
        val after = 0.u
        if (f && look.fx == "Underline") Box(Modifier.offset(y = after + 6.u).requiredWidth((w * .64f).u).height(5.u).clip(CircleShape).background(look.ring))
        if (progress != null && look.pbPos == "Below tile") ProgressBar(progress, tl.c2, Modifier.offset(y = after + 4.u).requiredWidth(w.u))
        if (look.reflect && !look.lite && !isStatic) Box(Modifier.offset(y = after + 4.u).size(w.u, (h * .35f).u).clip(RectangleShape)) {
            Box(Modifier.size(w.u, h.u).graphicsLayer { scaleY = -1f; alpha = look.rstr / 100f; translationY = -(h * .65f) * density * .75f }
                .drawWithContent { drawContent(); drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0f), Color.Black), size.height * .65f, size.height), blendMode = BlendMode.DstOut) }
                .clip(shape)) { TileArt(it, tl, w, h) }
        }
        // The name may be a bit wider than the tile, but takes no layout width: the tile's own edge is
        // what lines up with the row inset (and the widgets row).
        if (!isStatic) Box(Modifier.offset(y = after + 10.u).width(w.u).wrapContentWidth(Alignment.CenterHorizontally, unbounded = true).requiredWidth((w + 28).u).height(22.u)) {
            if (showName) T(ctl.nm(id), 15, 600, look.tfg.copy(alpha = if (look.names == "Always" && !f) .8f else 1f), Modifier.fillMaxWidth(), align = TextAlign.Center)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.translateShadow(shape: Shape, dx: Float, dy: Float, c: Color) {
    val o = shape.createOutline(size, layoutDirection, this)
    drawContext.transform.translate(dx * density / 2, dy * density / 2)
    drawOutline(o, c)
    drawContext.transform.translate(-dx * density / 2, -dy * density / 2)
}

@Composable
fun ProgressBar(p: Float, appColor: Color, modifier: Modifier) {
    val look = LocalLook.current
    val h = when (look.pbStyle) { "Thick" -> look.pbH + 3; "Pill" -> look.pbH + 4; else -> look.pbH }
    val fill: Brush = when (look.pbCol) {
        "White" -> Brush.linearGradient(listOf(Color.White, Color.White)); "App colour" -> Brush.linearGradient(listOf(lerp(appColor, Color.White, .3f), lerp(appColor, Color.White, .3f)))
        "Rainbow" -> Brush.linearGradient(listOf(Color(0xFFFF5F6D), Color(0xFFFFC371), Color(0xFF47E891), Color(0xFF3FA7FF), Color(0xFFA98BFF)))
        else -> Brush.linearGradient(listOf(look.acc, look.acc))
    }
    Box(modifier.padding(horizontal = 14.u, vertical = 9.u).fillMaxWidth().height(h.u).clip(CircleShape)
        .background(if (look.pbTrack) Color(0x2EFFFFFF) else Color.Transparent)) {
        if (look.pbStyle == "Segments") Canvas(Modifier.fillMaxSize()) {
            val n = 10; val gap = 3f; val sw = (size.width - gap * (n - 1)) / n
            for (k in 0 until n) if ((k + 1) / n.toFloat() <= p + .05f) drawRect(fill, Offset(k * (sw + gap), 0f), Size(sw, size.height))
        } else Box(Modifier.fillMaxWidth(p).fillMaxSize().background(fill).then(if (look.pbStyle == "Glow") Modifier.shadow(6.dp, CircleShape, spotColor = look.acc) else Modifier))
        if (look.pbPct) T("${(p * 100).toInt()}%", 11, 800, Color.White, Modifier.align(Alignment.CenterEnd))
    }
}
