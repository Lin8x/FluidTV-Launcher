package io.github.lin8x.fluidtv.ui

import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import io.github.lin8x.fluidtv.R
import io.github.lin8x.fluidtv.data.PERMS
import io.github.lin8x.fluidtv.data.PERM_ICON
import io.github.lin8x.fluidtv.data.PERM_NO
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.i
import io.github.lin8x.fluidtv.data.js
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.feature.Perms
import io.github.lin8x.fluidtv.feature.ServerFinder
import io.github.lin8x.fluidtv.feature.requestPerm
import kotlinx.coroutines.launch

private val OB_SAVE = listOf("people", "home", "mode", "preset", "lock", "server", "phone", "homeTried")
val OB = listOf("welcome", "name", "people", "home", "adb", "perms", "layout", "look", "remote", "lock", "connect", "done")

/** First-run setup and the welcome tour (mockup v6j). State lives in the layer's bag. */
@Composable
fun Setup(l: Layer) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val tour = l.d["tour"] == true
    if (l.d["o"] == null) {
        // Android may close FluidTV while one of its own screens is open (2 GB boxes do), so the
        // first-run setup picks up where it was: the step and the simple choices are saved.
        val saved = if (tour) null else ctl.D("obState") as? kotlinx.serialization.json.JsonObject
        l.d["o"] = mutableMapOf<String, Any?>(
            "name" to ctl.profiles.first { it.kind == "owner" }.n.takeIf { tour || it != "Me" }.orEmpty(), "people" to "all", "home" to ctl.D("home").s("Both").lowercase().let { if (it == "accessibility") "acc" else it },
            "mode" to ctl.str("mode"), "preset" to (ctl.str("preset").takeIf { it in listOf("Shelf", "Cards", "Glass", "Neon", "Minimal", "Bubbles") } ?: "Shelf"),
            "lock" to "pin", "server" to "yes", "phone" to "later")
        @Suppress("UNCHECKED_CAST") val m = l.d["o"] as MutableMap<String, Any?>
        saved?.forEach { (k, v) -> if (k == "st") l.d["st"] = v.i(0).coerceIn(0, OB.lastIndex) else if (k in OB_SAVE) m[k] = v.s() }
    }
    @Suppress("UNCHECKED_CAST") val o = l.d["o"] as MutableMap<String, Any?>
    val st = (l.d["st"] as? Int) ?: 0
    val s = OB[st]
    var gen by remember { mutableStateOf(0) }
    fun re(focus: String? = null) { gen++; l.root.want = focus; l.root.last = null; l.root.saved = null; ctl.refocus++ }
    // The ADB step only shows when ADB is part of the Home choice; going either way skips it otherwise.
    fun shown(i: Int) = OB[i] != "adb" || o["home"] != "acc"
    fun go(n0: Int) {
        var n = n0.coerceIn(0, OB.lastIndex)
        if (!shown(n)) n = (n + if (n0 >= st) 1 else -1).coerceIn(0, OB.lastIndex)
        l.d["st"] = n
        if (!tour) ctl.set("D.obState", kotlinx.serialization.json.JsonObject(OB_SAVE.mapNotNull { k -> (o[k] as? String)?.let { k to js(it) } }.toMap() + ("st" to js(l.d["st"]))))
        re()
    }
    l.d["back"] = { if (o["pq"] != null) { permBack(o); re("pa") } else if (st > 0) go(st - 1) }
    val visible = OB.indices.filter { shown(it) }
    val vi = visible.indexOf(st).coerceAtLeast(0); val vn = visible.size - 1
    fun finish() {
        val owner = ctl.profiles.first { it.kind == "owner" }
        if (owner.n.isBlank()) ctl.setProfile(owner.id) { it.copy(n = (o["name"] as? String)?.ifBlank { null } ?: "Me") }
        ctl.onboarded = true
        ctl.set("D.obState", kotlinx.serialization.json.JsonNull)
        ctl.clearL(); if (!tour) ctl.switchTo(ctl.D("defProf").s("me"))
        ctl.toast(if (tour) "Tour finished" else "Welcome home" + ((o["name"] as? String)?.takeIf { it.isNotBlank() }?.let { ", $it" } ?: "") + ". Press Up for the top bar.")
        if (o["phone"] == "now") ctl.later(600) { ctl.clearL(); ctl.go("phone") }
    }
    fun set(k: String, v: String) {
        o[k] = v
        when (k) { "mode" -> ctl.set("mode", v); "preset" -> ctl.applyPreset(v); "lock" -> o["lockSet"] = false; "home" -> ctl.set("D.home", when (v) { "acc" -> "Accessibility"; "adb" -> "ADB"; else -> "Both" }) }
        re("oc_$k:$v")
    }

    var title = ""; var para = ""
    var prim: Pair<String, () -> Unit>? = "Next" to { go(st + 1) }
    var sec: Pair<String, () -> Unit>? = null
    var ter: Pair<String, () -> Unit>? = null
    var hiNext = false // the ADB step: the PC finished, so Next lights up
    val body: @Composable () -> Unit
    when (s) {
        "welcome" -> {
            title = "Welcome to FluidTV"; para = "A fast, ad-free home screen for your TV. Setup takes about two minutes, and you can change everything later."
            prim = "Get started" to { go(1) }
            if (!tour) sec = "Copy from my other TV" to { (ctl.acts["join"] ?: { _ -> ctl.toast("Connect a FluidTV server first, then join from Settings › TVs and sync") })("") }
            body = {}
        }
        "name" -> {
            title = "What should we call you?"; para = "Your name goes on your profile. You can add other people next."
            val name = o["name"] as? String ?: ""
            body = {
                Field(name.ifEmpty { "Type your name" }, name.isEmpty(), "obname") {
                    ctl.push("kb", "t" to "Your name", "v" to name, "cb" to { x: String ->
                        o["name"] = x.trim().take(24)
                        if (x.isNotBlank()) ctl.setProfile(ctl.profiles.first { it.kind == "owner" }.id) { it.copy(n = x.trim().take(24)) }
                        re("obnext")
                    })
                }
                T("Press OK to type, or type on a keyboard.", 15, 500, look.tmut, Modifier.padding(top = 10.u))
            }
            if (name.isBlank()) prim = "Next" to { ctl.toast("Type your name first") }
        }
        "people" -> {
            title = "Who else uses this TV?"; para = "Everyone gets their own apps, look and settings."
            body = { ObChoice(o, "people", listOf(Triple("me", "Just me", "No picker when the TV starts"), Triple("all", "Me, Kids and Guest", "Kids only sees safe apps. Guest sees what you allow."), Triple("guest", "Me and a Guest", "For visitors, with your apps hidden")), "all", ::set) }
            prim = "Next" to {
                val me = o["people"] == "me"
                ctl.profiles.toList().forEach { p ->
                    if (p.kind == "kids") ctl.setProfile(p.id) { it.copy(hidden = o["people"] != "all") }
                    if (p.kind == "guest") ctl.setProfile(p.id) { it.copy(hidden = me) }
                }
                ctl.set("D.showPicker", if (me) 0 else 1); go(st + 1)
            }
        }
        "home" -> {
            val isHome = ctl.isDefaultHome(); val a11y = Perms.a11yOn(ctl.ctx)
            val adb = o["home"] != "acc"
            title = "Make Home open FluidTV"
            para = when {
                isHome -> "Done: FluidTV is your home app. Pressing Home on your remote opens it."
                a11y && o["home"] != "adb" -> "Done: FluidTV catches the Home button through Accessibility."
                o["homeTried"] == "1" -> "Google TV kept Home for its own launcher, as it does for every other home screen. Pick how FluidTV takes the Home button instead."
                else -> "FluidTV asks Android first. Google TV usually says no to other home screens, so pick a way for FluidTV to take the Home button if it does."
            }
            body = {
                ObChoice(o, "home", listOf(Triple("both", "Both ways", "Accessibility now, plus the ADB way as a backup"), Triple("acc", "Accessibility only", "No computer needed. A Google TV update can undo it"), Triple("adb", "ADB only", "Two minutes with a computer on your network. Always works")), "both", ::set)
                T(when {
                    adb -> "Next, we'll walk you through ADB and check it worked." + (tvIp().takeIf { it.isNotEmpty() }?.let { " This TV's address is $it." } ?: "")
                    Perms.restricted(ctl.ctx) -> "This TV blocks Accessibility for apps installed from a USB drive or browser. FluidTV shows the one-time fix."
                    else -> "Stuck later? Hold Home for 5 seconds to go back to the TV's own home screen."
                }, 14, 500, look.tmut, Modifier.padding(top = 10.u), lines = 2)
            }
            if (!isHome && !(a11y && o["home"] != "adb")) {
                prim = "Set it up now" to {
                    o["homeTried"] = "1"
                    ctl.askHomeRole { ok ->
                        when {
                            ok -> { ctl.toast("FluidTV is now your home app"); if (adb) go(st + 1) else re("obnext") }
                            o["home"] == "adb" -> go(st + 1) // the ADB step
                            else -> ctl.requestPerm("home") { re("obnext") }
                        }
                    }
                }
                sec = "Skip for now" to { go(OB.indexOf("perms")) } // skips the ADB step too
            }
        }
        "adb" -> {
            // Watches for what adb-setup.sh changes (Accessibility on), every couple of seconds, while open.
            val tick = androidx.compose.runtime.produceState(0) { while (true) { kotlinx.coroutines.delay(1500); value++ } }.value
            val done = tick >= 0 && Perms.a11yOn(ctl.ctx)
            if (done && ctl.D("adbLater").b()) ctl.set("D.adbLater", 0)
            val check = (o["adbCheck"] as? String).orEmpty()
            title = if (done) "ADB is set up" else "Set up ADB now"
            para = if (done) "Your PC changed the settings. Home now opens FluidTV, even if Google TV blocks Accessibility."
                else "Follow the steps on the left on your PC. When it says Done, check it here."
            body = {
                val (ok, head, sub) = when {
                    done -> Triple(true, "✓ Done, your PC set it up", "Try it any time: press Home on your remote")
                    check == "checking" -> Triple(false, "Checking…", "Looking for the settings your PC changed.")
                    check == "failed" -> Triple(false, "Not done yet", "Make sure step 4 was allowed on the TV, then check again.")
                    else -> Triple(false, "Waiting for your PC", "FluidTV notices by itself when it's done, or press Check it worked.")
                }
                val pulse = if (!ok && check.isEmpty()) loopAlpha() else 1f
                Row(Modifier.width(720.u).clip(RoundedCornerShape(18.u)).background(if (ok) Color(0x332FBF71) else look.card).padding(18.u),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.u)) {
                    Box(Modifier.size(14.u).alpha(pulse).clip(CircleShape).background(when { ok -> Color(0xFF2FBF71); check == "failed" -> Color(0xFFFFB86B); else -> look.acc }))
                    Column { T(head, 19, 800); T(sub, 15, 500, look.tmut, lines = 2) }
                }
                Box(Modifier.padding(top = 14.u)) { Chip("Bigger steps", "ob_bigger") { ctl.push("adbtv") } }
            }
            prim = if (done) "Next" to { go(st + 1) } else "Check it worked" to {
                o["adbCheck"] = "checking"; re("obnext")
                ctl.later(900) { o["adbCheck"] = if (Perms.a11yOn(ctl.ctx)) "" else "failed"; re("obnext") }
            }
            hiNext = done
            sec = if (done) null else "Do it later" to { ctl.set("D.adbLater", 1); o["adbCheck"] = ""; go(st + 1) }
        }
        "perms" -> {
            val pq = o["pq"] as? List<*>
            val pi = (o["pi"] as? Int) ?: 0
            val asked = PERMS.any { (k) -> ctl.D("ob").obj()[k] != null }
            title = if (pq != null) "Android is asking" else "A few Android permissions"
            para = when { pq != null -> "Choose Allow to open Android's own screen for it, or Not now. Back goes to the one before."
                asked -> "Here is what you chose. Press OK on any of them to ask again."
                else -> "FluidTV only uses each one for what is listed. You can say no to any of them." }
            body = {
                if (pq != null) {
                    val k = pq[pi] as String
                    val (_, lab, why) = PERMS.first { it.first == k }
                    Column(Modifier.clip(RoundedCornerShape(20.u)).background(look.card).padding(20.u).width(560.u)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.u)) {
                            Glyph(PERM_ICON[k] ?: "gear", Modifier.size(34.u)); T("Allow FluidTV to use ${lab.lowercase()}?", 20, 800, lines = 2)
                        }
                        T(why, 15, 500, look.tmut, Modifier.padding(top = 8.u), lines = 3)
                        PERM_MORE[k]?.let { T(it, 14, 500, look.tmut, Modifier.padding(top = 6.u), lines = 3) }
                        T("${pi + 1} of ${pq.size}", 13, 600, look.tmut, Modifier.padding(top = 8.u))
                    }
                    Spacer(Modifier.height(16.u))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.u)) {
                        if (pi > 0) Btn("Back", "pb") { permBack(o); re("pa") }
                        Btn("Allow", "pa", def = true, pri = true) { ctl.requestPerm(k) { recordPerm(ctl, k); permNext(o); re("pa") } }
                        Btn("Not now", "pd") { recordPerm(ctl, k, false); permNext(o); re("pa") }
                    }
                } else Column(verticalArrangement = Arrangement.spacedBy(6.u)) {
                    // Two columns, like the mockup, so all eight fit beside the picture.
                    PERMS.chunked(2).forEach { pair -> Row(horizontalArrangement = Arrangement.spacedBy(10.u)) { pair.forEach { (k, lab, why) ->
                        val v = if (Perms.granted(ctl.ctx, k)) 1 else ctl.D("ob").obj()[k]?.i(-1)
                        var f by remember { mutableStateOf(false) }
                        Row(Modifier.width(318.u).tv("pr_$k", { o["pq"] = listOf(k); o["pi"] = 0; re("pa") }, onFocus = { f = it }).clip(RoundedCornerShape(12.u))
                            .background(if (f) look.sel else Color.Transparent).padding(horizontal = 10.u, vertical = 6.u),
                            verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.u)) {
                            val fg = if (f) look.selfg else look.tfg
                            Glyph(PERM_ICON[k] ?: "gear", Modifier.padding(top = 2.u).size(20.u), if (f) fg else if (v == 1) Color(0xFF2FBF71) else if (v == 0) Color(0xFFFF6B6B) else look.tmut)
                            Column {
                                T(lab + when (v) { 1 -> " · Allowed"; 0 -> " · Not allowed"; else -> "" }, 15, 700, fg)
                                T(if (v == 0) "Off: ${PERM_NO[k]}" else why, 12, 500, if (f) fg.copy(alpha = .8f) else look.tmut, lines = 2, lh = 1.3f)
                            }
                        }
                    } } }
                }
            }
            when {
                pq != null -> prim = null
                !asked -> prim = "Ask me now" to {
                    val q = PERMS.map { it.first }.filter { !Perms.granted(ctl.ctx, it) }
                    PERMS.forEach { (k) -> if (Perms.granted(ctl.ctx, k)) recordPerm(ctl, k, true) }
                    if (q.isEmpty()) { ctl.toast("Everything is already allowed"); re() } else { o["pq"] = q; o["pi"] = 0; re("pa") }
                }
                else -> {
                    val no = PERMS.filter { (k) -> !Perms.granted(ctl.ctx, k) && ctl.D("ob").obj()[k]?.i(-1) == 0 }.map { it.first }
                    if (no.isNotEmpty()) sec = "Ask again (${no.size})" to { o["pq"] = no; o["pi"] = 0; re("pa") }
                }
            }
        }
        "layout" -> {
            title = "Pick a layout"; para = "How your home screen is arranged. It changes behind this as you pick."
            body = { ObChoice(o, "mode", listOf(Triple("Fluid", "Fluid mode", "Big top area and calm rows"), Triple("X", "X mode", "Flat tiles and big shortcuts"),
                Triple("P", "P mode", "Icons over full-screen art"), Triple("S", "S mode", "One big row, round shortcuts")), "Fluid", ::set) }
        }
        "look" -> {
            title = "Start from a look"; para = "A starting point for tiles, corners, shadows and effects. Every detail can be changed in Settings › Appearance."
            body = { ObChoice(o, "preset", listOf("Shelf", "Cards", "Glass", "Neon", "Minimal", "Bubbles").map { Triple(it, it, io.github.lin8x.fluidtv.data.PRESETS[it]?.desc ?: "") }, null, ::set) }
        }
        "remote" -> {
            title = "Getting around"; para = "Everything works with the arrows, OK, Back and Menu on your remote."
            body = { Column(verticalArrangement = Arrangement.spacedBy(14.u)) {
                Tip("star", "Options on any tile", "Hold OK or press Menu: favourites, move, edit, hide.")
                Tip("cloud", "Top bar", "Press Up for widgets, search and settings.")
                Tip("image", "Just the wallpaper", "Press Left past the first tile.")
            } }
        }
        "lock" -> {
            title = "Lock your TV?"; para = "Locks FluidTV at start and protects your settings. Your backups are protected by it too."
            body = {
                ObChoice(o, "lock", listOf(Triple("pin", "PIN", "1 to 12 digits on the number pad"), Triple("pw", "Password", "Letters, numbers and symbols"), Triple("none", "No lock", "Anyone can open your profile")), "pin", ::set)
                if (o["lockSet"] == true) T("✓ ${if (o["lock"] == "pw") "Password" else "PIN"} saved", 16, 700, Color(0xFF2FBF71), Modifier.padding(top = 10.u))
            }
            prim = when {
                o["lock"] == "none" -> "Next" to { ctl.set("D.lockOn", "Off"); go(st + 1) }
                o["lockSet"] == true -> "Next" to { go(st + 1) }
                else -> (if (o["lock"] == "pw") "Set password" else "Set PIN") to {
                    ctl.setSecretFlow(if (o["lock"] == "pw") "Password" else "PIN") { o["lockSet"] = true; ctl.set("D.lockOn", "On start"); re("obnext") }
                }
            }
        }
        "connect" -> {
            title = "Your server and phone"; para = "Both are optional. FluidTV works fully on its own."
            @Suppress("UNCHECKED_CAST") val found = l.d["srvF"] as? ServerFinder.Found
            LaunchedEffect(Unit) {
                if (l.d["srvF"] == null) ServerFinder.scan(ctl.ctx, 6000) { f -> if (l.d["srvF"] == null) { l.d["srvF"] = f; ctl.scope.launch { re() } } }
            }
            body = {
                T(if (found != null) "FluidTV server found: ${found.name} · ${found.address.substringAfter("://")}" else "Looking for a FluidTV server on your network…", 16, 700, look.tmut, Modifier.padding(bottom = 8.u))
                ObChoice(o, "server", listOf(Triple("yes", if (found != null) "Link it" else "Type its address", "Backups, keeping your TVs in sync, and your phone and PC linked"), Triple("no", "Not now", "")), "yes", ::set)
                T("Your phone", 16, 700, look.tmut, Modifier.padding(top = 14.u, bottom = 8.u))
                ObChoice(o, "phone", listOf(Triple("later", "Later", "Settings › Notifications and phone"), Triple("now", "Pair now", "Shows a code to scan")), null, ::set)
            }
            sec = "How do I run a server?" to { ctl.push("srvhow") }
            prim = "Next" to {
                if (o["server"] == "yes" && ctl.D("server.url").s().isEmpty()) {
                    // Linking ends back here; Next again moves on.
                    if (found != null) askCode(ctl, found.address, found.fp, found.name) else ctl.push("link", "tab" to 2)
                } else go(st + 1)
            }
        }
        else -> {
            title = "You're all set" + ((o["name"] as? String)?.takeIf { it.isNotBlank() }?.let { ", $it" } ?: ""); para = "Here is what you picked. Change any of it in Settings."
            val al = PERMS.count { (k) -> Perms.granted(ctl.ctx, k) }
            body = { Column(verticalArrangement = Arrangement.spacedBy(8.u)) {
                listOf("Profiles" to when (o["people"]) { "me" -> "Just you"; "guest" -> "You and Guest"; else -> "You, Kids and Guest" },
                    "Layout" to "${o["mode"]} mode · ${o["preset"]}", "Lock" to when (o["lock"]) { "none" -> "None"; "pw" -> "Password"; else -> if (ctl.hasPin()) "PIN" else "None" },
                    "Permissions" to "$al of ${PERMS.size} allowed",
                    "Home button" to when { o["home"] == "acc" -> if (Perms.a11yOn(ctl.ctx)) "Accessibility" else "Not set up yet"; Perms.a11yOn(ctl.ctx) -> "Set up (ADB)"; else -> "ADB not set up yet" }, "Server" to (ctl.D("server.url").s().ifEmpty { "Not now" }), "Apps found" to "${ctl.items.values.count { it.src == "android" }}")
                    .forEach { (a, b) -> Row { T(a, 17, 700, modifier = Modifier.width(180.u)); T(b, 17, 500, look.tmut) } }
            } }
            prim = "Go to my home screen" to { finish() }
        }
    }

    Box(Modifier.fillMaxSize().background(look.tbg)) {
        Ambient(look.acc, Color(0xFF6A3CF5), true, Modifier.fillMaxSize())
        if (tour) T("Welcome tour · choices here change your settings", 14, 700, look.tmut, Modifier.align(Alignment.TopCenter).padding(top = 40.u))
        if (s != "done") Box(Modifier.align(Alignment.TopEnd).padding(top = 34.u, end = 56.u)) { Chip(if (tour) "Close tour" else "Skip setup", "skip") { finish() } }
        Row(Modifier.fillMaxSize().padding(horizontal = 64.u), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(56.u)) {
            key(s) { ObVisual(s, o, gen) }
            Column(Modifier.weight(1f)) {
                T(title, 42, 800, lines = 2, lh = 1.1f); Spacer(Modifier.height(10.u)); T(para, 18, 500, look.tmut, lines = 3, lh = 1.4f)
                Spacer(Modifier.height(22.u))
                key(gen) { body() }
                Spacer(Modifier.height(26.u))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.u)) {
                    if (st > 0 && s != "done" && o["pq"] == null) Btn("Back", "obback") { go(st - 1) }
                    // Four buttons fill the row (the Home step with ADB): the step count makes room.
                    if (s != "welcome") T("Step $vi of $vn", 14, 600, look.tmut)
                    Spacer(Modifier.weight(1f))
                    ter?.let { (t, f) -> Btn(t, "obter") { f() } }
                    sec?.let { (t, f) -> Btn(t, "obsec") { f() } }
                    prim?.let { (t, f) -> Btn(t, "obnext", def = s in setOf("welcome", "remote", "done", "perms") || (s == "name" && (o["name"] as? String).orEmpty().isNotBlank()) || (s == "adb" && hiNext), pri = true) { f() } }
                }
            }
        }
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.u).background(look.card)) {
            Box(Modifier.fillMaxWidth(vi / vn.toFloat().coerceAtLeast(1f)).height(4.u).background(look.acc))
        }
    }
}

@Composable private fun key(k: Any, content: @Composable () -> Unit) = androidx.compose.runtime.key(k) { content() }

private fun recordPerm(ctl: Ctl, k: String, granted: Boolean = Perms.granted(ctl.ctx, k)) {
    ctl.set("D.ob", ctl.D("ob").obj().let { kotlinx.serialization.json.JsonObject(it + (k to js(if (granted) 1 else 0))) })
}

/** Next permission in the queue; past the last one, back to the list. */
private fun permNext(o: MutableMap<String, Any?>) {
    val n = ((o["pi"] as? Int) ?: 0) + 1
    if (n >= ((o["pq"] as? List<*>)?.size ?: 0)) { o["pq"] = null; o["pi"] = 0 } else o["pi"] = n
}

/** Back while Android is asking: the permission before, or the list from the first one. */
private fun permBack(o: MutableMap<String, Any?>) {
    val n = ((o["pi"] as? Int) ?: 0) - 1
    if (n < 0) { o["pq"] = null; o["pi"] = 0 } else o["pi"] = n
}

/** What Android will show for the special ones, so the next screen isn't a surprise. */
private val PERM_MORE = mapOf(
    "home" to "Android opens Accessibility. Choose FluidTV, turn it on, then press Back to come back here.",
    "vpn" to "Only for \"My VPN\" (your own WireGuard tunnel). Android shows a Connection request: choose OK. Skip it if you don't use a VPN.",
    "usage" to "Android opens Usage access. Choose FluidTV, turn it on, then press Back.",
    "notif" to "Android opens Notification access. Turn FluidTV on, then press Back.",
)

@Composable
private fun ObChoice(o: Map<String, Any?>, key: String, opts: List<Triple<String, String, String>>, rec: String?, set: (String, String) -> Unit) {
    val look = LocalLook.current
    Column(verticalArrangement = Arrangement.spacedBy(10.u)) {
        opts.forEach { (v, t, d) ->
            val sel = o[key] == v
            var f by remember { mutableStateOf(false) }
            Row(Modifier.width(620.u).scale(focusScale(f, 1.03f)).tv("oc_$key:$v", { set(key, v) }, def = sel, onFocus = { f = it }).clip(RoundedCornerShape(16.u))
                .background(if (f) look.sel else if (sel) look.card2 else look.card).padding(horizontal = 18.u, vertical = 12.u),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.u)) {
                val fg = if (f) look.selfg else look.tfg
                Box(Modifier.size(22.u).clip(CircleShape).border(2.u, fg, CircleShape), contentAlignment = Alignment.Center) { if (sel) Box(Modifier.size(12.u).clip(CircleShape).background(fg)) }
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) { T(t, 18, 700, fg); if (v == rec) T("  Recommended", 13, 800, if (f) fg else look.acc) }
                    if (d.isNotEmpty()) T(d, 14, 500, fg.copy(alpha = .8f), lines = 2)
                }
            }
        }
    }
}

@Composable
private fun Field(text: String, empty: Boolean, key: String, onClick: () -> Unit) {
    val look = LocalLook.current
    var f by remember { mutableStateOf(false) }
    Box(Modifier.width(520.u).height(64.u).tv(key, onClick, def = empty, onFocus = { f = it }).clip(RoundedCornerShape(16.u))
        .background(look.card).border(2.u, if (f) look.ring else look.card2, RoundedCornerShape(16.u)).padding(horizontal = 20.u), contentAlignment = Alignment.CenterStart) {
        T(text, 22, 600, if (empty) look.tmut else look.tfg)
    }
}

@Composable
private fun Tip(g: String, t: String, s: String) {
    val look = LocalLook.current
    Row(horizontalArrangement = Arrangement.spacedBy(16.u), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.u).clip(RoundedCornerShape(14.u)).background(look.card2), contentAlignment = Alignment.Center) { Glyph(g, Modifier.size(28.u)) }
        Column { T(t, 18, 700); T(s, 15, 500, look.tmut) }
    }
}

/** A soft pulse (0.35 → 1) for "waiting" dots. */
@Composable
fun loopAlpha(): Float = androidx.compose.animation.core.rememberInfiniteTransition(label = "pulse")
    .animateFloat(.35f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(800), androidx.compose.animation.core.RepeatMode.Reverse), label = "pa").value
