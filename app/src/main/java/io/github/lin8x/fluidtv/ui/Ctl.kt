package io.github.lin8x.fluidtv.ui

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import io.github.lin8x.fluidtv.data.AppRepo
import io.github.lin8x.fluidtv.data.AppState
import io.github.lin8x.fluidtv.data.CORNER_DEF
import io.github.lin8x.fluidtv.data.DSAFE
import io.github.lin8x.fluidtv.data.EMPTY
import io.github.lin8x.fluidtv.data.Item
import io.github.lin8x.fluidtv.data.PRESETS
import io.github.lin8x.fluidtv.data.PRESET_KEYS
import io.github.lin8x.fluidtv.data.Profile
import io.github.lin8x.fluidtv.data.Store
import io.github.lin8x.fluidtv.data.at
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.defProfiles
import io.github.lin8x.fluidtv.data.i
import io.github.lin8x.fluidtv.data.js
import io.github.lin8x.fluidtv.data.l
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.data.sOrNull
import io.github.lin8x.fluidtv.data.strs
import io.github.lin8x.fluidtv.data.with
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Remembers where focus was inside one screen or layer, so Back and redraws land in the same place. */
class FocusRoot(val id: String) {
    val reqs = HashMap<String, FocusRequester>()
    var last: String? = null
    var def: String? = null
    var saved: String? = null
    var everActive = false
    /** An explicit "focus this next", which beats memory. */
    var want: String? = null
    fun restore(prefer: String? = null): Boolean {
        val order = if (everActive) listOfNotNull(prefer, want, saved, last, def) else listOfNotNull(prefer, want, def, last)
        for (k in order) reqs[k]?.let { if (runCatching { it.requestFocus() }.getOrDefault(false)) { saved = null; want = null; everActive = true; return true } }
        return false
    }
}

/** An overlay: a menu, a side panel, the keyboard, the lock screen. [d] is its little bag of state. */
class Layer(val t: String, args: Map<String, Any?> = emptyMap()) {
    val d = mutableStateMapOf<String, Any?>().apply { putAll(args) }
    val root = FocusRoot(t + "#" + System.nanoTime())
    var gen by mutableStateOf(0)
    fun refresh() { gen++ }
    @Suppress("UNCHECKED_CAST") operator fun <T> get(k: String): T = d[k] as T
}

data class Row(val n: String, val ci: Any, val it: List<String>, val smart: String? = null, val pinned: Boolean = false)

data class Move(val ci: Any?, val ix: Int, val w: Boolean = false)

class Ctl(val ctx: Context, val repo: AppRepo, private val store: Store) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // ---------- persistent state ----------
    val profiles = mutableStateListOf<Profile>()
    var d by mutableStateOf(EMPTY)
    var onboarded by mutableStateOf(false)
    var ready by mutableStateOf(false)
    var pid by mutableStateOf("me")

    val P0: Profile get() = profiles.firstOrNull { it.id == pid } ?: profiles.firstOrNull() ?: Profile("me", "Me", 0xFF6A3CF5, "owner")
    val S: JsonObject get() = P0.s
    val ZS: JsonObject get() = profiles.firstOrNull { it.kind == "decoy" }?.s ?: EMPTY
    val decoy: Boolean get() = P0.kind == "decoy"

    /** Every change goes through here, so sync can log it. Args: profile id (or "D"), path, value. */
    val changeHooks = mutableListOf<(String, String, JsonElement) -> Unit>()

    // ---------- runtime ----------
    var items by mutableStateOf<Map<String, Item>>(emptyMap())
    var scr by mutableStateOf("home")
    val layers = mutableStateListOf<Layer>()
    private val baseRoots = HashMap<String, FocusRoot>()
    fun baseRoot(s: String = scr) = baseRoots.getOrPut(s) { FocusRoot(s) }
    var toastMsg by mutableStateOf<String?>(null)
    var toastGen by mutableStateOf(0)
    private var undo: Pair<() -> Unit, Long>? = null
    var mv by mutableStateOf<Move?>(null)
    var peek by mutableStateOf(false)
    /** Whether the background follows the focused tile right now (opt-in, see FocusTint). */
    val tint = io.github.lin8x.fluidtv.data.FocusTint()
    var tintOn by mutableStateOf(false)
    fun tintTile(focused: Boolean) { tint.enabled = S["tintBg"].i(0) == 1; tint.tile(focused, SystemClock.uptimeMillis()); tintOn = tint.follows }
    var cur by mutableStateOf<String?>(null)          // focused item (drives the hero and ambient colour)
    var curWidget by mutableStateOf<String?>(null)    // focused widget, if any
    var focusBounds: Rect? = null                     // where the focused tile is, for opening animations
    var menuHandler: (() -> Unit)? = null             // what Menu (or holding OK) does for the focused thing
    var dprev by mutableStateOf<Map<String, Any?>?>(null) // previewing or editing the decoy home
    val rowMem = HashMap<String, String>()
    var refocus by mutableStateOf(0)                  // bump to make the top root restore its focus
    var activity: Activity? = null
    /** Lite mode "Auto" turns on with about 1 GB of RAM or less. */
    /** 2 GB boxes like the onn 4K: full looks, calmer motion ("Smooth") by default. */
    val smallRam: Boolean by lazy {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mi = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        mi.totalMem < 2_300_000_000L
    }
    val lowRam: Boolean by lazy {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mi = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        am.isLowRamDevice || mi.totalMem < 1_300_000_000L
    }

    // per-screen state, like the mockup's globals
    var browserUrl by mutableStateOf<String?>(null)
    val browser = BrowserState()
    val filesState = FilesState()
    var filesOpen: java.io.File? = null
    /** Text typed on a hardware keyboard or the phone goes to whatever keyboard layer is open. */
    var kbInput: ((String) -> Unit)? = null
    var askRuntime: (Array<String>, () -> Unit) -> Unit = { _, f -> f() }
    var askImage: ((android.net.Uri?) -> Unit) -> Unit = { it(null) }
    var askProjection: ((Int, android.content.Intent?) -> Unit) -> Unit = {}
    var permReturn: (() -> Unit)? = null
    var recOn by mutableStateOf(false)
    /** Settings actions that features add for themselves (backups, sync, Tor, recording...). */
    val acts = HashMap<String, (String) -> Unit>()
    var recStart = 0L
    var sleepAt by mutableStateOf(0L)
    private var sleepJob: Job? = null
    var aF by mutableStateOf("All"); var aSort by mutableStateOf("A to Z")
    var cmCat by mutableStateOf(0); var pCat by mutableStateOf(0); var netTab by mutableStateOf(0)

    // ---------- load and save ----------
    @OptIn(FlowPreview::class)
    fun start(initial: AppState) {
        profiles.clear(); profiles.addAll(initial.profiles); d = initial.d; onboarded = initial.onboarded
        pid = D("defProf").s("me").takeIf { id -> profiles.any { it.id == id && !it.hidden } } ?: profiles.first { !it.hidden }.id
        // 0.2.4: "Fluid" was simply the old default; let it follow the box (Smooth on 2 GB and less).
        if (d["m"]?.obj()?.get("anim") == null) {
            profiles.indices.forEach { i -> if (profiles[i].s["anim"].s() == "Fluid") profiles[i] = profiles[i].copy(s = profiles[i].s.with("anim", js("Auto"))) }
            d = d.with(listOf("m", "anim"), js(1))
        }
        // 0.2.5: focus no longer changes colours. "Match app" accent becomes the default accent, once;
        // the background tint is now the opt-in "tintBg" (off).
        // 0.2.7: the browser's "Smart focus" became its own link mode, "Links".
        if (d["br"]?.obj()?.get("nav")?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content } == "Smart focus") d = d.with(listOf("br", "nav"), js("Links"))
        if (d["m"]?.obj()?.get("tint") == null) {
            profiles.indices.forEach { i -> if (profiles[i].s["acc"].i(0) == io.github.lin8x.fluidtv.data.ACC_MATCH) profiles[i] = profiles[i].copy(s = profiles[i].s.with("acc", js(0))) }
            d = d.with(listOf("m", "tint"), js(1))
        }
        ready = true
        launcher = { openItem(it) }
        syncExtras()
        installSecureActs(); installCaptureActs(); acts["privdns"] = { openAndroidSettings(android.provider.Settings.ACTION_WIRELESS_SETTINGS) }
        FeatureHooks.install(this)
        resumeSecure()
        scope.launch(Dispatchers.IO) { runCatching { java.io.File(io.github.lin8x.fluidtv.feature.Files.root(this@Ctl), ".trash").deleteRecursively() } }
        // Daily update check (only when turned on): every hour, check if a day has passed since the last one.
        scope.launch {
            delay(30_000)
            while (true) {
                if (D("autoUpd").b() && io.github.lin8x.fluidtv.data.UpdateRules.checkDue(D("updLast").l(0), System.currentTimeMillis())) {
                    set("D.updLast", System.currentTimeMillis()); io.github.lin8x.fluidtv.feature.Update.check(this@Ctl, quiet = true)
                }
                delay(3_600_000)
            }
        }
        scope.launch {
            snapshotFlow { AppState(profiles.toList(), d, onboarded) }.debounce(600).collect { st ->
                launch(Dispatchers.IO) { runCatching { store.save(st) } }
            }
        }
        scope.launch { repo.items.collect { items = it; seedNewApps() } }
    }

    // ---------- reading settings ----------
    fun g(path: String): JsonElement? = when {
        path.startsWith("D.") -> d.at(path.substring(2))
        path.startsWith("Z.") -> ZS.at(path.substring(2))
        else -> S.at(path)
    }
    fun str(p: String, def: String = "") = g(p).s(def)
    fun int(p: String, def: Int = 0) = g(p).i(def)
    fun bool(p: String) = g(p).b()
    fun list(p: String): List<String> = g(p).strs()
    fun D(p: String) = d.at(p)

    // ---------- writing settings ----------
    fun set(path: String, v: Any?) {
        val e = js(v)
        when {
            path.startsWith("D.") -> { d = d.with(path.substring(2), e); changeHooks.forEach { it("D", path.substring(2), e) } }
            path.startsWith("Z.") -> setIn(profiles.firstOrNull { it.kind == "decoy" }?.id ?: return, path.substring(2), e)
            else -> setIn(pid, path, e)
        }
        markCustom(path)
    }

    fun setIn(profileId: String, path: String, e: JsonElement) {
        val ix = profiles.indexOfFirst { it.id == profileId }; if (ix < 0) return
        profiles[ix] = profiles[ix].copy(s = profiles[ix].s.with(path, e))
        changeHooks.forEach { it(profileId, path, e) }
    }

    /** Edit with explicit keys, for ids that contain dots (app overrides). */
    fun setKeys(keys: List<String>, v: Any?) {
        val ix = profiles.indexOfFirst { it.id == pid }; if (ix < 0) return
        val e = if (v == null) null else js(v)
        profiles[ix] = profiles[ix].copy(s = profiles[ix].s.with(keys, e))
        changeHooks.forEach { it(pid, keys.joinToString("\u0000"), e ?: kotlinx.serialization.json.JsonNull) }
    }

    fun setProfile(id: String, f: (Profile) -> Profile) {
        val ix = profiles.indexOfFirst { it.id == id }; if (ix >= 0) profiles[ix] = f(profiles[ix])
        changeHooks.forEach { it("P", id, js(mapOf("n" to profiles.getOrNull(ix)?.n))) }
    }

    fun replaceS(id: String, s: JsonObject) = setProfile(id) { it.copy(s = s) }

    private fun markCustom(k: String) {
        if (k in PRESET_KEYS || k.startsWith("e.") || k.startsWith("wd.")) {
            val ix = profiles.indexOfFirst { it.id == pid }
            if (ix >= 0 && profiles[ix].s.at("preset").s() != "Custom") profiles[ix] = profiles[ix].copy(s = profiles[ix].s.with("preset", js("Custom")))
        }
        if (k == "corner") CORNER_DEF[str("corner")]?.let { set("radius", it) }
    }

    fun applyPreset(name: String, target: String = pid) {
        val p: JsonObject = PRESETS[name]?.v ?: (D("myPresets") as? JsonObject)?.get(name) as? JsonObject ?: return
        val ix = profiles.indexOfFirst { it.id == target }; if (ix < 0) return
        // Widgets stay where you put them: a look never adds, moves or removes one.
        val s = io.github.lin8x.fluidtv.data.withPreset(profiles[ix].s, p, name)
        profiles[ix] = profiles[ix].copy(s = s)
        changeHooks.forEach { it(target, "preset", js(name)) }
    }

    // ---------- items and rows ----------
    fun item(id: String?): Item? = id?.let { items[it] }
    fun nm(id: String): String = (S.at("ov")?.obj()?.get(id)?.obj()?.get("n")).sOrNull() ?: items[id]?.name ?: "?"

    fun vis(id: String): Boolean {
        val it = items[id] ?: return false
        if (decoy && ZS.at("cats").let { c -> (c as? kotlinx.serialization.json.JsonArray)?.none { cat -> cat.obj()["smart"] == null && cat.obj()["it"].strs().contains(id) } != false }) return false
        if (id == "sys:browser" && !D("br.on").b()) return false
        if (list("hidden").contains(id)) return false
        if (P0.kind == "guest" && (D("guestHidden").strs().contains(id))) return false
        if (P0.kind == "kids" && it.src !in setOf("android", "web", "photo")) return false
        return true
    }

    fun cats(): List<JsonObject> = (S.at("cats") as? kotlinx.serialization.json.JsonArray)?.map { it.obj() } ?: emptyList()

    /** What a smart category holds right now. */
    fun smartItems(kind: String): List<String> {
        val apps = items.values.filter { it.src == "android" }
        fun byPkg(pkgs: List<String>) = pkgs.mapNotNull { p -> apps.firstOrNull { it.pkg == p }?.id }
        return when (kind) {
            "Recently used" -> (recentIds() + byPkg(repo.recentPackages())).distinct().take(12)
            "All your apps" -> items.values.filter { it.src != "sys" && it.src != "photo" }.sortedBy { it.name.lowercase() }.map { it.id }
            "Recently added" -> apps.filter { !it.system || it.installed > 1_300_000_000_000 }.sortedByDescending { it.installed }.take(12).map { it.id }
            "Most played", "Most used" -> byPkg(repo.mostUsedPackages()).take(12)
            "Games" -> apps.filter { it.game }.map { it.id }
            else -> emptyList()
        }
    }

    /** FluidTV remembers what it opened, so Continue works even without Usage access. */
    fun recentIds(): List<String> {
        val keep = when (D("webDays").s("7 days")) { "1 day" -> 1L; "30 days" -> 30L; "Never" -> 3650L; else -> 7L } * 86_400_000L
        val now = System.currentTimeMillis()
        return (S.at("recent") as? JsonObject)?.entries?.filter { now - it.value.l() < keep }?.sortedByDescending { it.value.l() }?.map { it.key } ?: emptyList()
    }

    fun catItems(c: JsonObject): List<String> = c["smart"].sOrNull()?.let { smartItems(it) } ?: c["it"].strs()

    fun homeCats(): List<Row> {
        val out = mutableListOf<Row>()
        if (P0.kind == "guest") {
            out += Row("Apps", "g", items.values.filter { vis(it.id) && it.src != "sys" && it.src != "photo" }.sortedBy { it.name.lowercase() }.map { it.id })
            return out
        }
        val pins = list("pins")
        if (bool("pinRow") && pins.isNotEmpty()) pins.filter { vis(it) }.takeIf { it.isNotEmpty() }?.let { out += Row("Favourites", "pin", it, pinned = true) }
        cats().forEachIndexed { ci, c ->
            val ids = catItems(c).filter { vis(it) }
            val smart = c["smart"].sOrNull()
            if (!c["off"].b() && ids.isNotEmpty() && (bool("cont") || smart != "Recently used")) out += Row(c["n"].s(), ci, ids, smart)
        }
        return out
    }

    fun ciList(ci: Any?): List<String> = when (ci) { "pin" -> list("pins"); is Int -> cats().getOrNull(ci)?.get("it").strs(); else -> emptyList() }

    fun setList(ci: Any?, v: List<String>) {
        when (ci) {
            "pin" -> set("pins", v)
            is Int -> set("cats", cats().mapIndexed { k, c -> if (k == ci) c.with("it", js(v)) else c })
        }
    }

    fun updateCat(ci: Int, f: (JsonObject) -> JsonObject) = set("cats", cats().mapIndexed { k, c -> if (k == ci) f(c) else c })

    /** First time: sort installed apps into rows. Later: new installs go into a sensible row. */
    private fun seedNewApps() {
        if (!repo.loaded.value || !ready) return
        val apps = items.values.filter { it.src == "android" }
        if (apps.isEmpty()) return
        profiles.toList().forEach { p ->
            if (p.kind == "decoy") {
                if (!p.s.at("seeded").b()) {
                    val pick = apps.filter { !it.game }.take(4).map { it.id }
                    replaceS(p.id, p.s.with("cats", js(listOf(mapOf("n" to "Apps", "it" to pick)))).with("seeded", js(1)).with("known", js(apps.map { it.id })))
                }
                return@forEach
            }
            if (!p.s.at("seeded").b()) {
                val games = apps.filter { it.game }.map { it.id }
                val rest = apps.filter { !it.game }.map { it.id }
                val sys = if (p.kind == "owner") listOf("sys:files", "sys:apps", "sys:settings", "sys:browser") else emptyList()
                val cats = buildList {
                    add(mapOf("n" to "Continue", "it" to emptyList<String>(), "smart" to "Recently used"))
                    if (games.isNotEmpty()) add(mapOf("n" to "Games", "it" to games))
                    add(mapOf("n" to "Apps", "it" to rest + sys))
                    add(mapOf("n" to "Web and my apps", "it" to emptyList<String>()))
                    add(mapOf("n" to "All apps", "it" to emptyList<String>(), "smart" to "All your apps", "off" to 1))
                }
                val pins = if (p.kind == "owner") (rest.filter { id -> listOf("youtube", "jellyfin", "plex", "kodi", "netflix", "vlc").any { id.contains(it, true) } }.take(4)) else emptyList()
                replaceS(p.id, p.s.with("cats", js(cats)).with("pins", js(pins)).with("seeded", js(1)).with("known", js(apps.map { it.id })))
            } else {
                val known = p.s.at("known").strs().toSet()
                val fresh = apps.filter { it.id !in known }
                if (fresh.isEmpty()) return@forEach
                var cs = (p.s.at("cats") as? kotlinx.serialization.json.JsonArray)?.map { it.obj() } ?: emptyList()
                fresh.forEach { a ->
                    val target = cs.indexOfFirst { it["smart"] == null && it["n"].s() == (if (a.game) "Games" else "Apps") }
                        .takeIf { it >= 0 } ?: cs.indexOfLast { it["smart"] == null }
                    if (target >= 0) cs = cs.mapIndexed { k, c -> if (k == target) c.with("it", js(c["it"].strs() + a.id)) else c }
                }
                replaceS(p.id, p.s.with("cats", js(cs)).with("known", js(known + fresh.map { it.id })))
            }
        }
    }

    // ---------- toasts and undo ----------
    fun toast(s: String) { toastMsg = s; toastGen++ }
    fun undoable(msg: String, fn: () -> Unit) { undo = fn to SystemClock.uptimeMillis(); toast("$msg · Press Back within 5 seconds to undo") }

    // ---------- layers ----------
    fun push(t: String, vararg args: Pair<String, Any?>): Layer = Layer(t, args.toMap()).also { layers.add(it); tint.layerOpened(); tintOn = false }
    fun pop() { if (layers.isNotEmpty()) { val l = layers.removeAt(layers.lastIndex); (l.d["onpop"] as? () -> Unit)?.invoke() }; refocus++ }
    fun clearL() { layers.clear(); refocus++ }
    fun top(): Layer? = layers.lastOrNull()
    fun topIs(t: String) = layers.lastOrNull()?.t == t

    fun go(s: String) {
        if (s == "settings") { openSet(); return }
        if (decoy && s in setOf("notif", "network", "monitor", "phone", "who")) { if (s == "who") decoyExit(); return }
        when (s) {
            "notif" -> push("notif"); "sleep" -> push("saver"); "who" -> push("who")
            else -> { scr = s; refocus++ }
        }
    }

    fun openSet() { if (layers.none { it.t == "settings" }) push("settings", "g" to null, "s" to null) }

    fun openSec(name: String, row: String? = null) {
        val l = layers.firstOrNull { it.t == "settings" } ?: push("settings")
        l.d["s"] = name; l.d["g"] = SettingsModel.groupOf(name); l.root.want = row?.let { "r:$it" }; l.root.last = null; refocus++
    }

    fun goHome() { clearL(); mv = null; peek = false; scr = "home"; refocus++ }

    /** Back: undo first, then close the top layer or step out, never past the lock screen. */
    fun back() {
        if (dprev != null && layers.isEmpty() && scr == "home" && mv == null) { dpExit(); return }
        undo?.let { (fn, t) -> if (SystemClock.uptimeMillis() - t < 5000) { undo = null; fn(); toast("Undone"); return } }
        if (peek) { peek = false; refocus++; return }
        if (mv != null) { mv = null; toast("Saved"); return }
        val l = top()
        if (l != null) {
            if (l.t == "settings" && l.d["s"] != null) { l.root.want = "sec:" + l.d["s"]; l.d["s"] = null; refocus++; return }
            if (l.t == "settings" && l.d["g"] != null) { l.root.want = "grp:" + l.d["g"]; l.d["g"] = null; refocus++; return }
            if (l.t == "setup") { (l.d["back"] as? () -> Unit)?.invoke(); return }
            if ((l.t == "lock" && l.d["cancel"] != true) || l.t == "boot" || (l.t == "who" && l.d["start"] == true)) return
            if (l.t == "apppick" && l.d["one"] != true) { pop(); @Suppress("UNCHECKED_CAST") (l.d["cb"] as? (List<String>) -> Unit)?.invoke(l.d["sel"] as List<String>); return }
            pop(); return
        }
        if (screenBack()) return
        if (scr != "home") { scr = "home"; refocus++; return }
        refocus++
    }

    /** Screens with their own Back behaviour (Files goes up a folder). Set by the screen. */
    var screenBack: () -> Boolean = { false }

    // ---------- profiles ----------
    fun switchTo(id: String) {
        if (profiles.none { it.id == id }) return
        pid = id; scr = "home"; pCat = 0; baseRoots.clear(); rowMem.clear(); mv = null; peek = false; refocus++
    }

    fun decoyExit() { clearL(); push("lock", "to" to D("defProf").s("me"), "cancel" to true, "exitDecoy" to true) }

    fun dpExit() {
        val f = dprev?.get("from") as? String ?: "me"; dprev = null; clearL(); switchTo(f); openSec("Decoy mode"); toast("Back to your own home")
    }

    fun panic() {
        if (!D("decoy").b() || decoy) return
        dprev = null; clearL(); switchTo(profiles.first { it.kind == "decoy" }.id)
    }

    fun visibleProfiles() = profiles.filter { !it.hidden }

    // ---------- secrets ----------
    fun pwName() = if (D("pinType").s() == "PIN") "PIN" else "password"
    fun hasPin() = D("pinHash").s().isNotEmpty()

    fun checkPin(p: String): Boolean = io.github.lin8x.fluidtv.data.Crypto.checkSecret(p, D("pinHash").s(), D("pinSalt").s())
    fun checkDecoy(p: String): Boolean = D("decoy").b() && io.github.lin8x.fluidtv.data.Crypto.checkSecret(p, D("decoyHash").s(), D("decoySalt").s())

    fun setPin(type: String, v: String) {
        val (h, s) = io.github.lin8x.fluidtv.data.Crypto.hashSecret(v)
        d = d.with("pinType", js(type)).with("pinHash", js(h)).with("pinSalt", js(s)).with("pinLen", js(v.length)).with("pinKey", js(1))
        changeHooks.forEach { it("D", "pinHash", js(h)) }
    }

    fun setDecoyPin(v: String) {
        val (h, s) = io.github.lin8x.fluidtv.data.Crypto.hashSecret(v)
        d = d.with("decoyHash", js(h)).with("decoySalt", js(s)).with("decoyLen", js(v.length))
    }

    // ---------- start-up, lock, idle ----------
    var backHeld = false
    var swallowOkUp = false
    var okDown = false
    private var lastInput = SystemClock.uptimeMillis()
    private var screenWasOff = false
    private var idleJob: Job? = null

    fun userActive() { lastInput = SystemClock.uptimeMillis() }

    /** The Menu key, or holding OK: options for whatever is focused. */
    fun menu() {
        if (peek) { endPeek(); return }
        val t = top()
        if (t != null && t.t in setOf("saver", "photo")) { pop(); return }
        if (mv != null) return
        menuHandler?.invoke()
    }

    /** Keys a layer swallows before focus sees them. */
    fun interceptKey(e: android.view.KeyEvent): Boolean {
        // "Just the wallpaper": any key brings the home screen back (checked first: at home no layer is open).
        if (peek) {
            // Right, Up or Down picks something again; Left and OK do nothing (Back and Menu are handled before this).
            val k = e.keyCode
            if (e.action == android.view.KeyEvent.ACTION_DOWN && e.repeatCount == 0 &&
                k in setOf(android.view.KeyEvent.KEYCODE_DPAD_RIGHT, android.view.KeyEvent.KEYCODE_DPAD_UP, android.view.KeyEvent.KEYCODE_DPAD_DOWN)) endPeek()
            return true
        }
        val t = top() ?: return false
        if (t.t == "saver" || t.t == "photo") { if (e.action == android.view.KeyEvent.ACTION_UP) pop(); return true }
        if (t.t == "boot") return true
        return false
    }

    /** Leaves "just the wallpaper" and puts focus back on the tile it left from. */
    fun endPeek() { if (peek) { peek = false; refocus++ } }

    private fun locked(): Boolean = layers.any { (it.t == "lock" && it.d["cancel"] != true) || it.t == "setup" || (it.t == "who" && it.d["start"] == true) || it.t == "boot" }

    fun homePressed() {
        if (locked()) return
        if (dprev != null) { dprev = null }
        goHome()
    }

    fun handleIntent(i: android.content.Intent) {
        i.getStringExtra("fluidtv.go")?.let { if (!locked()) { clearL(); go(it) } }
        // Debug builds only, for UI tests: open the welcome tour at a step ("adb", "home", …).
        if (io.github.lin8x.fluidtv.BuildConfig.DEBUG) i.getStringExtra("fluidtv.url")?.let { openWeb(it) }
        // Debug: times the link scan the old way (getComputedStyle on every element) and the new way.
        if (io.github.lin8x.fluidtv.BuildConfig.DEBUG && i.getBooleanExtra("fluidtv.bench", false)) io.github.lin8x.fluidtv.ui.browserBench(this)
        if (io.github.lin8x.fluidtv.BuildConfig.DEBUG) i.getStringExtra("fluidtv.obstep")?.let { stp ->
            val n = OB.indexOf(stp); if (n >= 0) { clearL(); push("setup", "st" to n, "tour" to true) }
        }
    }

    fun boot(firstStart: Boolean) {
        if (!onboarded) { push("setup", "st" to 0); return }
        if (!firstStart) { startFlow(auto = false); return }
        val l = push("boot")
        later(1400) { if (layers.contains(l)) { layers.remove(l); startFlow(auto = true) } }
        startIdleWatch()
    }

    fun startFlow(auto: Boolean = true) {
        startIdleWatch()
        if (D("decoy").b() && D("startDecoy").b()) { switchTo(profiles.first { it.kind == "decoy" }.id); return }
        val ps = visibleProfiles()
        val def = D("defProf").s("me").takeIf { id -> ps.any { it.id == id } } ?: ps.first().id
        if (D("showPicker").b() && ps.size > 1) { switchTo(def); push("who", "start" to true, "auto" to auto); return }
        switchTo(def)
        if (needsLock(P0)) push("lock", "to" to P0.id, "boot" to true, "auto" to auto) else afterLogin(auto)
    }

    fun needsLock(p: Profile) = p.lock && hasPin() && D("lockOn").s() == "On start"

    /** Opens the auto-start app once per power-on, unless Back is held. */
    fun afterLogin(auto: Boolean = true) {
        val a = str("auto").takeIf { it.isNotEmpty() } ?: return
        if (!auto || (bool("skip") && backHeld)) return
        val boot = runCatching { android.provider.Settings.Global.getInt(ctx.contentResolver, android.provider.Settings.Global.BOOT_COUNT) }.getOrDefault(-1)
        if (boot >= 0 && D("bootSeen").i(-2) == boot) return
        d = d.with("bootSeen", js(boot))
        later(300) { item(a)?.let { launch(it) } }
    }

    fun onScreenOff() { screenWasOff = true }

    fun onResume() {
        tint.resumed(); tintOn = false
        if (!ready) return
        if (screenWasOff && D("lockAfter").s() == "Sleep" && hasPin() && P0.lock && !locked()) lockNow()
        screenWasOff = false
        userActive()
    }

    fun onPause() { if (top()?.t == "saver") pop() }

    fun lockNow() { clearL(); push("lock", "to" to (if (decoy) D("defProf").s("me") else pid)) }

    private fun startIdleWatch() {
        if (idleJob != null) return
        idleJob = scope.launch {
            while (true) {
                delay(20_000)
                val idle = SystemClock.uptimeMillis() - lastInput
                val lockMs = when (D("lockAfter").s()) { "15 min idle" -> 15 * 60_000L; "1 h idle" -> 3_600_000L; else -> Long.MAX_VALUE }
                if (idle > lockMs && hasPin() && P0.lock && !locked()) lockNow()
                val saverMs = when (str("saver")) { "5 min" -> 300_000L; "10 min" -> 600_000L; "30 min" -> 1_800_000L; "1 hour" -> 3_600_000L; else -> Long.MAX_VALUE }
                val foreground = activity?.let { (it as? androidx.lifecycle.LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) } == true
                if (idle > saverMs && foreground && layers.none { it.t == "saver" } && !locked()) push("saver")
            }
        }
    }

    /** Opens an app, a FluidTV screen, a web app or a photo. */
    var launcher: (Item) -> Unit = {}
    fun launch(it: Item) = launcher(it)

    // ---------- sleep timer ----------
    fun sleepLabel(): String = if (sleepAt == 0L) "Off" else "${((sleepAt - System.currentTimeMillis()) / 60_000).coerceAtLeast(1)} min"
    fun cycleSleep() {
        val opts = listOf(0, 30, 60, 120)
        val cur = if (sleepAt == 0L) 0 else ((sleepAt - System.currentTimeMillis()) / 60_000).toInt()
        val next = opts.firstOrNull { it > cur + 1 } ?: 0
        sleepJob?.cancel()
        sleepAt = if (next == 0) 0L else System.currentTimeMillis() + next * 60_000L
        if (next > 0) sleepJob = later(next * 60_000L) { sleepAt = 0; goToSleep() }
        toast(if (next == 0) "Sleep timer off" else "The TV sleeps in $next min")
    }

    /** Turns the screen off: the accessibility service can, otherwise start the screensaver. */
    fun goToSleep() {
        val svc = io.github.lin8x.fluidtv.service.HomeService.instance
        if (svc != null && android.os.Build.VERSION.SDK_INT >= 28 && svc.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)) return
        runCatching { activity?.startActivity(android.content.Intent(android.content.Intent.ACTION_MAIN).setClassName("com.android.systemui", "com.android.systemui.Somnambulator")) }
            .onFailure { push("saver") }
    }

    fun pickIconPack(id: String?) {
        val packs = io.github.lin8x.fluidtv.data.IconPacks.installed(ctx)
        if (packs.isEmpty()) { toast("No icon packs installed. Icon packs install like apps, for example from F-Droid."); return }
        val cur = if (id == null) str("iconPack") else (S["ov"].obj()[id].obj()["pack"].s())
        push("choice", "t" to (if (id == null) "Icon pack for every tile" else "Icon pack for ${nm(id)}"), "sub" to "Apps the pack has no icon for keep their own.",
            "cur" to (packs.firstOrNull { it.first == cur }?.second ?: "None"),
            "opts" to (listOf(Triple("None", "Each app's own icon", "box")) + packs.map { Triple(it.second, it.first, "brush") }),
            "cb" to { v: String ->
                val p = packs.firstOrNull { it.second == v }?.first
                if (id == null) set("iconPack", p ?: "") else setKeys(listOf("ov", id, "pack"), p)
                repo.clearArt()
            })
    }

    // ---------- misc ----------
    fun later(ms: Long, f: () -> Unit): Job = scope.launch { delay(ms); f() }
    fun wOK(k: String) = !decoy || k in DSAFE
    fun wd(k: String) = str("wd.$k", "Off")
    fun wOrder() = list("wOrder").ifEmpty { io.github.lin8x.fluidtv.data.WID.keys.toList() }

    fun resetFirstRun() { onboarded = false }
    fun initialProfiles() = defProfiles()
}
