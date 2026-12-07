package io.github.lin8x.fluidtv.ui

import android.content.Intent
import android.provider.Settings
import io.github.lin8x.fluidtv.data.EMPTY
import io.github.lin8x.fluidtv.data.PRESET_KEYS
import io.github.lin8x.fluidtv.data.Profile
import io.github.lin8x.fluidtv.data.defProfiles
import io.github.lin8x.fluidtv.data.defS
import io.github.lin8x.fluidtv.data.freshState
import io.github.lin8x.fluidtv.data.js
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.data.strs
import io.github.lin8x.fluidtv.data.with
import io.github.lin8x.fluidtv.feature.Files
import io.github.lin8x.fluidtv.feature.requestPerm
import io.github.lin8x.fluidtv.data.PERMS
import io.github.lin8x.fluidtv.feature.Perms
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.io.File

/** Settings actions (mockup setAct). */
fun Ctl.setAct(a: String) {
    val (head, arg) = a.substringBefore(':') to a.substringAfter(':', "")
    when (head) {
        "pick" -> { push("imgpick", "cb" to { p: String -> set("$arg.img", p); if (arg == "bg" && str("bg.type") !in setOf("Your image", "Photo")) set("bg.type", "Your image") }); return }
        "clear" -> { val old = str("$arg.img"); set("$arg.img", null); undoable("Photo cleared") { set("$arg.img", old) }; return }
        "perm" -> { requestPerm(arg); return }
        "stf" -> { renameFolder(arg); return }
        "pdel" -> { deleteProfileFlow(arg); return }
        "vm" -> { acts["vm"]?.invoke(arg) ?: toast("Arrives with secure connection"); return }
    }
    when (a) {
        "bgsec" -> openSec("Background")
        "cats" -> { clearL(); go("cats") }
        "addphoto" -> { clearL(); addPhotoFlow() }
        "addweb" -> push("kb", "t" to "Website address", "v" to "https://", "url" to true, "cb" to { v: String -> addWebApp(v) })
        "savepre" -> push("kb", "t" to "Name your preset", "v" to "", "cb" to { t: String ->
            val n = t.trim().ifEmpty { "My look" }
            var c: JsonObject = EMPTY
            PRESET_KEYS.forEach { k -> S[k]?.let { c = c.with(k, it) } }
            S["e"]?.let { c = c.with("e", it) }; S["wd"]?.let { c = c.with("wd", it) }
            set("D.myPresets", (D("myPresets") as? JsonObject ?: EMPTY).let { JsonObject(it + (n to c)) })
            set("preset", n); toast("Saved preset $n")
        })
        "iconpack" -> pickIconPack(null)
        "wxloc" -> push("kb", "t" to "Your city", "v" to D("loc").s(), "cb" to { v: String -> if (v.isNotBlank()) { set("D.loc", v.trim()); io.github.lin8x.fluidtv.FluidApp.app.live.refreshWeather(true) } })
        "calurl" -> push("kb", "t" to "Calendar link (https or webcal)", "v" to D("calUrl").s(), "url" to true, "cb" to { v: String -> set("D.calUrl", v.trim()); io.github.lin8x.fluidtv.FluidApp.app.live.refreshCal() })
        "pcset" -> push("kb", "t" to "Your PC's name", "v" to D("pc.name").s(), "cb" to { n: String ->
            set("D.pc.name", n.trim())
            push("kb", "t" to "Its address on your network (like 192.168.1.10)", "v" to D("pc.ip").s(), "cb" to { ip: String ->
                set("D.pc.ip", ip.trim())
                push("kb", "t" to "Its MAC address, for Wake-on-LAN (like 00:11:22:33:44:55)", "v" to D("pc.mac").s(), "cb" to { m: String -> set("D.pc.mac", m.trim().lowercase()); toast("Saved") })
            })
        })
        "sstext" -> push("kb", "t" to "Your screensaver text", "v" to str("ss.text"), "cb" to { v: String -> set("ss.text", v.trim()) })
        "saver" -> push("saver")
        "tryopen" -> (item(cur)?.takeIf { it.src == "android" } ?: items.values.firstOrNull { it.src == "android" })?.let { launchApp(it) } ?: toast("No app to open")
        "autopick" -> push("apppick", "t" to "Auto-start app", "sub" to "Opens by itself when the TV turns on", "one" to true, "off" to true,
            "sel" to listOfNotNull(str("auto").takeIf { it.isNotEmpty() }), "cb" to { v: String? -> set("auto", v); toast(if (v == null) "Auto-start off" else "${nm(v)} will open when the TV turns on") })
        "setup" -> { clearL(); push("setup", "st" to 0) }
        "tour" -> { clearL(); push("setup", "st" to 0, "tour" to true) }
        "boot" -> { clearL(); boot(true) }
        "who" -> { clearL(); push("who") }
        "plist" -> push("plist")
        "pren" -> push("kb", "t" to "Profile name", "v" to P0.n, "cb" to { v: String -> if (v.isNotBlank()) setProfile(pid) { it.copy(n = v.trim().take(24)) } })
        "guestpick" -> push("apppick", "t" to "Hidden from guests", "sub" to "Guests see every app except the ones you tick", "sel" to D("guestHidden").strs(), "cb" to { v: List<String> -> set("D.guestHidden", v) })
        "padd" -> push("kb", "t" to "Name for the new profile", "v" to "", "cb" to { v: String ->
            val n = v.trim().ifEmpty { "New profile" }
            val id = "u" + System.currentTimeMillis().toString(36)
            val colours = listOf(0xFF2FBF71, 0xFF2F8FD8, 0xFFE0467C, 0xFFD9B42B, 0xFF8C4DFF)
            profiles.add(profiles.indexOfFirst { it.kind == "guest" }.coerceAtLeast(0), Profile(id, n, colours[profiles.size % colours.size], "user", false, false, defS()))
            toast("Added $n. It gets its own look, apps and settings.")
        })
        "notif" -> push("notif")
        "permall" -> permAll(PERMS.map { it.first }.filter { !Perms.granted(ctx, it) })
        "phone" -> { clearL(); go("phone") }
        "shared" -> { clearL(); go("shared") }
        "network" -> { clearL(); go("network") }
        "monitor" -> { clearL(); go("monitor") }
        "about" -> { clearL(); go("about") }
        "browser" -> { clearL(); go("browser") }
        "apps-hidden" -> { clearL(); aF = "Hidden"; go("apps") }
        "andset" -> openAndroidSettings()
        "wifiset" -> openAndroidSettings(Settings.ACTION_WIFI_SETTINGS)
        "pintype" -> push("choice", "t" to "Unlock with", "sub" to "Pick one, then set it. Your current one keeps working until the new one is saved.", "cur" to D("pinType").s(),
            "opts" to listOf(Triple("PIN", "1 to 12 digits on the number pad. Quick with the remote.", "grid"), Triple("Password", "Letters, numbers and symbols. Typed on the remote's keyboard or your paired phone.", "key")),
            "cb" to { v: String -> if (v == D("pinType").s() && hasPin()) toast("Already using a ${pwName()}") else setSecretFlow(v) })
        "pin" -> setSecretFlow(D("pinType").s("PIN"))
        "lock" -> { if (!hasPin()) toast("Set a ${pwName()} first") else { clearL(); push("lock", "to" to pid, "cancel" to true) } }
        "dpin" -> setDecoySecretFlow()
        "decoyapps" -> push("apppick", "t" to "Decoy apps", "sub" to "These are the only apps on the decoy home screen",
            "sel" to ((ZS["cats"] as? JsonArray)?.firstOrNull()?.obj()?.get("it").strs()), "cb" to { v: List<String> ->
                val cats = (ZS["cats"] as? JsonArray).orEmpty().map { it.obj() }.ifEmpty { listOf(js(mapOf("n" to "Apps", "it" to emptyList<String>())).obj()) }
                set("Z.cats", listOf(cats[0].with("it", js(v))) + cats.drop(1))
            })
        "decoycopy" -> {
            val z = profiles.first { it.kind == "decoy" }; val old = z.s
            var n = S
            listOf("cats", "pins", "hidden", "auto", "ov", "known", "seeded", "recent").forEach { k -> n = old[k]?.let { v -> n.with(k, v) } ?: n.with(listOf(k), null) }
            io.github.lin8x.fluidtv.data.WID.keys.forEach { k -> if (k !in io.github.lin8x.fluidtv.data.DSAFE) n = n.with("wd.$k", js("Off")) }
            replaceS(z.id, n)
            undoable("The decoy home now has your style, with its own apps") { replaceS(z.id, old) }
        }
        "decoyedit" -> { dprev = mapOf("from" to pid, "edit" to true); clearL(); switchTo(profiles.first { it.kind == "decoy" }.id); openSet(); toast("Editing the decoy home. Every setting here changes only the decoy.") }
        "decoy" -> { dprev = mapOf("from" to pid); clearL(); switchTo(profiles.first { it.kind == "decoy" }.id); toast("Previewing the decoy home. Press Back to return.") }
        "report", "ownconn" -> push("doc", "v" to "conn")
        "export" -> exportData()
        "wipe", "rs_wipe" -> { clearL(); push("lock", "to" to pid, "cancel" to true, "msg" to "Enter ${pwName()} to erase everything", "after" to { eraseAll() }, "skipIfNoPin" to true) }
        "rs_me" -> {
            val old = S; val k = P0.kind
            var n = defProfiles().first { it.kind == k }.s
            io.github.lin8x.fluidtv.data.LAYOUT_K.forEach { x -> old[x]?.let { n = n.with(x, it) } }
            listOf("known", "seeded", "recent").forEach { x -> old[x]?.let { n = n.with(x, it) } }
            replaceS(pid, n); undoable("Your settings are back to the start") { replaceS(pid, old) }
        }
        "rs_lay" -> {
            val old = S; val d0 = defProfiles().first { it.kind == P0.kind }.s
            var n = old
            io.github.lin8x.fluidtv.data.LAYOUT_K.forEach { x -> n = n.with(listOf(x), d0[x]) }
            n = n.with("seeded", js(0)).with("known", js(emptyList<String>()))
            replaceS(pid, n); undoable("Home layout is back to the start") { replaceS(pid, old) }
        }
        "rs_all" -> {
            val old = profiles.toList()
            profiles.toList().forEach { p -> replaceS(p.id, (defProfiles().firstOrNull { it.kind == p.kind }?.s ?: defS()).with("seeded", js(0))) }
            undoable("Every profile is back to the start") { old.forEach { p -> replaceS(p.id, p.s) } }
        }
        "atrest" -> toast("Encrypted at rest: AES-256-GCM, key kept in the Android Keystore, PINs stored only as salted hashes")
        "setdef" -> push("deflaunch")
        "homestatus" -> if (Perms.restricted(ctx) && !isDefaultHome()) push("restricted") else toast(homeStatus())
        "homeesc" -> escapeHome()
        "devlist" -> push("devices")
        "devlink" -> push("link")
        "srvhow", "pclink" -> push("srvhow")
        "steam" -> push("steam")
        "moonlight" -> useMoonlight(this)
        "tvaddr" -> toast(tvIp().ifEmpty { "Not connected to a network" }.let { if (it.contains('.')) "This TV is $it on your network" else it })
        "adbtv" -> push("adbtv")
        "phonepage" -> { clearL(); go("phone") }
        "homeback" -> takeHomeBack()
        "srcqr" -> push("qr", "t" to "Source code", "url" to "https://github.com/Lin8x/FluidTV-Launcher",
            "sub" to "Scan to open the code on your phone. Apache-2.0: you can read, change and share it.")
        else -> (acts[a] ?: acts[head])?.invoke(arg) ?: toast("This arrives in a later update")
    }
}

/** Steps through Android's permission screens one at a time. */
fun Ctl.permAll(todo: List<String>) {
    if (todo.isEmpty()) { toast("All set. Everything FluidTV needs is allowed."); return }
    requestPerm(todo.first()) { later(400) { permAll(todo.drop(1).filter { !Perms.granted(ctx, it) }) } }
}

fun Ctl.renameFolder(f: String) {
    val cur = D("stDir.$f").s()
    push("kb", "t" to "Folder name", "v" to cur, "cb" to { v: String ->
        val n = v.trim().trim('/').ifEmpty { return@to }
        val root = Files.root(this); val from = File(root, cur); val to = File(root, n)
        if (from.exists() && !to.exists()) from.renameTo(to)
        set("D.stDir.$f", n)
    })
}

/** PIN or password, typed twice. */
fun Ctl.setSecretFlow(type: String, after: (() -> Unit)? = null) {
    val isP = type == "PIN"
    push("kb", "t" to if (isP) "New PIN · 1 to 12 digits" else "New password", "v" to "", "num" to isP, "mask" to true, "max" to if (isP) 12 else 64, "cb" to { v: String ->
        when {
            v.isEmpty() -> toast(if (isP) "A PIN needs at least 1 digit" else "A password needs at least 1 character")
            checkDecoy(v) -> toast("That is your decoy ${if (isP) "PIN" else "password"}. Pick another")
            else -> push("kb", "t" to if (isP) "Type the PIN again" else "Type the password again", "v" to "", "num" to isP, "mask" to true, "max" to if (isP) 12 else 64, "cb" to { w: String ->
                if (w != v) toast("They did not match. Try again.")
                else {
                    val typeChanged = D("pinType").s() != type
                    setPin(type, v)
                    if (D("lockOn").s() == "Off" && P0.kind == "owner") set("D.lockOn", "On start")
                    toast("${if (isP) "PIN" else "Password"} saved. Your backups are protected by it too.")
                    io.github.lin8x.fluidtv.feature.Keys.pinChanged(this, v)
                    if (D("decoy").b() && (typeChanged || D("decoyLen").toString().toIntOrNull()?.let { it > v.length } == true)) {
                        later(700) { toast("Now set a new decoy ${pwName()} to match"); setDecoySecretFlow() }
                    }
                    after?.invoke()
                }
            })
        }
    })
}

fun Ctl.setDecoySecretFlow() {
    val isP = D("pinType").s() == "PIN"
    val max = D("pinLen").toString().toIntOrNull() ?: 12
    push("kb", "t" to "New decoy ${if (isP) "PIN" else "password"} · up to $max ${if (isP) "digits" else "characters"}", "v" to "", "num" to isP, "mask" to true, "max" to max, "cb" to { v: String ->
        when {
            v.isEmpty() -> toast("It needs at least 1 ${if (isP) "digit" else "character"}")
            checkPin(v) -> toast("Use a different one from your real ${pwName()}")
            else -> { setDecoyPin(v); toast("Decoy ${pwName()} saved" + if (v.length < max) ". Tip: the same length as your real one looks identical to anyone watching" else "") }
        }
    })
}

fun Ctl.deleteProfileFlow(id: String) {
    val p = profiles.firstOrNull { it.id == id } ?: return
    val doIt = {
        val was = pid == id; val dp = D("defProf").s()
        val keep = p
        val ix = profiles.indexOf(p)
        profiles.remove(p)
        if (dp == id) set("D.defProf", profiles.firstOrNull { !it.hidden && it.kind != "guest" }?.id ?: profiles.first { it.kind == "guest" }.id)
        clearL(); if (was) switchTo(profiles.firstOrNull { !it.hidden && it.kind != "guest" }?.id ?: profiles.first { it.kind == "guest" }.id)
        openSec("Profiles")
        undoable("Deleted ${p.n}" + if (visibleProfiles().size == 1) ". Only Guest is left" else "") { profiles.add(ix, keep); set("D.defProf", dp); if (was) switchTo(id) }
    }
    if ((p.kind == "owner" || p.lock) && hasPin()) push("lock", "to" to pid, "cancel" to true, "msg" to "Enter ${pwName()} to delete ${p.n}", "after" to doIt)
    else doIt()
}

fun Ctl.isDefaultHome(): Boolean {
    val ri = ctx.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
    return ri?.activityInfo?.packageName == ctx.packageName
}

/**
 * Asks Android to make FluidTV the home app: the Home role where Android offers it, otherwise
 * Android's Default home app screen, otherwise the "Open with" chooser. [after] gets whether it
 * worked. Google TV keeps the role for its own launcher, so there it usually comes back false.
 */
fun Ctl.askHomeRole(after: (Boolean) -> Unit) {
    val act = activity ?: return after(false)
    if (isDefaultHome()) return after(true)
    permReturn = { after(isDefaultHome()) }
    val ok = runCatching {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val rm = ctx.getSystemService(android.app.role.RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME) && !rm.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)) {
                act.startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME), 78); return@runCatching true
            }
        }
        val hs = Intent(android.provider.Settings.ACTION_HOME_SETTINGS)
        val target = hs.resolveActivity(ctx.packageManager)
        // Android TV answers this with an empty stub screen, so only use a real one.
        if (target != null && !target.className.endsWith("EmptyStubActivity")) { act.startActivity(hs.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return@runCatching true }
        act.startActivity(Intent.createChooser(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), "Choose your home screen").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    }.getOrDefault(false)
    if (!ok) { permReturn = null; after(false) }
}

/**
 * The way out: FluidTV stops taking the Home button, stops being the default home app, and opens
 * the TV's own home screen. Settings › System › Home button › Take the Home button back undoes it.
 */
fun Ctl.escapeHome() {
    set("D.homePaused", 1)
    @Suppress("DEPRECATION") runCatching { ctx.packageManager.clearPackagePreferredActivities(ctx.packageName) }
    val pm = ctx.packageManager
    val stock = io.github.lin8x.fluidtv.service.HomeService.STOCK.firstNotNullOfOrNull { p ->
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(p).takeIf { it.resolveActivity(pm) != null }
    }
    val msg = if (stock != null) "FluidTV let go of the Home button. To take it back: FluidTV › Settings › System › Home button"
        else "FluidTV let go of the Home button, but the TV's own home screen is turned off (the ADB way). From a computer: adb shell pm enable com.google.android.apps.tv.launcherx"
    android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_LONG).show()
    runCatching { ctx.startActivity((stock ?: Intent(android.provider.Settings.ACTION_SETTINGS)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Undoes [escapeHome]. */
fun Ctl.takeHomeBack() {
    set("D.homePaused", 0)
    toast(if (Perms.a11yOn(ctx) || isDefaultHome()) "FluidTV has the Home button again" else "Home button on. Allow Accessibility so Home opens FluidTV")
}

fun Ctl.homeStatus(long: Boolean = true): String = when {
    D("homePaused").b() -> if (long) "Paused: Home opens the TV's own home screen" else "Paused"
    isDefaultHome() -> if (long) "Working: FluidTV is the default home app" else "Default home app"
    Perms.a11yOn(ctx) && D("home").s() != "ADB" -> if (long) "Working through Accessibility" else "Through Accessibility"
    Perms.restricted(ctx) -> if (long) "Blocked: Android turned Accessibility off for FluidTV. Press OK for the fix" else "Blocked by Android"
    else -> if (long) "Not set up yet: Home still opens the stock launcher" else "Not set up"
}

/** One readable file with everything FluidTV keeps (secrets left out). */
fun Ctl.exportData() {
    val dir = Files.root(this).apply { mkdirs() }
    val f = File(dir, "fluidtv-data.json")
    val d2 = d.with(listOf("pinHash"), null).with(listOf("pinSalt"), null).with(listOf("decoyHash"), null).with(listOf("decoySalt"), null)
        .with(listOf("server"), js(mapOf("url" to D("server.url").s())))
        .with(listOf("bks"), js((D("bks") as? JsonArray).orEmpty().map { it.obj().with(listOf("pass"), null).with(listOf("key"), null) }))
    val out = io.github.lin8x.fluidtv.data.AppState(profiles.toList(), d2, onboarded)
    runCatching { f.writeText(kotlinx.serialization.json.Json { prettyPrint = true }.encodeToString(io.github.lin8x.fluidtv.data.AppState.serializer(), out)) }
        .onSuccess { toast("Saved ${f.name} to ${D("stRoot").s()}") }.onFailure { toast("Could not write to ${D("stRoot").s()}. Allow \"Photos, videos and files\" first.") }
}

/** Erase everything and start over (the encrypted server backup is untouched). */
fun Ctl.eraseAll() {
    File(ctx.filesDir, "images").deleteRecursively()
    io.github.lin8x.fluidtv.feature.Keys.forget(ctx)
    val f = freshState()
    profiles.clear(); profiles.addAll(f.profiles); d = f.d; onboarded = false
    switchTo("me"); clearL(); push("setup", "st" to 0); toast("Everything erased. Setting up from the start.")
}
