package io.github.lin8x.fluidtv.ui

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import io.github.lin8x.fluidtv.FluidApp
import io.github.lin8x.fluidtv.data.COLS
import io.github.lin8x.fluidtv.data.GRADS
import io.github.lin8x.fluidtv.data.Grad
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.i
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.data.sOrNull
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

fun gradBrush(g: Grad, size: Size): Brush {
    val a = g.angle * PI.toFloat() / 180f
    // CSS angles: 0deg points up, clockwise.
    val dx = sin(a); val dy = -cos(a)
    val half = (kotlin.math.abs(size.width * dx) + kotlin.math.abs(size.height * dy)) / 2f
    val c = Offset(size.width / 2, size.height / 2)
    return Brush.linearGradient(*g.stops.map { it.first to Color(it.second) }.toTypedArray(),
        start = c - Offset(dx * half, dy * half), end = c + Offset(dx * half, dy * half))
}

private val noise: ImageBitmap by lazy {
    val r = Random(7); val b = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
    for (y in 0 until 128) for (x in 0 until 128) { val v = r.nextInt(256); b.setPixel(x, y, android.graphics.Color.argb(40, v, v, v)) }
    b.asImageBitmap()
}

fun DrawScope.grain(alpha: Float = .5f) =
    drawRect(ShaderBrush(ImageShader(noise, TileMode.Repeated, TileMode.Repeated)), alpha = alpha, blendMode = BlendMode.Overlay)

/** The landscape picture from the mockup (PHOTO), drawn instead of shipped as a file. */
fun DrawScope.landscape() {
    val sx = size.width / 1280f; val sy = size.height / 720f
    drawRect(Brush.verticalGradient(0f to Color(0xFF1B2550), .62f to Color(0xFFC0607A), 1f to Color(0xFFF2A65A)))
    drawCircle(Color(0xFFFFE2B0).copy(alpha = .9f), 70f * sx, Offset(900f * sx, 250f * sy))
    fun hills(pts: List<Pair<Float, Float>>, c: Long) {
        val p = Path(); p.moveTo(0f, pts[0].second * sy)
        pts.forEach { (x, y) -> p.lineTo(x * sx, y * sy) }
        p.lineTo(size.width, size.height); p.lineTo(0f, size.height); p.close(); drawPath(p, Color(c))
    }
    hills(listOf(0f to 470f, 180f to 330f, 320f to 430f, 520f to 280f, 700f to 420f, 880f to 320f, 1080f to 440f, 1280f to 360f), 0xFF3A2A55)
    hills(listOf(0f to 540f, 200f to 430f, 380f to 520f, 600f to 410f, 820f to 520f, 1000f to 450f, 1280f to 540f), 0xFF241B3D)
    hills(listOf(0f to 620f, 260f to 560f, 520f to 610f, 800f to 560f, 1080f to 620f, 1280f to 590f), 0xFF140F25)
}

/**
 * The background: a base, an effect on top, an animation, then the finish.
 * [a] and [b] are the ambient colours (from the selected app, or the accent).
 */
@Composable
fun Wallpaper(bg: JsonObject, a: Color, b: Color, modifier: Modifier = Modifier, forceStill: Boolean = false) {
    val look = LocalLook.current
    val type = bg["type"].s("Ambient")
    // Colours and the animation clock are State objects read only while drawing, so a colour change or
    // an animation frame redraws the background without recomposing it.
    val ca = animateColorAsState(a, tween(if (look.durMs == 0) 0 else 150), label = "a")
    val cb = animateColorAsState(b, tween(if (look.durMs == 0) 0 else 150), label = "b")
    val animName = bg["anim"].s("None")
    val fx = bg["fx"].s("None")
    // Only run the clock when something on screen moves with it.
    val animate = !forceStill && !look.lite && animName != "None" && look.anim != "Off" && (fx != "None" || (type == "Gradient" && animName == "Flow"))
    val spd = when (bg["speed"].s()) { "Fast" -> 4; "Medium" -> 2; else -> 1 }
    val tS: State<Float> = if (animate) rememberInfiniteTransition(label = "wall").animateFloat(0f, 1f,
        infiniteRepeatable(tween(36_000 / spd, easing = LinearEasing), RepeatMode.Restart), label = "t") else remember { mutableStateOf(.25f) }
    val blur = bg["blur"].i(0)
    val sat = bg["sat"].i(100)
    val accent = look.acc

    // Its own layer: when only the tiles above change, the background is reused instead of redrawn.
    Box(modifier.fillMaxSize().graphicsLayer().background(look.tbg)) {
        // Base layer (blurred and saturated like the mockup's .wb)
        val baseMod = Modifier.fillMaxSize()
            // RenderEffect blur is slow on Android 12's Mali drivers and in Smooth mode: skip it there.
            .then(if (blur > 0 && Build.VERSION.SDK_INT >= 33 && !look.smooth) Modifier.blur((blur * .75f).dp) else Modifier)
            .then(if (sat != 100 && Build.VERSION.SDK_INT >= 31) Modifier.graphicsLayer {
                renderEffect = android.graphics.RenderEffect.createColorFilterEffect(
                    android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(sat / 100f) })).asComposeRenderEffect()
            } else Modifier)
        when (type) {
            "Colour" -> Box(baseMod.background(bg["col"].s("Midnight").let { n -> if (n == "Accent") lerp(look.tbg, accent, .3f) else Color(COLS[n] ?: 0xFF0B1020) }))
            "Gradient" -> Canvas(baseMod) {
                val g = GRADS[bg["grad"].s("Aurora")] ?: GRADS.values.first()
                if (animName == "Flow" && animate) drawRect(gradBrush(g.copy(angle = g.angle + tS.value * 360f), size)) else drawRect(gradBrush(g, size))
            }
            "Photo" -> Canvas(baseMod) { landscape() }
            "Your image" -> bg["img"].sOrNull()?.let { UserImage(it, baseMod) } ?: AmbientS(ca, cb, look.dark, baseMod)
            else -> AmbientS(ca, cb, look.dark, baseMod)
        }
        if (type == "Photo") Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, if (look.dark) Color(0xAA000000) else Color(0xE6EEF1F6)))))
        // Effect
        if (fx != "None") {
            val op = bg["fxop"].i(70) / 100f
            val g = (GRADS[bg["grad"].s("Aurora")] ?: GRADS.values.first()).stops.map { Color(it.second) }
            val pat = bg["pat"].s("Dots")
            Canvas(Modifier.fillMaxSize().graphicsLayer {
                val t = tS.value
                alpha = if (animName == "Breathe" && animate) op * (.6f + .4f * sin(t * 2 * PI.toFloat() * 6)) else op
                if (animName == "Drift" && animate) { translationX = sin(t * 2 * PI.toFloat()) * 40f; translationY = cos(t * 2 * PI.toFloat()) * 24f }
            }) { drawEffect(fx, pat, accent, g, if (animate) tS.value else .25f, animate, animName) }
        }
        // Finish
        val dim = bg["dim"].i(0)
        if (dim > 0) Box(Modifier.fillMaxSize().background(look.tbg.copy(alpha = dim / 100f)))
        if (bg["tint"].b()) Box(Modifier.fillMaxSize().drawBehind { drawRect(accent, alpha = .55f, blendMode = BlendMode.Color) })
        if (bg["vig"].b()) Box(Modifier.fillMaxSize().background(Brush.radialGradient(.45f to Color.Transparent, 1f to Color(0xBB000000))))
        if (bg["grain"].b()) Canvas(Modifier.fillMaxSize()) { grain() }
    }
}

/** [Ambient] with animated colours, read at draw time. */
@Composable
fun AmbientS(a: State<Color>, b: State<Color>, dark: Boolean, modifier: Modifier) = Canvas(modifier) {
    val al = if (dark) .45f else .25f
    drawRect(Brush.radialGradient(listOf(a.value.copy(alpha = al), Color.Transparent), Offset(size.width * .7f, size.height * .25f), size.width * .45f))
    drawRect(Brush.radialGradient(listOf(b.value.copy(alpha = al), Color.Transparent), Offset(size.width * .15f, size.height * .85f), size.width * .4f))
}

@Composable
fun Ambient(a: Color, b: Color, dark: Boolean, modifier: Modifier) = Canvas(modifier) {
    val al = if (dark) .45f else .25f
    drawRect(Brush.radialGradient(listOf(a.copy(alpha = al), Color.Transparent), Offset(size.width * .7f, size.height * .25f), size.width * .45f))
    drawRect(Brush.radialGradient(listOf(b.copy(alpha = al), Color.Transparent), Offset(size.width * .15f, size.height * .85f), size.width * .4f))
}

@Composable
fun UserImage(path: String, modifier: Modifier, scale: ContentScale = ContentScale.Crop) {
    val ctx = LocalContext.current
    val model = remember(path) {
        ImageRequest.Builder(ctx).data(if (path.startsWith("/")) File(path) else path).size(1280, 720).build()
    }
    AsyncImage(model, null, modifier, contentScale = scale)
}

private fun DrawScope.drawEffect(fx: String, pat: String, acc: Color, g: List<Color>, t: Float, anim: Boolean, animName: String) {
    val w = size.width; val h = size.height
    val rnd = Random(11)
    when (fx) {
        "Starfield" -> repeat(120) { k ->
            val x = rnd.nextFloat() * w; val y = rnd.nextFloat() * h; val s = .4f + rnd.nextFloat(); val ph = rnd.nextFloat()
            val tw = if (anim && (animName == "Twinkle" || animName == "Breathe")) (.35f + .65f * ((sin((t * 40 + ph * 6.28f)) + 1) / 2)) else .8f
            drawCircle(Color.White.copy(alpha = tw), 1.6f * s * density, Offset(x, if (anim && animName == "Fall") (y + t * h * 2) % h else y))
        }
        "Mesh" -> listOf(Triple(g.getOrElse(1) { acc }, Offset(.10f, .10f), 620f), Triple(g.getOrElse(2) { acc }, Offset(.55f, .35f), 560f), Triple(acc, Offset(.25f, .60f), 420f))
            .forEachIndexed { k, (c, o, r) ->
                val dx = if (anim) sin(t * 6.28f * (1 + k * .3f)) * 60f else 0f
                val cx = o.x * w + r * .75f * density / 2 + dx; val cy = o.y * h + r * .75f * density / 2
                drawCircle(Brush.radialGradient(listOf(c.copy(alpha = .75f), Color.Transparent), Offset(cx, cy), r * .75f * density / 1.6f), r * .75f * density / 1.6f, Offset(cx, cy))
            }
        "Pattern" -> drawPattern(pat, acc)
        "Bokeh" -> repeat(26) {
            val s = (40 + rnd.nextFloat() * 160) * .75f * density / 2; val x = rnd.nextFloat() * w; val y0 = rnd.nextFloat() * h; val o = .15f + rnd.nextFloat() * .35f
            val y = if (anim) (y0 - t * h * .5f + h) % h else y0
            drawCircle(Brush.radialGradient(listOf(acc.copy(alpha = o), acc.copy(alpha = o * .4f), Color.Transparent), Offset(x, y), s), s, Offset(x, y))
        }
        "Aurora" -> repeat(3) { k ->
            val c = listOf(Color(0xFF25C08F), acc, Color(0xFF8C4DFF))[k]
            val yy = h * (.18f + k * .12f) + (if (anim) sin(t * 6.28f + k) * 30f else 0f)
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, c.copy(alpha = .45f), Color.Transparent), yy - h * .15f, yy + h * .15f))
        }
        "Snow", "Rain" -> {
            val rain = fx == "Rain"
            repeat(if (rain) 110 else 90) {
                val x = rnd.nextFloat() * w; val y0 = rnd.nextFloat() * h; val s = .5f + rnd.nextFloat()
                val y = if (anim) (y0 + t * h * (if (rain) 12 else 3) * s) % h else y0
                if (rain) drawLine(Color.White.copy(alpha = .35f), Offset(x, y), Offset(x - 3f, y + 14f * s * density), 1.2f * density)
                else drawCircle(Color.White.copy(alpha = .8f), 2f * s * density, Offset(x + (if (anim) sin(t * 30 + x) * 8f else 0f), y))
            }
        }
        "Grid" -> {
            val c = acc.copy(alpha = .35f); val horizon = h * .55f
            val off = if (anim) (t * 40 % 1f) else 0f
            for (k in 0..14) { val y = horizon + (h - horizon) * ((k + off) / 14f).let { it * it }; drawLine(c, Offset(0f, y), Offset(w, y), 1.5f) }
            for (k in -12..12) drawLine(c, Offset(w / 2 + k * w / 24f * .2f, horizon), Offset(w / 2 + k * w / 12f, h), 1.5f)
        }
    }
}

private fun DrawScope.drawPattern(pat: String, acc: Color) {
    val w = size.width; val h = size.height; val u = density * .75f
    when (pat) {
        "Dots" -> { val s = 26 * u; var y = 0f; while (y < h) { var x = 0f; while (x < w) { drawCircle(acc.copy(alpha = .4f), 2.2f * u, Offset(x, y)); x += s }; y += s } }
        "Grid" -> { val s = 40 * u; var x = 0f; while (x < w) { drawLine(acc.copy(alpha = .22f), Offset(x, 0f), Offset(x, h), u); x += s }; var y = 0f; while (y < h) { drawLine(acc.copy(alpha = .22f), Offset(0f, y), Offset(w, y), u); y += s } }
        "Waves" -> { val sx = 44 * u; val sy = 22 * u; var y = 0f; while (y < h + sy) { var x = 0f; while (x < w + sx) { drawArc(acc.copy(alpha = .25f), 180f, 180f, false, Offset(x - 20 * u, y - 20 * u + sy), Size(40 * u, 40 * u), style = Stroke(2 * u)); x += sx }; y += sy } }
        "Diagonal" -> { val s = 22 * u; var k = -h; while (k < w) { drawLine(acc.copy(alpha = .16f), Offset(k, h), Offset(k + h, 0f), 2 * u); k += s } }
        "Checks" -> { val s = 28 * u; var y = 0f; var r = 0; while (y < h) { var x = if (r % 2 == 0) 0f else s; while (x < w) { drawRect(acc.copy(alpha = .14f), Offset(x, y), Size(s, s)); x += 2 * s }; y += s; r++ } }
    }
}

/** Slideshow of the user's photos (photo items and images in the FluidTV folder). */
@Composable
fun PhotoFrame(modifier: Modifier, interval: Long = 8000, motion: String = "Still") {
    val ctl = LocalCtl.current
    val pics = remember(ctl.items) { photoSources(ctl) }
    var ix by remember { mutableIntStateOf(0) }
    LaunchedEffect(pics) { while (pics.size > 1) { delay(interval); ix = (ix + 1) % pics.size } }
    if (pics.isEmpty()) {
        Canvas(modifier) { landscape() }
    } else {
        val z = if (motion == "Slow zoom") rememberInfiniteTransition(label = "kb").animateFloat(1f, 1.12f, infiniteRepeatable(tween(26_000), RepeatMode.Reverse), label = "z").value else 1f
        Box(modifier.graphicsLayer { scaleX = z; scaleY = z }) { UserImage(pics[ix % pics.size], Modifier.fillMaxSize()) }
    }
}

fun photoSources(ctl: Ctl): List<String> {
    val fromItems = ctl.items.values.filter { it.src == "photo" }.mapNotNull { it.uri }
    val dir = io.github.lin8x.fluidtv.feature.Files.root(ctl)
    val fromFolder = runCatching {
        dir.walkTopDown().maxDepth(3).filter { it.isFile && it.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp") }.take(200).map { it.absolutePath }.toList()
    }.getOrDefault(emptyList())
    return (fromItems + fromFolder).distinct()
}

/** Keeps the grey-scale matrix around for Mono icons. */
val MONO = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
