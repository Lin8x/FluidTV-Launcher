package io.github.lin8x.fluidtv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lin8x.fluidtv.R
import io.github.lin8x.fluidtv.data.ACCENTS
import io.github.lin8x.fluidtv.data.ACC_MATCH
import io.github.lin8x.fluidtv.data.at
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.i
import io.github.lin8x.fluidtv.data.s
import kotlinx.serialization.json.JsonObject
import java.util.Calendar

/** Mockup pixels (1280x720) to dp: Android TV lays out at 960x540 dp. */
val Number.u: Dp get() = (toFloat() * 0.75f).dp
val Number.f: TextUnit get() = (toFloat() * 0.75f).sp

@OptIn(ExperimentalTextApi::class)
private fun jw(w: Int) = Font(R.font.jakarta, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
val Jakarta = FontFamily(jw(400), jw(500), jw(600), jw(700), jw(800))

fun c(v: Long) = Color(v)

/** Everything the screens need to draw in the current look. Built from the profile's settings. */
@Immutable
data class Look(
    val dark: Boolean, val tbg: Color, val tfg: Color, val tmut: Color, val card: Color, val card2: Color,
    val acc: Color, val ring: Color, val sel: Color, val selfg: Color, val clk: Color, val rowt: Color, val bar: Color,
    val radius: Int, val corner: String, val shape: String, val size: String, val names: String, val icon: String,
    val fx: String, val shadow: String, val stroke: String, val gloss: String, val duo: String,
    val grain: Boolean, val reflect: Boolean, val rstr: Int, val inner: Boolean, val sat: Int, val bri: Int,
    val anim: String, val lite: Boolean, val rowt_: Boolean, val bars: String,
    val pbStyle: String, val pbPos: String, val pbH: Int, val pbCol: String, val pbTrack: Boolean, val pbPct: Boolean,
    val glowBg: Boolean, val match: Boolean,
) {
    val durMs: Int get() = when (anim) { "Snappy" -> 110; "Smooth" -> 120; "Off" -> 0; else -> 200 }
    val dur2Ms: Int get() = when (anim) { "Snappy" -> 140; "Smooth" -> 160; "Off" -> 0; else -> 280 }
    /** Minimal motion for 2 GB boxes: short tweens, no spring, lighter shadows; same look. */
    val smooth: Boolean get() = anim == "Smooth" || lite
    fun mix(a: Color, b: Color, t: Float) = lerp(a, b, t)
}

fun themeDark(s: JsonObject): Boolean = when (s.at("theme").s("Dark")) {
    "Light" -> false
    "Auto" -> Calendar.getInstance().get(Calendar.HOUR_OF_DAY) !in 7..18
    else -> true
}

fun buildLook(s: JsonObject, matchColor: Color?, lowRam: Boolean, smallRam: Boolean = lowRam): Look {
    val dark = themeDark(s)
    val accIx = s.at("acc").i(0)
    val acc = if (accIx == ACC_MATCH) (matchColor ?: Color(ACCENTS[0].dark)) else Color(ACCENTS.getOrElse(accIx) { ACCENTS[0] }.let { if (dark) it.dark else it.light })
    val tbg = if (dark) Color(0xFF07090F) else Color(0xFFEEF1F6)
    val tfg = if (dark) Color(0xFFEEF1F8) else Color(0xFF10131A)
    val tmut = if (dark) Color(0xFF98A1B6) else Color(0xFF586074)
    val card = if (dark) Color(0x14FFFFFF) else Color(0x0C000000)
    val card2 = if (dark) Color(0x24FFFFFF) else Color(0x1C000000)
    fun t(k: String) = s.at("accT.$k").b()
    val lite = when (s.at("lite").s("Auto")) { "On" -> true; "Off" -> false; else -> lowRam }
    return Look(
        dark, tbg, tfg, tmut, card, card2, acc,
        ring = if (t("ring")) acc else tfg,
        sel = if (t("sel")) acc else tfg,
        selfg = if (t("sel")) (if (dark || accIx == ACC_MATCH) Color(0xFF07090F) else Color.White) else tbg,
        clk = if (t("clock")) acc else tfg,
        rowt = if (t("rowt")) acc else tfg,
        bar = if (t("bars")) acc else tfg,
        radius = s.at("radius").i(18), corner = s.at("corner").s("Rounded"), shape = s.at("shape").s("Wide"),
        size = s.at("size").s("M"), names = s.at("names").s("Focused"), icon = s.at("icon").s("Original"),
        fx = s.at("fx").s("Lift"), shadow = s.at("e.shadow").s("Soft"), stroke = s.at("e.stroke").s("None"),
        gloss = s.at("e.gloss").s("None"), duo = s.at("e.duo").s("Off"), grain = s.at("e.grain").b(),
        reflect = s.at("e.reflect").b(), rstr = s.at("e.rstr").i(40), inner = s.at("e.inner").b(),
        sat = s.at("e.sat").i(100), bri = s.at("e.bri").i(100),
        anim = when (val a = s.at("anim").s("Auto")) {
            "Auto" -> if (lite) "Snappy" else if (smallRam) "Smooth" else "Fluid"
            "Fluid" -> if (lite) "Snappy" else "Fluid"
            else -> a
        }, lite = lite,
        rowt_ = s.at("rowt").b(), bars = s.at("bars").s("Continue row only"),
        pbStyle = s.at("pb.style").s("Line"), pbPos = s.at("pb.pos").s("Inside bottom"), pbH = s.at("pb.h").i(3),
        pbCol = s.at("pb.col").s("Accent"), pbTrack = s.at("pb.track").b(), pbPct = s.at("pb.pct").b(),
        glowBg = t("glow"), match = accIx == ACC_MATCH,
    )
}

val LocalLook = staticCompositionLocalOf<Look> { error("no look") }
val LocalCtl = staticCompositionLocalOf<Ctl> { error("no ctl") }
val LocalFocusRoot = compositionLocalOf<FocusRoot> { FocusRoot("none") }
val LocalFg = compositionLocalOf { Color.White }

@Composable
fun ProvideLook(look: Look, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLook provides look, LocalFg provides look.tfg, content = content)

@Composable
fun rememberLook(ctl: Ctl, match: Color?): Look {
    val s = ctl.S
    return remember(s, match, ctl.lowRam) { buildLook(s, match, ctl.lowRam, ctl.smallRam) }
}

