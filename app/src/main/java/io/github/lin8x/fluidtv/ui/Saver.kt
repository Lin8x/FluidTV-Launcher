package io.github.lin8x.fluidtv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import io.github.lin8x.fluidtv.FluidApp
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.i
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.feature.wmo

/** The screensaver (mockup ssHTML). [preview] draws it small inside Settings. */
@Composable
fun Saver(preview: Boolean = false, photosOnly: Boolean = false) {
    val ctl = LocalCtl.current; val look = LocalLook.current; val live = FluidApp.app.live
    val o = ctl.S["ss"].obj()
    val k = if (preview) .33f else 1f
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when (if (photosOnly) "Photos slideshow" else o["src"].s()) {
            "Same as my background" -> Wallpaper(ctl.S["bg"].obj(), look.acc, Color.Black, forceStill = preview)
            "Its own background" -> Wallpaper(o["b"].obj(), look.acc, Color.Black, forceStill = preview)
            "Black" -> {}
            else -> PhotoFrame(Modifier.fillMaxSize(), 12_000, o["motion"].s("Slow zoom"))
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = o["dim"].i(20) / 100f)))
        if (photosOnly) return@Box
        val col = when (o["col"].s()) { "Accent" -> look.acc; "Warm" -> Color(0xFFFFD9A8); "Soft grey" -> Color(0xFFB8BCC6); else -> Color.White }
        val fam = when (o["font"].s()) { "Serif" -> FontFamily.Serif; "Mono" -> FontFamily.Monospace; else -> Jakarta }
        val wgt = when (o["font"].s()) { "Light" -> FontWeight(300); "Rounded" -> FontWeight(700); else -> FontWeight(800) }
        val align = when (o["pos"].s()) { "Bottom right" -> Alignment.BottomEnd; "Top left" -> Alignment.TopStart; "Top right" -> Alignment.TopEnd; "Centre" -> Alignment.Center; else -> Alignment.BottomStart }
        val shift = if (o["shift"].b() && !preview) ((live.minute % 7) - 3).toInt() * 6 else 0
        Column(Modifier.align(align).padding(horizontal = (72 * k).u, vertical = (64 * k).u).offset(shift.u, (shift / 2).u),
            horizontalAlignment = if (align == Alignment.Center) Alignment.CenterHorizontally else if (align == Alignment.BottomEnd || align == Alignment.TopEnd) Alignment.End else Alignment.Start) {
            if (o["clock"].b()) BasicText(clockText(ctl, live.minute), style = TextStyle(color = col, fontSize = (o["size"].i(120) * k).f, fontWeight = wgt, fontFamily = fam))
            val line = listOfNotNull(if (o["date"].b()) todayText(live.minute) else null,
                if (o["weather"].b()) live.weather?.let { "${it.temp}${ctl.str("unit", "°F")}, ${wmo(it.code).first.lowercase()}" } else null).joinToString(" · ")
            if (line.isNotEmpty()) T(line, (22 * k).toInt().coerceAtLeast(8), 600, col.copy(alpha = .9f))
            if (o["text"].s().isNotEmpty()) T(o["text"].s(), (26 * k).toInt().coerceAtLeast(8), 700, col, lines = 2, align = TextAlign.Start)
            if (o["playing"].b()) live.playing?.let { p -> Row { Glyph("note", Modifier.size((20 * k).u), col); T(" ${p.title} · ${p.sub}", (18 * k).toInt().coerceAtLeast(8), 600, col) } }
        }
        if (!preview) T("Any button wakes the TV", 14, 500, Color.White.copy(alpha = .55f), Modifier.align(Alignment.BottomEnd).padding(20.u))
    }
}
