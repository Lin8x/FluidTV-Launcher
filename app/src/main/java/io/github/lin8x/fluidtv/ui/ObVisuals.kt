package io.github.lin8x.fluidtv.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import io.github.lin8x.fluidtv.R
import io.github.lin8x.fluidtv.data.PERMS
import io.github.lin8x.fluidtv.data.PERM_ICON
import io.github.lin8x.fluidtv.data.i
import io.github.lin8x.fluidtv.data.obj
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * The animated picture on the left of each setup step (mockup v6j, obVis). Every animation is a
 * transform or alpha in graphicsLayer, so nothing re-measures while it runs. In Lite mode, or with
 * animations off, the pictures are still drawn but stand still.
 */

private val OB_COLS = listOf(Color(0xFF3F6CFF), Color(0xFFE0467C), Color(0xFF25C08F), Color(0xFFF2A23A), Color(0xFF8C4DFF), Color(0xFF2FA6E8))

/** A 0..1 clock that loops every [ms], or a fixed 0 when animations are off. */
@Composable
private fun loop(ms: Int, on: Boolean): State<Float> {
    if (!on) return remember { mutableStateOf(0f) }
    val t = rememberInfiniteTransition(label = "ob")
    return t.animateFloat(0f, 1f, infiniteRepeatable(tween(ms, easing = LinearEasing), RepeatMode.Restart), label = "obt")
}

/** 0..1 ease between [a] and [b] of a 0..1 clock, 1 after it. */
private fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f).let { FastOutSlowInEasing.transform(it) }

/** A pop-in: scale .3 → 1 and fade in, after [delayMs]. */
@Composable
private fun popIn(delayMs: Int, on: Boolean): State<Float> {
    val a = remember { Animatable(if (on) 0f else 1f) }
    LaunchedEffect(Unit) { if (on) { kotlinx.coroutines.delay(delayMs.toLong()); a.animateTo(1f, tween(320, easing = FastOutSlowInEasing)) } }
    return a.asState()
}

private fun Modifier.pop(p: Float) = graphicsLayer { val s = .3f + .7f * p; scaleX = s; scaleY = s; alpha = p }

@Composable
fun ObVisual(s: String, o: Map<String, Any?>, gen: Int) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val on = !look.lite && look.durMs > 0
    // The panel slides up and fades in each time the step changes.
    val enter = remember { Animatable(if (on) 0f else 1f) }
    LaunchedEffect(Unit) { if (on) enter.animateTo(1f, tween(280, easing = FastOutSlowInEasing)) }
    val shape = RoundedCornerShape(32.u)
    Box(
        Modifier.width(500.u).height(440.u)
            .graphicsLayer { alpha = enter.value; translationY = (1 - enter.value) * 16.u.toPx(); val sc = .98f + .02f * enter.value; scaleX = sc; scaleY = sc }
            .clip(shape).background(Brush.linearGradient(listOf(lerp(Color(0xFF10131C), look.acc, .22f), Color(0xFF0B0E16)), Offset.Zero, Offset(380f, 900f)))
            .border(1.u, Color(0x12FFFFFF), shape),
        contentAlignment = Alignment.Center,
    ) {
        when (s) {
            "welcome" -> Welcome(on)
            "name" -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.u)) {
                val p = popIn(0, on).value
                val owner = ctl.profiles.first { it.kind == "owner" }
                Box(Modifier.size(130.u).pop(p).clip(CircleShape).background(Color(owner.c)), contentAlignment = Alignment.Center) {
                    T(((o["name"] as? String)?.firstOrNull()?.uppercase() ?: "?"), 58, 800, Color.White)
                }
                T((o["name"] as? String)?.ifEmpty { null } ?: "Your name", 28, 800)
                T("Shows on your profile and the lock screen", 14, 500, look.tmut)
            }
            "people" -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val who = o["people"]
                Row(horizontalArrangement = Arrangement.spacedBy(18.u)) {
                    ctl.profiles.filter { it.kind != "decoy" }.filter { p -> when (who) { "me" -> p.kind == "owner"; "guest" -> p.kind != "kids"; else -> true } }
                        .forEachIndexed { k, p -> Box(Modifier.pop(popIn(k * 250, on).value)) { Avatar(p, 96) } }
                }
                T(when (who) { "me" -> "Just you. No picker at start."; "guest" -> "You and a Guest. A picker shows at start."; else -> "You, Kids and Guest. A picker shows at start." },
                    16, 600, look.tmut, Modifier.padding(top = 18.u))
            }
            "home" -> HomeVis(on, o["home"] != "acc")
            "adb" -> AdbGuideVis()
            "perms" -> androidx.compose.runtime.key(o["pi"], o["pq"]) { PermsVis(o, on, gen) }
            "layout" -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.u)) {
                MiniLayout((o["mode"] as? String) ?: "Fluid", on); T("${o["mode"] ?: "Fluid"} mode", 17, 700, look.tmut)
            }
            "look" -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.u)) {
                val t = loop(4000, on).value
                Row(horizontalArrangement = Arrangement.spacedBy(16.u)) {
                    OB_COLS.take(4).forEachIndexed { k, c ->
                        // Each tile takes focus in turn: grow and get the white ring for a quarter of the loop.
                        val f = if (!on) (if (k == 0) 1f else 0f) else { val x = ((t - k * .25f) % 1f + 1f) % 1f; if (x < .2f) 1f else if (x < .25f) 1 - (x - .2f) / .05f else 0f }
                        val r = RoundedCornerShape(14.u)
                        Box(Modifier.size(90.u, 64.u).graphicsLayer { val sc = 1f + .15f * f; scaleX = sc; scaleY = sc }
                            .clip(r).background(Brush.linearGradient(listOf(c, Color(0xFF0B0E16)))).border((3 * f).u, Color.White.copy(alpha = f), r))
                    }
                }
                T((o["preset"] as? String) ?: "Shelf", 17, 700, look.tmut)
            }
            "remote" -> RemoteVis(on)
            "lock" -> LockVis(o, on, gen)
            "connect" -> NetVis(on)
            else -> {
                val p = popIn(0, on).value; val t = loop(3000, on).value
                val pulse = 1f + .06f * sin(t * 2 * PI.toFloat()).let { if (it > 0) it else 0f }
                Box(Modifier.size(150.u).pop(p).graphicsLayer { scaleX = pulse; scaleY = pulse }.clip(CircleShape).background(look.acc), contentAlignment = Alignment.Center) {
                    T("✓", 80, 900, Color.White)
                }
            }
        }
    }
}

/** The logo breathing in the middle, six tiles orbiting it. */
@Composable
private fun Welcome(on: Boolean) {
    val t = loop(8000, on).value; val b = loop(3000, on).value
    Box(Modifier.size(300.u), contentAlignment = Alignment.Center) {
        OB_COLS.forEachIndexed { k, c ->
            val a = (k / 6f + t) * 2 * PI.toFloat()
            Box(Modifier.size(46.u, 34.u).graphicsLayer { translationX = cos(a) * 150.u.toPx(); translationY = sin(a) * 150.u.toPx(); alpha = .85f }
                .clip(RoundedCornerShape(10.u)).background(c))
        }
        val s = 1f + .06f * sin(b * PI.toFloat())
        Image(painterResource(R.drawable.ic_logo), null, Modifier.size(150.u).graphicsLayer { scaleX = s; scaleY = s })
    }
}

/** A remote whose Home button pulses, a moving dashed line, and a TV that lights up with FluidTV. */
@Composable
private fun HomeVis(on: Boolean, adb: Boolean) {
    val look = LocalLook.current
    val t = loop(2000, on).value; val dash = loop(1000, on).value
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.u)) {
            Box(Modifier.size(74.u, 200.u).clip(RoundedCornerShape(37.u)).background(Color(0xFF1D2230)).border(2.u, Color(0x18FFFFFF), RoundedCornerShape(37.u))) {
                Box(Modifier.offset(12.u, 22.u).size(50.u).border(2.u, Color(0x30FFFFFF), CircleShape))
                val press = if (t < .3f) t / .3f else if (t < .6f) 1 - (t - .3f) / .3f else 0f
                Box(Modifier.offset(25.u, 96.u).size(24.u).graphicsLayer { val sc = 1f - .15f * press; scaleX = sc; scaleY = sc }
                    .border((14 * press).u, look.acc.copy(alpha = .6f * (1 - press)), CircleShape).clip(CircleShape).background(look.acc))
            }
            DashLine(80, dash, look.acc)
            val lit = if (!on) 1f else seg(t, .25f, .45f)
            Box(Modifier.size(170.u, 110.u).clip(RoundedCornerShape(12.u)).background(Color(0xFF0B0E16)).border(4.u, Color(0xFF2A3040), RoundedCornerShape(12.u)), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_logo), null, Modifier.size(70.u).graphicsLayer { alpha = .4f + .6f * lit })
            }
        }
        T("Press Home → FluidTV opens", 16, 600, look.tmut, Modifier.padding(top = 16.u))
        if (adb && tvIp().isNotEmpty()) Box(Modifier.padding(top = 12.u).clip(RoundedCornerShape(99.u)).background(Color(0x1FFFFFFF)).padding(horizontal = 14.u, vertical = 6.u)) {
            T("This TV · ${tvIp()}", 14, 700)
        }
    }
}

/** Setup's Home step with ADB chosen: the whole ADB guide in the panel, so nobody has to go looking for it. */
@Composable
private fun AdbGuideVis() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val done by androidx.compose.runtime.produceState(io.github.lin8x.fluidtv.feature.Perms.a11yOn(ctl.ctx)) {
        while (true) { kotlinx.coroutines.delay(1500); value = io.github.lin8x.fluidtv.feature.Perms.a11yOn(ctl.ctx) }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 26.u, vertical = 22.u), verticalArrangement = Arrangement.spacedBy(8.u)) {
        T("ADB in 5 steps · about 2 minutes", 17, 800)
        OB_ADB_STEPS.forEachIndexed { i, t ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.u)) {
                Box(Modifier.size(22.u).clip(CircleShape).background(look.acc.copy(alpha = .25f)), contentAlignment = Alignment.Center) { T("${i + 1}", 12, 800, look.acc) }
                Column(Modifier.weight(1f)) {
                    T(t, 13, 500, lines = 2)
                    if (i == 2) Box(Modifier.padding(top = 4.u).fillMaxWidth().clip(RoundedCornerShape(8.u)).background(Color(0x40000000)).padding(horizontal = 8.u, vertical = 6.u)) {
                        androidx.compose.foundation.text.BasicText(adbCommand(tvIp()), style = androidx.compose.ui.text.TextStyle(color = look.tfg, fontSize = 10.f, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace), maxLines = 3)
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        if (done) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.u)) {
            Box(Modifier.size(30.u).clip(CircleShape).background(Color(0xFF2FBF71)), contentAlignment = Alignment.Center) { T("✓", 16, 800, Color.White) }
            T("Done, your PC set it up", 16, 800)
        } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.u)) {
            Column(Modifier.weight(1f)) {
                T(if (tvIp().isNotEmpty()) "This TV · ${tvIp()}" else "This TV · not on a network", 15, 800)
                T("Scan for these steps on your phone", 12, 500, look.tmut)
            }
            Qr("https://github.com/Lin8x/FluidTV-Launcher/blob/main/docs/adb.md", 74)
        }
    }
}

/** The short steps setup shows (the full ones are on the ADB screen, ADB_STEPS). */
val OB_ADB_STEPS = listOf(
    "On this TV: Settings › System › About. Press OK on Android TV OS build 7 times.",
    "Back › Developer options › turn on Network debugging (or Wireless debugging).",
    "On a PC on the same Wi-Fi, paste this in a terminal:",
    "On the TV, pick Always allow from this computer.",
    "When the PC says Done, press Check it worked.",
)

/** A dashed line whose dashes march to the right. */
@Composable
private fun DashLine(w: Int, phase: Float, c: Color) {
    Canvas(Modifier.size(w.u, 4.u)) {
        val d = 10.u.toPx(); val g = 8.u.toPx()
        drawLine(c, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), size.height,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(d, g), -phase * (d + g)))
    }
}

/** The permission icons popping in (green when allowed), or Android's dialog while one is asked. */
@Composable
@Suppress("UNUSED_PARAMETER")
private fun PermsVis(o: Map<String, Any?>, on: Boolean, gen: Int) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val pq = o["pq"] as? List<*>
    val pi = (o["pi"] as? Int) ?: 0
    val k = pq?.getOrNull(pi) as? String
    if (k != null) {
        val (_, lab, why) = PERMS.first { it.first == k }
        Box(Modifier.fillMaxSize().background(Color(0x66000000)), contentAlignment = Alignment.Center) {
            Column(Modifier.width(360.u).pop(popIn(0, on).value).clip(RoundedCornerShape(26.u)).background(Color(0xFF2A2F3A)).padding(26.u),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.u)) {
                Glyph(PERM_ICON[k] ?: "gear", Modifier.size(34.u), look.acc)
                T("Allow FluidTV to use ${lab.lowercase()}?", 19, 800, Color.White, lines = 2, align = TextAlign.Center)
                T(why, 14, 500, Color(0xFFC8CDD8), lines = 3, align = TextAlign.Center)
                T("Android · ${pi + 1} of ${pq.size}", 12, 600, Color(0xFF8A93A6), Modifier.padding(top = 6.u))
            }
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(18.u)) {
        PERMS.chunked(4).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(18.u)) {
                row.forEachIndexed { c, (key) ->
                    val v = if (io.github.lin8x.fluidtv.feature.Perms.granted(ctl.ctx, key)) 1 else ctl.D("ob").obj()[key]?.i(-1)
                    val (bg, fg) = when (v) { 1 -> Color(0x332FBF71) to Color(0xFF5FD38D); 0 -> Color(0x26FF8A5B) to Color(0xFFFF8A5B); else -> Color(0x12FFFFFF) to look.tfg }
                    Box(Modifier.size(70.u).pop(popIn((r * 4 + c) * 150, on).value).clip(RoundedCornerShape(20.u)).background(bg), contentAlignment = Alignment.Center) {
                        Glyph(PERM_ICON[key] ?: "gear", Modifier.size(30.u), fg)
                    }
                }
            }
        }
    }
}

/** A small drawing of each home layout, with the focus ring hopping between tiles. */
@Composable
private fun MiniLayout(mode: String, on: Boolean) {
    val t = loop(4000, on).value
    val shape = RoundedCornerShape(16.u)
    val bg = when (mode) {
        "X" -> Brush.linearGradient(listOf(Color(0xFF0B0E16), Color(0xFF0B0E16)))
        "P" -> Brush.linearGradient(listOf(Color(0xFF3A1D6A), Color(0xFF0B0E16)))
        "S" -> Brush.linearGradient(listOf(Color(0xFFE9EBEF), Color(0xFFE9EBEF)))
        else -> Brush.verticalGradient(listOf(Color(0xFF1E2A6A), Color(0xFF0B0E16)), endY = 300f)
    }
    val blk = Color(0x26FFFFFF); val r6 = RoundedCornerShape(6.u)
    // Ring hop: 0..15% at the first tile, 30..45% at the next, then back.
    val hop = if (!on) 0f else seg(t, .15f, .3f) - seg(t, .45f, .6f)
    Box(Modifier.size(400.u, 230.u).clip(shape).background(bg).border(3.u, Color(0xFF2A3040), shape)) {
        when (mode) {
            "X" -> {
                Row(Modifier.fillMaxSize().padding(18.u), horizontalArrangement = Arrangement.spacedBy(8.u)) {
                    Box(Modifier.weight(2f).fillMaxSize().clip(r6).background(Color(0xFF3F6CFF)))
                    repeat(2) { Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.u)) { repeat(3) { Box(Modifier.weight(1f).fillMaxWidth().clip(r6).background(Color(0x663F6CFF))) } } }
                }
                Ring(15 + 194 * hop, 15f, 186 - 101 * hop, 200f)
            }
            "P" -> {
                Row(Modifier.offset(18.u, 18.u), horizontalArrangement = Arrangement.spacedBy(8.u)) { repeat(6) { Box(Modifier.size(34.u).clip(r6).background(blk)) } }
                Column(Modifier.offset(18.u, 120.u), verticalArrangement = Arrangement.spacedBy(8.u)) {
                    Box(Modifier.size(170.u, 14.u).clip(r6).background(blk)); Box(Modifier.size(110.u, 8.u).clip(r6).background(blk))
                }
                Ring(15 + 42 * hop, 15f, 40f, 40f)
            }
            "S" -> {
                Row(Modifier.offset(18.u, 50.u).width(364.u), horizontalArrangement = Arrangement.spacedBy(10.u)) { repeat(4) { Box(Modifier.weight(1f).height(90.u).clip(r6).background(Color(0xFF3F6CFF))) } }
                Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 30.u).width(200.u), horizontalArrangement = Arrangement.SpaceBetween) {
                    repeat(5) { Box(Modifier.size(22.u).clip(CircleShape).background(Color(0xFF9AA3B3))) }
                }
                Ring(15 + 93 * hop, 47f, 83f, 96f, Color(0xFF07090F))
            }
            else -> {
                Column(Modifier.offset(18.u, 30.u), verticalArrangement = Arrangement.spacedBy(8.u)) {
                    Box(Modifier.size(150.u, 12.u).clip(r6).background(blk)); Box(Modifier.size(100.u, 8.u).clip(r6).background(blk))
                }
                listOf(120, 175).forEach { y -> Row(Modifier.offset(18.u, y.u).width(364.u), horizontalArrangement = Arrangement.spacedBy(10.u)) { repeat(5) { Box(Modifier.weight(1f).height(44.u).clip(r6).background(blk)) } } }
                Ring(15 + 74 * hop, 117f, 65f, 50f)
            }
        }
    }
}

@Composable
private fun BoxScope.Ring(x: Float, y: Float, w: Float, h: Float, c: Color = Color.White) {
    Box(Modifier.offset(x.u, y.u).size(w.u, h.u).border(3.u, c, RoundedCornerShape(8.u)))
}

/** The big remote: Up, OK, Menu and Back light up in turn next to what they do. */
@Composable
private fun RemoteVis(on: Boolean) {
    val look = LocalLook.current
    val t = loop(8000, on).value
    fun lit(k: Int) = if (!on) (if (k == 0) 1f else 0f) else { val x = ((t - k * .25f) % 1f + 1f) % 1f; if (x < .2f) 1f else if (x < .25f) 1 - (x - .2f) / .05f else 0f }
    Row(horizontalArrangement = Arrangement.spacedBy(34.u), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(110.u, 300.u).clip(RoundedCornerShape(55.u)).background(Color(0xFF1D2230)).border(2.u, Color(0x18FFFFFF), RoundedCornerShape(55.u))) {
            fun key(x: Int, y: Int, w: Int, h: Int, round: Boolean, l: Float) = Modifier.offset(x.u, y.u).size(w.u, h.u)
                .clip(if (round) CircleShape else RoundedCornerShape(5.u)).background(lerp(Color(0x26FFFFFF), look.acc, l))
            Box(key(45, 30, 20, 16, false, lit(0))); Box(key(45, 94, 20, 16, false, 0f))
            Box(key(18, 62, 16, 20, false, 0f)); Box(key(76, 62, 16, 20, false, 0f))
            Box(key(38, 55, 34, 34, true, lit(1)))
            Box(key(22, 140, 26, 26, true, lit(3))); Box(key(62, 140, 26, 26, true, lit(2)))
        }
        Column(verticalArrangement = Arrangement.spacedBy(14.u)) {
            listOf("Arrows move", "OK opens", "Hold OK or Menu: options", "Back goes back").forEachIndexed { k, s ->
                val l = lit(k)
                T(s, 18, 700, modifier = Modifier.graphicsLayer { alpha = .35f + .65f * l; translationX = 6.u.toPx() * l })
            }
        }
    }
}

/** A lock that breathes, and the PIN dots or password typing themselves in. */
@Composable
@Suppress("UNUSED_PARAMETER")
private fun LockVis(o: Map<String, Any?>, on: Boolean, gen: Int) {
    val look = LocalLook.current
    val b = loop(3000, on).value; val t = loop(2400, on).value
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.u)) {
        val s = 1f + .06f * sin(b * PI.toFloat())
        Glyph("lock", Modifier.size(80.u).graphicsLayer { scaleX = s; scaleY = s }, look.acc)
        Box(Modifier.size(260.u, 56.u).clip(RoundedCornerShape(16.u)).background(Color(0x12FFFFFF)), contentAlignment = Alignment.Center) {
            when (o["lock"]) {
                "none" -> T("No lock", 20, 700)
                "pw" -> { val n = if (!on) 8 else (seg(t, 0f, .7f) * 8).toInt(); T("•".repeat(n).padEnd(8, ' '), 26, 700, Color.White) }
                else -> Row(horizontalArrangement = Arrangement.spacedBy(12.u)) {
                    repeat(4) { k -> val p = if (!on) 1f else seg(t, k * .125f, k * .125f + .15f) - seg(t, .8f, .95f)
                        Box(Modifier.size(14.u).graphicsLayer { scaleX = p; scaleY = p }.clip(CircleShape).background(Color.White)) }
                }
            }
        }
        if (o["lockSet"] == true) T("✓ ${if (o["lock"] == "pw") "Password" else "PIN"} saved", 16, 800, Color(0xFF5FD38D))
    }
}

/** This TV linked to your server and your phone with marching dashed lines. */
@Composable
private fun NetVis(on: Boolean) {
    val look = LocalLook.current
    val dash = loop(1000, on).value
    Box(Modifier.size(420.u, 300.u)) {
        Canvas(Modifier.fillMaxSize()) {
            val d = 10.u.toPx(); val g = 8.u.toPx(); val pe = PathEffect.dashPathEffect(floatArrayOf(d, g), -dash * (d + g))
            val from = Offset(115.u.toPx(), 140.u.toPx())
            drawLine(look.acc, from, Offset(320.u.toPx(), 60.u.toPx()), 4.u.toPx(), pathEffect = pe)
            drawLine(look.acc, from, Offset(320.u.toPx(), 235.u.toPx()), 4.u.toPx(), pathEffect = pe)
        }
        NetNode("play", "This TV", Modifier.offset(20.u, 100.u))
        NetNode("shield", "Server", Modifier.align(Alignment.TopEnd).offset((-20).u, 10.u))
        NetNode("phone", "Phone", Modifier.align(Alignment.BottomEnd).offset((-20).u, 0.u))
    }
}

@Composable
private fun NetNode(g: String, label: String, m: Modifier) {
    val look = LocalLook.current
    Column(m, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.u)) {
        Box(Modifier.size(92.u).clip(RoundedCornerShape(20.u)).background(Color(0x14FFFFFF)), contentAlignment = Alignment.Center) { Glyph(g, Modifier.size(60.u), look.tfg) }
        T(label, 13, 700, look.tmut)
    }
}

