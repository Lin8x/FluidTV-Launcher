package io.github.lin8x.fluidtv.ui

import android.view.KeyEvent as AKey
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import io.github.lin8x.fluidtv.FluidApp
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.i
import io.github.lin8x.fluidtv.data.s

/** Lock screen. Keys in l.d: to, cancel, msg, after, exitDecoy, fromWho, boot, auto, skipIfNoPin. */
@Composable
fun LockScreen(l: Layer) {
    val ctl = LocalCtl.current; val look = LocalLook.current; val live = FluidApp.app.live
    val isPin = ctl.D("pinType").s() == "PIN"
    var pin by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    @Suppress("UNCHECKED_CAST") val after = l.d["after"] as? () -> Unit
    if (!ctl.hasPin() && (l.d["skipIfNoPin"] == true || after != null)) { ctl.pop(); after?.invoke(); return }
    val p = if (l.d["exitDecoy"] == true && ctl.decoy) null else ctl.profiles.firstOrNull { it.id == l.d["to"] }
    val max = if (isPin) 12 else 64

    fun submit() {
        if (pin.isEmpty()) return
        if (ctl.checkPin(pin)) {
            ctl.set("D.wrong", 0)
            ctl.clearL()
            if (after != null) { after(); return }
            val to = l.d["to"] as? String ?: ctl.pid
            ctl.switchTo(if (l.d["exitDecoy"] == true || l.d["fromWho"] == true) to else if (ctl.decoy) ctl.D("defProf").s("me") else to)
            ctl.dprev = null
            ctl.toast("Unlocked")
            if (l.d["boot"] == true || l.d["fromWho"] == true) ctl.afterLogin(l.d["auto"] == true)
            return
        }
        if (ctl.checkDecoy(pin)) { ctl.clearL(); ctl.dprev = null; ctl.switchTo(ctl.profiles.first { it.kind == "decoy" }.id); return }
        val wrong = ctl.D("wrong").i(0) + 1
        ctl.set("D.wrong", wrong)
        pin = ""
        if (ctl.D("autoWipe").b() && wrong >= 10) { ctl.eraseAll(); return }
        err = "Wrong ${ctl.pwName()}, try again" + if (ctl.D("autoWipe").b() && wrong >= 7) " · ${10 - wrong} tries before FluidTV erases its data" else ""
    }
    fun type(s: String) { if (pin.length < max) pin += s; err = null }

    Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val ne = e.nativeKeyEvent
        when {
            ne.keyCode in AKey.KEYCODE_0..AKey.KEYCODE_9 && isPin -> { type("${ne.keyCode - AKey.KEYCODE_0}"); true }
            ne.keyCode == AKey.KEYCODE_DEL -> { pin = pin.dropLast(1); true }
            !isPin && ne.isPrintingKey && ne.keyCharacterMap?.keyboardType == android.view.KeyCharacterMap.FULL -> { ne.unicodeChar.takeIf { it != 0 }?.let { type(it.toChar().toString()) }; true }
            else -> false
        }
    }) {
        Canvas(Modifier.fillMaxSize()) { landscape() }
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0x33000000), Color(0xCC07090F)))))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 72.u, bottom = 64.u)) {
            T(clockText(ctl, live.minute), 96, 800, Color.White); T(todayText(live.minute), 22, 600, Color.White.copy(alpha = .9f))
        }
        Column(Modifier.align(Alignment.CenterEnd).padding(end = 110.u).width(420.u), horizontalAlignment = Alignment.CenterHorizontally) {
            if (p != null) { Avatar(p, 84); Spacer(Modifier.height(10.u)) }
            T((l.d["msg"] as? String) ?: p?.n ?: "Locked", 26, 800, Color.White)
            Spacer(Modifier.height(14.u))
            Box(Modifier.width(320.u).height(56.u).clip(RoundedCornerShape(16.u)).background(Color(0x22FFFFFF))
                .border(2.u, if (err != null) Color(0xFFFF6B6B) else Color(0x33FFFFFF), RoundedCornerShape(16.u)), contentAlignment = Alignment.Center) {
                if (pin.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(10.u)) { repeat(pin.length) { Box(Modifier.size(12.u).clip(CircleShape).background(Color.White)) } }
                else T(err ?: "Enter your ${ctl.pwName()}", 16, 600, if (err != null) Color(0xFFFF9B9B) else Color.White.copy(alpha = .7f))
            }
            Spacer(Modifier.height(18.u))
            if (isPin) {
                Column(verticalArrangement = Arrangement.spacedBy(14.u)) {
                    listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "OK")).forEach { r ->
                        Row(horizontalArrangement = Arrangement.spacedBy(14.u)) {
                            r.forEach { c -> PinKey(c, "pk$c", c == "5") { when (c) { "⌫" -> pin = pin.dropLast(1); "OK" -> submit(); else -> type(c) } } }
                        }
                    }
                }
            } else {
                val rows = listOf("1234567890", "qwertyuiop", "asdfghjkl@", "zxcvbnm.-_")
                var cap by remember { mutableStateOf(false) }
                Column(verticalArrangement = Arrangement.spacedBy(6.u)) {
                    rows.forEachIndexed { ri, r -> Row(horizontalArrangement = Arrangement.spacedBy(6.u)) {
                        r.forEach { ch -> val c = if (cap) ch.uppercaseChar() else ch; SmallKey("$c", "lk$ri$ch", ri == 1 && ch == 'q') { type("$c") } }
                    } }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.u)) {
                        SmallKey("⇧", "lkS", w = 2) { cap = !cap }; SmallKey("⌫", "lkB", w = 2) { pin = pin.dropLast(1) }; SmallKey("Unlock", "lkO", w = 6) { submit() }
                    }
                }
            }
            if (l.d["cancel"] == true) { Spacer(Modifier.height(16.u)); Btn("Cancel", "lkc") { ctl.pop() } }
        }
    }
}

@Composable
private fun PinKey(c: String, key: String, def: Boolean, onClick: () -> Unit) {
    val look = LocalLook.current
    var f by remember { mutableStateOf(false) }
    Box(Modifier.scale(focusScale(f, 1.1f)).tv(key, onClick, def = def, onFocus = { f = it }).size(76.u).clip(CircleShape)
        .background(if (f) look.sel else if (c == "OK") look.acc.copy(alpha = .35f) else Color(0x1FFFFFFF)), contentAlignment = Alignment.Center) {
        T(c, 28, 700, if (f) look.selfg else Color.White)
    }
}

@Composable
private fun SmallKey(c: String, key: String, def: Boolean = false, w: Int = 1, onClick: () -> Unit) {
    val look = LocalLook.current
    var f by remember { mutableStateOf(false) }
    Box(Modifier.tv(key, onClick, def = def, onFocus = { f = it }).width((36 * w + 6 * (w - 1)).u).height(44.u).clip(RoundedCornerShape(10.u))
        .background(if (f) look.sel else Color(0x1FFFFFFF)), contentAlignment = Alignment.Center) {
        T(c, 17, 700, if (f) look.selfg else Color.White)
    }
}

/** Who's watching? Keys: start (true at power-on, Back does nothing), auto. */
@Composable
fun WhoScreen(l: Layer) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val ps = ctl.visibleProfiles()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Canvas(Modifier.fillMaxSize()) { landscape() }
        Box(Modifier.fillMaxSize().background(Color(0x99000000)))
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            T("Who's watching?", 44, 800, Color.White)
            Spacer(Modifier.height(40.u))
            Row(horizontalArrangement = Arrangement.spacedBy(40.u)) {
                ps.forEach { p ->
                    var f by remember { mutableStateOf(false) }
                    Column(Modifier.scale(focusScale(f, 1.12f)).tv("who${p.id}", { ctl.pickProfile(p.id, start = l.d["start"] == true) },
                        onMenu = { if (!p.lock || !ctl.hasPin()) ctl.editProfile(p.id) else ctl.push("lock", "to" to p.id, "cancel" to true, "msg" to "Enter ${ctl.pwName()} to edit ${p.n}", "after" to { ctl.push("who"); ctl.editProfile(p.id) }) },
                        def = p.id == ctl.pid, onFocus = { f = it }),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.then(if (f) Modifier.border(4.u, look.ring, CircleShape) else Modifier).padding(6.u)) { Avatar(p, 120) }
                        Spacer(Modifier.height(12.u)); T(p.n, 20, 700, Color.White)
                        T(when (p.kind) { "owner" -> if (p.lock && ctl.hasPin() && ctl.D("lockOn").s() != "Off") ctl.pwName() else "Owner"; "kids" -> "Kids"; "guest" -> "Guest"; else -> "Profile" } +
                            if (p.id == ctl.D("defProf").s()) " · default" else "", 14, 600, Color.White.copy(alpha = .7f))
                    }
                }
                if (l.d["start"] != true) {
                    var f by remember { mutableStateOf(false) }
                    Column(Modifier.scale(focusScale(f, 1.12f)).tv("whoadd", { ctl.setAct("padd") }, onFocus = { f = it }), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.padding(6.u).size(120.u).clip(CircleShape).background(if (f) look.sel else Color(0x33FFFFFF)), contentAlignment = Alignment.Center) { T("+", 48, 600, if (f) look.selfg else Color.White) }
                        Spacer(Modifier.height(12.u)); T("Add", 20, 700, Color.White); T(" ", 14)
                    }
                }
            }
            Spacer(Modifier.height(40.u))
            T("Press Menu on a profile to change its picture.", 16, 600, Color.White.copy(alpha = .85f))
            T(if (ctl.D("showPicker").b()) "This picker shows at start. Turn it off in Settings › Profiles." else "The picker is off at start; you see it from the profile button.", 15, 500, Color.White.copy(alpha = .7f))
        }
    }
}

