package io.github.lin8x.fluidtv.ui

import android.app.ActivityOptions
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import io.github.lin8x.fluidtv.R
import io.github.lin8x.fluidtv.data.Item
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.js
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.data.strs
import io.github.lin8x.fluidtv.data.with
import kotlinx.serialization.json.JsonObject

/* What tiles, widgets and their menus do. Ported from the mockup's ACT handlers. */

/** OK on a tile. */
fun Ctl.openItem(it: Item) {
    if (mv != null) { mv = null; toast("Saved"); return }
    when {
        it.go == "settings" -> openSet()
        it.go != null -> { clearL(); go(it.go) }
        it.src == "photo" -> push("photo", "src" to it.uri)
        it.src == "web" -> openWeb(it.url ?: return, it.name)
        else -> {
            // Steam Link: wake the gaming PC first, so it's up by the time Steam Link looks for it.
            if (it.pkg == STEAM_LINK && D("pcWake").b() && D("pc.mac").s().isNotEmpty()) io.github.lin8x.fluidtv.feature.Wol.send(D("pc.mac").s(), D("pc.ip").s())
            launchApp(it)
        }
    }
}

fun Ctl.rememberUse(id: String) = set("recent", (S["recent"] as? JsonObject ?: JsonObject(emptyMap())).let {
    // keep the 30 newest
    val m = (it + (id to js(System.currentTimeMillis()))).entries.sortedByDescending { e -> e.value.toString() }.take(30)
    JsonObject(m.associate { e -> e.key to e.value })
})

/** Starts an installed app with the opening animation from Settings › Motion. */
fun Ctl.launchApp(it: Item) {
    val act = activity ?: return
    val intent = repo.launchIntent(it) ?: return
    val b = focusBounds
    val view = act.window.decorView
    val opts: ActivityOptions? = when (str("openAnim", "Grow from tile")) {
        "Grow from tile" -> b?.let { r -> ActivityOptions.makeScaleUpAnimation(view, r.left.toInt(), r.top.toInt(), r.width.toInt(), r.height.toInt()) }
        "Zoom from tile" -> b?.let { r -> ActivityOptions.makeClipRevealAnimation(view, r.left.toInt(), r.top.toInt(), r.width.toInt(), r.height.toInt()) }
        "Fade" -> ActivityOptions.makeCustomAnimation(act, android.R.anim.fade_in, android.R.anim.fade_out)
        "Slide up" -> ActivityOptions.makeCustomAnimation(act, R.anim.slide_up, R.anim.stay)
        "None" -> ActivityOptions.makeCustomAnimation(act, 0, 0)
        else -> null
    }
    try {
        act.startActivity(intent, opts?.toBundle())
        rememberUse(it.id)
    } catch (e: Exception) {
        toast("${nm(it.id)} could not be opened")
    }
}

/** Web apps open in FluidTV Browser, or in the browser picked in Settings › Browser. */
fun Ctl.openWeb(url: String, title: String? = null) {
    val via = D("br.open").s("FluidTV Browser")
    if (via == "FluidTV Browser" && D("br.on").b()) {
        browserUrl = url; clearL(); scr = "browser"; refocus++
        return
    }
    val i = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val pkg = mapOf("Chrome" to "com.android.chrome", "Firefox" to "org.mozilla.firefox", "TV Bro" to "com.phlox.tvwebbrowser")[via]
    if (pkg != null) i.setPackage(pkg)
    val ok = runCatching { activity?.startActivity(if (via == "Ask every time") Intent.createChooser(i, title ?: url) else i) }.isSuccess
    if (!ok) { toast("$via is not installed. Opening FluidTV Browser."); browserUrl = url; clearL(); scr = "browser"; refocus++ }
}

/** Moving a tile or widget one step left or right. */
fun Ctl.moveStep(d: Int) {
    val m = mv ?: return
    if (m.w) {
        val order = wOrder().toMutableList()
        val shown = order.filter { wd(it) == "Home row" }
        val cur = order[m.ix]; val p = shown.indexOf(cur); val q = p + d
        if (q < 0 || q >= shown.size) return
        val j = order.indexOf(shown[q]); order[m.ix] = order[j]; order[j] = cur
        set("wOrder", order); mv = m.copy(ix = j); return
    }
    val c = ciList(m.ci).toMutableList()
    val j = m.ix + d
    if (j < 0 || j >= c.size) return
    val t = c[m.ix]; c[m.ix] = c[j]; c[j] = t
    setList(m.ci, c); mv = m.copy(ix = j)
}

fun Ctl.pickProfile(id: String, fromHome: Boolean = false, start: Boolean = false) {
    val p = profiles.firstOrNull { it.id == id } ?: return
    if (p.id == pid && fromHome) { toast("You are on ${p.n}"); return }
    if (p.lock && hasPin() && D("lockOn").s() != "Off" && p.kind == "owner") {
        push("lock", "to" to p.id, "cancel" to !start, "fromWho" to true, "auto" to start); return
    }
    clearL(); switchTo(p.id); toast(if (fromHome) "Switched to ${p.n}" else "Hi, ${p.n}"); afterLogin(start)
}

fun Ctl.ov(id: String): JsonObject = S["ov"].obj()[id].obj()
fun Ctl.setOv(id: String, k: String, v: Any?) = setKeys(listOf("ov", id, k), v)

fun Ctl.togglePin(id: String) {
    val pins = list("pins")
    if (pins.contains(id)) { set("pins", pins - id); toast("Removed from favourites") }
    else { set("pins", listOf(id) + pins); toast("${nm(id)} added to favourites") }
}

fun Ctl.toggleHide(id: String) {
    val h = list("hidden")
    if (h.contains(id)) { set("hidden", h - id); toast("Back on the home screen") }
    else { set("hidden", h + id); undoable("Hidden. Find it in All apps › Hidden") { set("hidden", list("hidden") - id) } }
}

/** Uninstall for Android apps (Android asks to confirm); remove for web apps and photos. */
fun Ctl.uninstall(id: String) {
    val it = item(id) ?: return
    when (it.src) {
        "android" -> runCatching {
            activity?.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${it.pkg}")))
        }.onFailure { toast("Android did not open the uninstall screen") }
        "web" -> {
            val old = D("webapps"); set("D.webapps", D("webapps").let { a -> (a as? kotlinx.serialization.json.JsonArray)?.filter { x -> x.obj()["id"].s() != id } ?: emptyList() })
            syncExtras(); undoable("Removed ${it.name}") { set("D.webapps", old); syncExtras() }
        }
        "photo" -> {
            val old = D("photos"); set("D.photos", (D("photos") as? kotlinx.serialization.json.JsonArray)?.filter { x -> x.obj()["id"].s() != id } ?: emptyList<Any>())
            syncExtras(); undoable("Removed ${it.name}") { set("D.photos", old); syncExtras() }
        }
        else -> toast("FluidTV screens can be hidden, not removed")
    }
}

/** Web apps and photos live in the device state; tell the app list about them. */
fun Ctl.syncExtras() {
    val web = (D("webapps") as? kotlinx.serialization.json.JsonArray).orEmpty().map { e ->
        val o = e.obj()
        Item(o["id"].s(), o["n"].s(), "Web app", "A website, full screen, with D-pad navigation.", "web", url = o["url"].s(), glyph = "globe", c1 = 0xFF0D3A5C, c2 = 0xFF2FA6E8)
    }
    val photos = (D("photos") as? kotlinx.serialization.json.JsonArray).orEmpty().map { e ->
        val o = e.obj()
        Item(o["id"].s(), o["n"].s(), "Photo", "Your photo. OK shows it full screen.", "photo", uri = o["uri"].s(), glyph = "image", c1 = 0xFF222222, c2 = 0xFF555555)
    }
    repo.setExtras(web + photos)
}

fun Ctl.addWebApp(url0: String) {
    var url = url0.trim()
    if (url.length < 4) { toast("Type an address first"); return }
    if (!url.startsWith("http")) url = "https://$url"
    val host = Uri.parse(url).host?.removePrefix("www.") ?: url
    val id = "w:" + System.currentTimeMillis().toString(36)
    set("D.webapps", (D("webapps") as? kotlinx.serialization.json.JsonArray).orEmpty() + js(mapOf("id" to id, "n" to host, "url" to url)))
    syncExtras()
    val ci = cats().indexOfFirst { it["smart"] == null && Regex("web", RegexOption.IGNORE_CASE).containsMatchIn(it["n"].s()) }
    if (ci >= 0) updateCat(ci) { it.with("it", js(it["it"].strs() + id)) }
    toast("Added $host")
}

fun Ctl.addPhoto(path: String, name: String, ci0: Any?) {
    val id = "p:" + System.currentTimeMillis().toString(36)
    set("D.photos", (D("photos") as? kotlinx.serialization.json.JsonArray).orEmpty() + js(mapOf("id" to id, "n" to name, "uri" to path)))
    syncExtras()
    var ci = ci0
    if (ci == "new") { set("cats", cats().map { it } + js(mapOf("n" to "Photos", "it" to emptyList<String>())).obj()); ci = cats().lastIndex }
    if (ci is Int) {
        updateCat(ci) { it.with("it", js(listOf(id) + it["it"].strs())) }
        scr = "home"; mv = Move(ci, 0); clearL()
        toast("Placed at the front of ${cats()[ci]["n"].s()}. Left and right to move it, OK when done.")
    }
}

/** Item menu choices (mockup ACT.im). */
fun Ctl.itemAction(l: Layer, v: String) {
    val id = l.d["i"] as String; val ci = l.d["ci"]
    val c = (ci as? Int)?.let { cats().getOrNull(it) }
    when (v) {
        "open" -> { pop(); item(id)?.let { openItem(it) } }
        "pin" -> { pop(); togglePin(id) }
        "move" -> { pop(); mv = Move(ci, ciList(ci).indexOf(id)); toast("Moving: left and right to place it, OK when done") }
        "icon" -> { pop(); push("icon", "i" to id) }
        "addcat" -> { pop(); push("addcat", "i" to id) }
        "info" -> { pop(); push("appinfo", "i" to id) }
        "more" -> { l.d["more"] = true; l.root.want = null; l.root.last = null; refocus++ }
        "auto" -> { pop(); set("auto", id); toast("${nm(id)} will open when the TV turns on") }
        "keep" -> { pop(); toggleKeep(id) }
        "rm" -> if (c != null) {
            pop(); val old = c["it"].strs(); updateCat(ci as Int) { it.with("it", js(old - id)) }
            undoable("Removed from ${c["n"].s()}") { updateCat(ci) { it.with("it", js(old)) } }
        }
        "hide" -> { pop(); toggleHide(id) }
        "hiderow" -> if (c != null) { pop(); updateCat(ci as Int) { it.with("off", js(1)) }; undoable("Hid ${c["n"].s()}. Bring it back from Categories") { updateCat(ci) { it.with("off", js(0)) } } }
        "delrow" -> if (c != null) {
            pop(); val all = cats(); set("cats", all.filterIndexed { k, _ -> k != ci })
            undoable("Removed the ${c["n"].s()} row") { set("cats", all) }
        }
        "span" -> { val o = listOf("Normal", "Wide", "Big"); val cur = ov(id)["span"].s("Normal"); val n = o[(o.indexOf(cur) + 1) % 3]; setOv(id, "span", if (n == "Normal") null else n) }
        "un" -> { pop(); uninstall(id) }
        "nblock" -> { pop(); toast("Blocking single apps needs the VPN slot, so FluidTV leaves it to your VPN app") }
    }
}

fun Ctl.toggleKeep(id: String) {
    val k = list("bgKeep")
    if (k.contains(id)) { set("bgKeep", k - id); toast("${nm(id)} can be cleared again by Free up memory") }
    else { set("bgKeep", k + id); toast("${nm(id)} will be left alone by Free up memory") }
}

/** Widget menu (mockup ACT.wm). */
fun Ctl.widgetAction(k: String, v: String) {
    pop()
    when (v) {
        "open" -> widgetOpen(this, k)
        "move" -> { mv = Move(null, wOrder().indexOf(k), w = true); toast("Moving: left and right, OK when done") }
        "top" -> set("wd.$k", "Top bar")
        "row" -> set("wd.$k", "Home row")
        "area" -> set("wd.$k", "Top area")
        "off" -> { val old = wd(k); set("wd.$k", "Off"); undoable("${io.github.lin8x.fluidtv.data.WID[k]?.first} removed from home") { set("wd.$k", old) } }
        else -> openSec("Widgets")
    }
}

fun Ctl.openAndroidSettings(action: String = Settings.ACTION_SETTINGS, data: Uri? = null) {
    val i = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); if (data != null) i.data = data
    runCatching { activity?.startActivity(i) }.onFailure {
        runCatching { activity?.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { toast("This TV has no Android settings screen for that") }
    }
}
