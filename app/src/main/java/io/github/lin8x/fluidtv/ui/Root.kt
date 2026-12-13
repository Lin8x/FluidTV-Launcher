package io.github.lin8x.fluidtv.ui

import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.lin8x.fluidtv.FluidApp
import io.github.lin8x.fluidtv.data.Item
import io.github.lin8x.fluidtv.data.i
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.s
import kotlinx.coroutines.delay

/** The two colours an item stands for: (dark, vivid). User colour overrides win. */
fun itemColors(ctl: Ctl, it: Item?): Pair<Color, Color> {
    if (it == null) return Color(0xFF262B36) to Color(0xFF5C667C)
    val ov = ctl.S["ov"].obj()[it.id].obj()
    val o1 = ov["c1"]?.s()?.toLongOrNull(); val o2 = ov["c2"]?.s()?.toLongOrNull()
    if (o1 != null && o2 != null) return Color(o1) to Color(o2)
    val sampled = ctl.repo.colors[it.id]
    return if (sampled != null) Color(sampled.first) to Color(sampled.second) else Color(it.c1) to Color(it.c2)
}

@Composable
fun FluidRoot(ctl: Ctl) {
    if (!ctl.ready) { Box(Modifier.fillMaxSize().background(Color(0xFF07090F))); return }
    // The theme never depends on the focused tile: focus changes no colours (only the opt-in
    // background tint, in WallLayer, follows it).
    val look = rememberLook(ctl, null)
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_START) FluidApp.app.live.setFg(true)
            if (e == Lifecycle.Event.ON_STOP) FluidApp.app.live.setFg(false)
        }
        owner.lifecycle.addObserver(obs); onDispose { owner.lifecycle.removeObserver(obs) }
    }
    CompositionLocalProvider(LocalCtl provides ctl) {
        ProvideLook(look) {
          // Rows slide to the focused tile quickly instead of Compose's slow default spring.
          androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides rowScroll(look.dur2Ms)) {
            Box(Modifier.fillMaxSize().background(look.tbg)) {
                WallLayer(ctl, look)
                val baseActive = ctl.layers.isEmpty()
                FocusHost(ctl.baseRoot(), baseActive) {
                    // While Settings, the lock, a menu, a dialog or the keyboard is open, the home screen
                    // behind can't take focus or keys: a key that still lands here goes back to the layer.
                    Box(Modifier.fillMaxSize()
                        .focusProperties { onEnter = { if (ctl.layers.isNotEmpty()) cancelFocusChange() } }
                        .onPreviewKeyEvent { if (ctl.layers.isNotEmpty()) { if (it.type == androidx.compose.ui.input.key.KeyEventType.KeyUp) ctl.refocus++; true } else false }
                        .focusGroup()) { Base(ctl) }
                }
                ctl.layers.forEachIndexed { i, l ->
                    key(l) {
                        val active = i == ctl.layers.lastIndex
                        FocusHost(l.root, active) {
                            Box(Modifier.fillMaxSize().focusProperties { onExit = { if (active) cancelFocusChange() } }.focusGroup()) { LayerView(l) }
                        }
                    }
                }
                if (ctl.dprev != null && ctl.layers.isEmpty()) DprevBar(ctl)
                NotifPopup(ctl)
                RecIndicator()
                ToastView(ctl)
            }
          }
        }
    }
}

/** How far and how fast a row slides to the focused tile: the default distance, a short tween. */
@Composable
private fun rowScroll(ms: Int): androidx.compose.foundation.gestures.BringIntoViewSpec = remember(ms) {
    object : androidx.compose.foundation.gestures.BringIntoViewSpec {
        @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
        override val scrollAnimationSpec: androidx.compose.animation.core.AnimationSpec<Float> =
            if (ms == 0) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween(ms, easing = androidx.compose.animation.core.FastOutSlowInEasing)
    }
}

@Composable
fun Base(ctl: Ctl) {
    when (ctl.scr) {
        "home" -> HomeScreen()
        "apps" -> AppsScreen()
        "cats" -> CatsScreen()
        "shared" -> FilesScreen()
        "network" -> NetworkScreen()
        "monitor" -> MonitorScreen()
        "about" -> AboutScreen()
        "browser" -> BrowserScreen()
        "phone" -> PhoneScreen()
        else -> OtherScreen(ctl.scr)
    }
}

@Composable
private fun DprevBar(ctl: Ctl) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
    T((if (ctl.dprev?.get("edit") == true) "Editing the decoy home" else "Previewing the decoy home") + " · Back returns to your settings", 15, 700, Color.Black,
        Modifier.padding(bottom = 18.u).clip(CircleShape).background(Color(0xFFFFD166)).padding(horizontal = 18.u, vertical = 8.u))
}

@Composable
private fun ToastView(ctl: Ctl) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(ctl.toastGen) { if (ctl.toastGen > 0) { shown = true; delay(2800); shown = false } }
    Box(Modifier.fillMaxSize().padding(bottom = 36.u), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(shown, enter = fadeIn() + slideInVertically { it / 3 }, exit = fadeOut() + slideOutVertically { it / 3 }) {
            T(ctl.toastMsg ?: "", 18, 600, Color.White,
                Modifier.widthIn(max = 900.u).clip(RoundedCornerShape(16.u)).background(Color(0xF00B0E16)).border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(16.u))
                    .padding(horizontal = 22.u, vertical = 14.u), lines = 4, align = TextAlign.Center)
        }
    }
}

/** Pop-up while you are on FluidTV (over other apps it needs "Display over other apps"). */
@Composable
private fun NotifPopup(ctl: Ctl) {
    val live = FluidApp.app.live
    val n = live.popup
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(n) { if (n != null) { shown = true; delay(4200); shown = false; live.popup = null } }
    val look = LocalLook.current
    Box(Modifier.fillMaxSize().padding(top = 30.u, end = 40.u), contentAlignment = Alignment.TopEnd) {
        AnimatedVisibility(shown && n != null, enter = fadeIn() + slideInVertically { -it }, exit = fadeOut()) {
            val x = n ?: return@AnimatedVisibility
            Row(Modifier.size(400.u, 100.u).clip(RoundedCornerShape(20.u)).background(look.tbg.copy(alpha = .94f)).border(1.dp, look.card2, RoundedCornerShape(20.u)).padding(16.u),
                horizontalArrangement = Arrangement.spacedBy(14.u), verticalAlignment = Alignment.CenterVertically) {
                NoteIcon(x, 48)
                Column {
                    T(x.app, 13, 600, look.tmut)
                    T(if (ctl.bool("hideNotif")) "New notification" else x.title, 17, 700)
                    T(if (ctl.bool("hideNotif")) "Press Up, then OK on the bell" else x.text, 14, 500, look.tmut)
                }
            }
        }
    }
}

@Composable
fun NoteIcon(n: io.github.lin8x.fluidtv.feature.Note, size: Int) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val bmp = remember(n.key) { runCatching { n.icon?.loadDrawable(ctx)?.toBitmap(64, 64)?.asImageBitmap() }.getOrNull() }
    Box(Modifier.size(size.u).clip(RoundedCornerShape(12.u)).background(Color(n.color)), contentAlignment = Alignment.Center) {
        if (bmp != null) Image(bmp, null, Modifier.size((size * .55).u), colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color.White))
        else Glyph("bell", Modifier.size((size * .55).u), Color.White)
    }
}

/** The background, coloured from the focused app. Its own scope, so moving focus only redraws this. */
@Composable
private fun WallLayer(ctl: Ctl, look: Look) {
    val sid = settledCur(ctl)
    val (c1, c2) = itemColors(ctl, ctl.item(sid))
    val (a, b) = when {
        ctl.peek -> lerp(Color.Black, look.acc, .22f) to Color.Black
        // Not moving between tiles (back from an app, a menu open, focus in the top bar): your theme.
        !ctl.tintOn -> lerp(Color.Black, look.acc, .45f) to lerp(Color.Black, look.acc, .15f)
        ctl.curWidget != null -> lerp(Color.Black, look.acc, .55f) to lerp(Color.Black, look.acc, .2f)
        look.glowBg -> look.acc to lerp(Color.Black, look.acc, .4f)
        else -> c2 to c1
    }
    Wallpaper(ctl.S["bg"].obj(), a, b)
}

/**
 * The focused app, once focus has rested for a moment. The full-screen background and the hero's
 * colours follow this, so holding the D-pad across a row doesn't repaint the whole screen on every
 * step (that was most of the time each frame took on a low-end TV).
 */
@Composable
fun settledCur(ctl: Ctl): String? {
    var shown by remember { mutableStateOf(ctl.cur) }
    val cur = ctl.cur
    LaunchedEffect(cur) { if (shown != null && cur != shown) kotlinx.coroutines.delay(80); shown = cur }
    return shown
}
