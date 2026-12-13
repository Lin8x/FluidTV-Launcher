package io.github.lin8x.fluidtv.ui

import io.github.lin8x.fluidtv.data.ACCENT_NAMES
import io.github.lin8x.fluidtv.data.BGAN
import io.github.lin8x.fluidtv.data.BGFX
import io.github.lin8x.fluidtv.data.BGT
import io.github.lin8x.fluidtv.data.COLS
import io.github.lin8x.fluidtv.data.DSAFE
import io.github.lin8x.fluidtv.data.GRADS
import io.github.lin8x.fluidtv.data.PATS
import io.github.lin8x.fluidtv.data.PERMS
import io.github.lin8x.fluidtv.data.PRESETS
import io.github.lin8x.fluidtv.data.WID
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.i
import io.github.lin8x.fluidtv.data.l
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.data.strs
import io.github.lin8x.fluidtv.feature.Perms
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/* Settings as data, ported from the mockup's GROUPS, SEC and the row helpers Y, T, SL, A, N, H. */

sealed class SR(val l: String) {
    open val h: String? = null
    open val adv: Boolean = false
    open val whenF: (Ctl) -> Boolean = { true }
}
class Cy(val k: String, l: String, val o: List<String>, val idx: Boolean = false, override val h: String? = null, override val adv: Boolean = false,
         override val whenF: (Ctl) -> Boolean = { true }, val fmt: ((String) -> String)? = null, val set: ((Ctl, String) -> Unit)? = null) : SR(l)
class Tg(val k: String, l: String, override val h: String? = null, override val adv: Boolean = false, override val whenF: (Ctl) -> Boolean = { true },
         val set: ((Ctl, Boolean) -> Unit)? = null) : SR(l)
class Sl(val k: String, l: String, val min: Int, val max: Int, val step: Int, val u: String, override val h: String? = null, override val adv: Boolean = false,
         override val whenF: (Ctl) -> Boolean = { true }) : SR(l)
class Ac(l: String, val a: String, override val h: String? = null, val v: ((Ctl) -> String)? = null, override val whenF: (Ctl) -> Boolean = { true },
         override val adv: Boolean = false, val danger: Boolean = false) : SR(l)
class Nt(l: String) : SR(l)
class Hd(l: String) : SR(l)
class Pr(val p: String) : SR(p)

class Sec(val n: String, val g: String, val prev: Boolean = false, val adv: Boolean = false, val sum: (Ctl) -> String, val rows: (Ctl) -> List<SR>)
class Grp(val n: String, val g: String, val d: String, val secs: List<String>)

data class SetHit(val label: String, val section: String)

object SettingsModel {
    val GROUPS = listOf(
        Grp("Appearance", "brush", "Presets, tiles, progress bars, effects, background, widgets, screensaver",
            listOf("Presets", "Look", "Tiles and icons", "Progress bars", "Effects", "Background", "Widgets", "Screensaver", "Motion", "Accent applies to")),
        Grp("Home screen", "grid", "Categories, favourites, start-up app", listOf("Home and categories", "Start-up")),
        Grp("Profiles", "user", "Who uses this TV, picker at start, guest apps", listOf("Profiles")),
        Grp("Notifications and phone", "bell", "Pop-ups, phone pairing, sharing", listOf("Notifications", "Phone", "Sharing")),
        Grp("Devices and linking", "remote", "Server, phone, gaming PC, this TV's address", listOf("Linked devices", "FluidTV server", "Gaming PC", "This TV")),
        Grp("Privacy and security", "lock", "Lock, decoy, network, encryption", listOf("Lock", "Decoy mode", "Privacy", "Network", "Encryption")),
        Grp("System", "pulse", "Performance, default launcher, backups, sync, browser, reset, about",
            listOf("Performance", "Home button", "Permissions", "Screenshots and recording", "Backup and server", "TVs and sync", "Browser", "Reset", "About and updates")),
    )

    fun groupOf(name: String): Int = GROUPS.indexOfFirst { name in it.secs }.coerceAtLeast(0)
    fun sec(name: String): Sec? = SECS.firstOrNull { it.n == name }

    fun search(ctl: Ctl, q: String): List<SetHit> = SECS.flatMap { s ->
        runCatching { s.rows(ctl) }.getOrDefault(emptyList()).filter { r -> r !is Nt && r !is Hd && r.l.contains(q, true) }.map { SetHit(it.l, s.n) }
    }

    private fun bgRows(p: String, o: (Ctl) -> JsonObject): List<SR> {
        fun w(vararg t: String): (Ctl) -> Boolean = { c -> o(c)["type"].s() in t }
        return listOf(
            Hd("Base"),
            Cy("$p.type", "Base", BGT, h = "The bottom layer. Ambient takes its colour from the selected app. Mix it with an effect and an animation below."),
            Cy("$p.col", "Colour", COLS.keys.toList(), whenF = w("Colour")),
            Cy("$p.grad", "Gradient", GRADS.keys.toList(), whenF = w("Gradient")),
            Ac("Choose a photo…", "pick:$p", "Pick any image. It is copied into FluidTV's private storage.", { c -> if (o(c)["img"].s().isNotEmpty()) "Your photo" else "None" }, w("Your image", "Photo")),
            Ac("Clear photo", "clear:$p", whenF = { c -> o(c)["img"].s().isNotEmpty() }),
            Hd("Effect on top"),
            Cy("$p.fx", "Effect", BGFX, h = "Layered over the base: stars, soft colour blobs, patterns, bokeh lights, aurora, snow, rain or a grid."),
            Cy("$p.pat", "Pattern", PATS, whenF = { c -> o(c)["fx"].s() == "Pattern" }),
            Sl("$p.fxop", "Effect strength", 10, 100, 10, "%", whenF = { c -> o(c)["fx"].s() != "None" }),
            Hd("Animation"),
            Cy("$p.anim", "Animation", BGAN, h = "Drift moves slowly, Breathe pulses, Twinkle sparkles, Flow shifts colour, Fall makes the effect fall like snow. Lite mode turns animation off on slow boxes."),
            Cy("$p.speed", "Speed", listOf("Slow", "Medium", "Fast"), whenF = { c -> o(c)["anim"].s() != "None" }),
            Hd("Finish"),
            Sl("$p.blur", "Blur", 0, 40, 2, "px", h = "Needs Android 12 or newer."), Sl("$p.dim", "Dim", 0, 80, 5, "%"),
            Sl("$p.sat", "Saturation", 0, 200, 10, "%", h = "Needs Android 12 or newer."),
            Tg("$p.vig", "Vignette"), Tg("$p.tint", "Tint with accent colour"), Tg("$p.grain", "Grain"),
        )
    }

    fun secName(ctl: Ctl) = io.github.lin8x.fluidtv.ui.secName(ctl)

    val SECS: List<Sec> = listOf(
        Sec("Presets", "layers", prev = true, sum = { c -> c.str("preset").let { if (it == "Custom") "Custom look" else it } }, rows = { c ->
            PRESETS.keys.map { Pr(it) } + (c.D("myPresets") as? JsonObject).orEmpty().keys.map { Pr(it) } + listOf(
                Ac("Save this look as a preset", "savepre", "Keeps your tiles, effects and widgets as a preset you can switch back to."),
                Nt("A preset sets tiles, corners, names, icon style, focus effect, effects and sometimes widgets in one go. Change anything after and it becomes your own."))
        }),
        Sec("Look", "star", sum = { c -> "${c.str("mode")} mode · ${c.str("theme")} · ${ACCENT_NAMES.getOrElse(c.int("acc")) { "" }}" }, rows = { _ ->
            listOf(
                Cy("mode", "Layout mode", listOf("Fluid", "X", "P", "S"), h = "Fluid: big top area and rows. X: flat tiles. P: icons over full-screen art. S: one big row with round shortcuts underneath."),
                Cy("theme", "Theme", listOf("Dark", "Light", "Auto"), h = "Auto is light from 7 AM to 7 PM."),
                Cy("acc", "Accent colour", ACCENT_NAMES, idx = true, h = "Used for the focus ring and highlights. Focus never changes it."),
                Tg("tintBg", "Tint the background with the focused app", h = "Off: the background stays your wallpaper wherever focus goes. On: it takes the colours of the app you move to."),
                Cy("hero", "Top area", listOf("Large", "Small", "Off"), whenF = { c -> c.str("mode") == "Fluid" }, h = "The big area that shows the selected app."),
                Ac("Background and wallpaper", "bgsec"))
        }),
        Sec("Tiles and icons", "grid", prev = true, sum = { c -> "${c.str("shape")} · ${c.str("size")} · ${c.str("corner")} ${c.int("radius")}px" }, rows = { _ ->
            listOf(
                Cy("shape", "Tile shape", listOf("Wide", "Square", "Poster")), Cy("size", "Tile size", listOf("S", "M", "L", "XL")),
                Cy("corner", "Corner style", listOf("Rounded", "Squircle", "Pill", "Circle", "Cut", "Leaf", "Sharp"), h = "Squircle is the smooth Apple-style corner. Cut and Leaf are decorative."),
                Sl("radius", "Corner rounding", 0, 90, 2, "px", whenF = { c -> c.str("corner") !in setOf("Pill", "Circle", "Sharp") }),
                Cy("names", "App names", listOf("Focused", "Always", "Never"), h = "Focused shows the name only under the selected tile."),
                Cy("icon", "Icon style", listOf("Original", "Tinted", "Mono", "Glass", "Outline", "Pastel"), h = "Original uses each app's TV banner where it has one."),
                Tg("rowt", "Row titles"),
                Ac("Icon packs", "iconpack", "Icon packs install like apps. Pick one here and every tile updates.", { c -> c.str("iconPack").ifEmpty { "None" }.substringAfterLast('.') }),
                Nt("Change one app: press Menu on its tile, then Edit icon and name. You can use your own image there too."))
        }),
        Sec("Progress bars", "bolt", prev = true, sum = { c -> if (c.str("bars") == "Off") "Off" else "${c.str("pb.style")} · ${c.str("pb.pos")}" }, rows = { _ ->
            val on: (Ctl) -> Boolean = { c -> c.str("bars") != "Off" }
            listOf(
                Cy("bars", "Show on", listOf("Off", "Continue row only", "Everywhere"), h = "Where a bar shows how far through a show, game or song you are. Apps report this while they play."),
                Cy("pb.style", "Style", listOf("Line", "Thick", "Pill", "Glow", "Segments"), whenF = on),
                Cy("pb.pos", "Position", listOf("Inside bottom", "Below tile", "Top edge"), whenF = on),
                Sl("pb.h", "Thickness", 2, 10, 1, "px", whenF = on),
                Cy("pb.col", "Colour", listOf("Accent", "White", "App colour", "Rainbow"), whenF = on),
                Tg("pb.track", "Show the empty part", whenF = on), Tg("pb.pct", "Show percentage", whenF = on))
        }),
        Sec("Effects", "brush", prev = true, sum = { c -> "${c.str("e.shadow")} shadow · ${c.str("e.gloss")} finish" }, rows = { _ ->
            listOf(
                Cy("e.shadow", "Shadow", listOf("None", "Soft", "Hard", "Long", "Float", "Glow")),
                Cy("e.stroke", "Border", listOf("None", "Thin", "Thick", "Accent", "Double")),
                Cy("e.gloss", "Finish", listOf("None", "Gloss", "Sheen", "Matte")),
                Cy("e.duo", "Colour wash", listOf("Off", "Accent", "Sunset"), h = "Tints every icon with one colour for a matching set."),
                Tg("e.grain", "Film grain"), Tg("e.reflect", "Reflection underneath"),
                Sl("e.rstr", "Reflection strength", 5, 100, 5, "%", whenF = { c -> c.bool("e.reflect") }),
                Tg("e.inner", "Inner shadow (embossed)", adv = true),
                Sl("e.sat", "Saturation", 0, 200, 10, "%", adv = true), Sl("e.bri", "Brightness", 50, 150, 5, "%", adv = true))
        }),
        Sec("Background", "image", sum = { c -> c.S["bg"].obj().let { b -> b["type"].s() + (if (b["fx"].s() != "None") " + " + b["fx"].s() else "") + (if (b["anim"].s() != "None") " · " + b["anim"].s() else "") } },
            rows = { _ -> bgRows("bg") { c -> c.S["bg"].obj() } }),
        Sec("Widgets", "cloud", sum = { c -> "${WID.keys.count { c.wd(it) != "Off" }} on" }, rows = { c ->
            listOf(Nt("Each widget can sit in the top bar (press Up to reach it), float in the top area, sit in its own row, or be off. Press Menu on a widget to move it. Bluetooth shows every connected device with its battery, and hides itself when nothing is connected.")) +
                WID.keys.filter { c.wOK(it) }.map { k -> Cy("wd.$k", WID[k]!!.first, listOf("Off", "Top bar", "Top area", "Home row")) } +
                (if (c.decoy) listOf(Nt("The decoy home only offers widgets that cannot show anything personal: clock, weather, photo frame and Bluetooth.")) else emptyList()) +
                listOf(
                    Cy("wPos", "Widget row position", listOf("Top", "After favourites", "Bottom")),
                    Cy("wArea", "Top area widgets sit", listOf("Right", "Left", "Under the title"), h = "Where Top area widgets float over your wallpaper, next to the app info."),
                    Cy("h24", "Clock format", listOf("12-hour", "24-hour"), idx = true), Cy("unit", "Temperature", listOf("°F", "°C"), set = { cc, v -> cc.set("unit", v); io.github.lin8x.fluidtv.FluidApp.app.live.refreshWeather(true) }),
                    Ac("Weather location", "wxloc", v = { cc -> cc.D("loc").s().ifEmpty { "Not set" } }),
                    Ac("Calendar link (.ics)", "calurl", "Paste or type the private iCal link from your calendar. Only FluidTV reads it, every 15 minutes.", { cc -> if (cc.D("calUrl").s().isEmpty()) "Not set" else "Set" }),
                    Ac("Gaming PC", "pcset", "Its name, network address and MAC address, for Wake-on-LAN and the online check. Same setting as Devices and linking › Gaming PC.", { cc -> cc.D("pc.name").s().ifEmpty { "Not set" } }))
        }),
        Sec("Screensaver", "moon", sum = { c -> if (c.str("saver") == "Never") "Off" else "After ${c.str("saver")} · ${c.str("ss.src")}" }, rows = { c ->
            listOf(
                Cy("saver", "Starts after", listOf("5 min", "10 min", "30 min", "1 hour", "Never")),
                Hd("Picture"),
                Cy("ss.src", "Picture", listOf("Photos slideshow", "Same as my background", "Its own background", "Black"),
                    h = "Photos cycles through your photos and the pictures in your FluidTV folder. Its own background lets you mix a base, an effect and an animation just for the screensaver. Black is easiest on OLED TVs."),
                Cy("ss.motion", "Photo motion", listOf("Slow zoom", "Drift", "Still"), whenF = { cc -> cc.str("ss.src") == "Photos slideshow" }),
            ) + (if (c.str("ss.src") == "Its own background") bgRows("ss.b") { cc -> cc.S["ss"].obj()["b"].obj() }.drop(1) else emptyList()) + listOf(
                Sl("ss.dim", "Dim the picture", 0, 80, 5, "%"),
                Hd("What shows"), Tg("ss.clock", "Clock"), Tg("ss.date", "Date"), Tg("ss.weather", "Weather"), Tg("ss.playing", "Now playing"),
                Ac("Your own text", "sstext", "A line of your own, like a name, a quote or a reminder.", { cc -> cc.str("ss.text").let { if (it.isEmpty()) "None" else it.take(18) + if (it.length > 18) "…" else "" } }),
                Hd("Style"),
                Cy("ss.pos", "Position", listOf("Bottom left", "Bottom right", "Top left", "Top right", "Centre")),
                Cy("ss.font", "Font", listOf("Bold", "Light", "Serif", "Mono", "Rounded")),
                Sl("ss.size", "Clock size", 60, 200, 10, "px"),
                Cy("ss.col", "Text colour", listOf("White", "Accent", "Warm", "Soft grey")),
                Tg("ss.shift", "Move text a little every minute", h = "Protects the TV from burn-in. Turn off if you like it perfectly still."),
                Ac("Preview full screen", "saver"))
        }),
        Sec("Motion", "pulse", sum = { c -> "${c.str("anim")} · ${c.str("fx")}" }, rows = { _ ->
            listOf(
                Cy("anim", "Animation style", listOf("Auto", "Fluid", "Smooth", "Snappy", "Off"), h = "Auto is Smooth on boxes with 2 GB of memory or less, Fluid otherwise. Fluid has a gentle spring, Smooth keeps motion short and light, Snappy is quick and direct."),
                Cy("openAnim", "Opening apps", listOf("Grow from tile", "Zoom from tile", "Fade", "Slide up", "Android default", "None"),
                    h = "How an app appears when you open it. Android lets the home screen choose this for every app it opens. Android default uses each app's own animation."),
                Ac("Try it", "tryopen"),
                Cy("fx", "Focus effect", listOf("Lift", "Glow", "Outline", "Shine", "Tilt", "Pop", "Breathe", "Underline", "Spotlight"), h = "How the selected tile shows it is selected."),
                Tg("parallax", "Parallax on the top area"))
        }),
        Sec("Accent applies to", "bolt", adv = true, sum = { c -> "${listOf("ring", "sel", "glow", "clock", "rowt", "bars").count { c.bool("accT.$it") }} of 6 places" }, rows = { _ ->
            listOf(Tg("accT.ring", "Focus ring"), Tg("accT.sel", "Buttons and highlights"), Tg("accT.glow", "Background glow"),
                Tg("accT.clock", "Clock and widgets"), Tg("accT.rowt", "Row titles"), Tg("accT.bars", "Progress lines and meters"))
        }),
        Sec("Home and categories", "grid", sum = { c -> "${c.cats().size} categories · ${c.list("pins").size} favourites" }, rows = { _ ->
            listOf(
                Ac("Manage categories", "cats", "Add, rename, reorder, hide or remove rows, and choose what is in them."),
                Tg("pinRow", "Favourites row at the top"), Tg("cont", "Continue row"),
                Tg("peek", "Show just the wallpaper", h = "Press Left past the first tile and the home screen fades away so you only see your background. Any button brings it back."),
                Ac("Add a photo", "addphoto", "Pick an image, choose a category, then move it where you want."),
                Ac("Add a web app", "addweb", "Any website as a tile. It opens full screen in FluidTV Browser."))
        }),
        Sec("Start-up", "power", sum = { c -> "Auto-start: " + c.str("auto").let { if (it.isEmpty()) "Off" else c.nm(it) } }, rows = { _ ->
            listOf(
                Ac("Auto-start app", "autopick", "Opens one app by itself every time the TV turns on. Any app works.", { c -> c.str("auto").let { if (it.isEmpty()) "Off" else c.nm(it) } }),
                Tg("skip", "Hold Back during start-up to skip"),
                Ac("Run first-time setup again", "setup"), Ac("Simulate power-on", "boot"))
        }),
        Sec("Profiles", "user", sum = { c -> "${c.visibleProfiles().size} profiles · ${c.P0.n}" }, rows = { c ->
            listOf(
                Tg("D.showPicker", "Show profile picker at start", h = "Turn off to go straight into the default profile. With one profile it always skips the picker."),
                Cy("D.defProf", "Default profile", c.visibleProfiles().map { it.id }, fmt = { v -> c.profiles.firstOrNull { it.id == v }?.n ?: v }),
                Ac("Switch profile", "who"),
                Ac("Pictures, names and colours", "plist", "A photo, a built-in avatar or just the letter, for each profile."),
                Ac("Rename ${c.P0.n}", "pren", "Shows on your profile and the lock screen."),
                Ac("Choose apps hidden from guests", "guestpick", "Guests see every app except these."),
                Ac("Add profile", "padd", "Profiles get their own layout, look, widgets, lock and settings."),
                Hd("Delete a profile"),
            ) + c.visibleProfiles().filter { it.kind != "guest" }.map { p ->
                Ac("Delete ${p.n}", "pdel:${p.id}", if (p.kind == "owner") "Removes ${p.n}'s layout, look and settings from this TV. Your PIN, decoy home and backups stay until you erase everything." else "Removes this profile and its own layout and settings.",
                    { _ -> if (p.kind == "owner") "Needs ${c.pwName()}" else "" }, danger = true)
            } + listOf(
                Nt("Guest always stays, so the TV can still be used after every other profile is deleted."),
                Nt("Every profile keeps its own settings: look, tiles, widgets, categories, favourites and privacy options. Kids sees only Android and web apps."))
        }),
        Sec("Notifications", "bell", sum = { c -> if (c.bool("dnd")) "Do not disturb" else "Pop-ups " + if (c.bool("pops")) "on" else "off" }, rows = { _ ->
            listOf(
                Ac("Open notifications", "notif"), Tg("dnd", "Do not disturb"), Tg("pops", "Pop-ups while watching", h = "Over other apps this needs \"Display over other apps\"."),
                Tg("nPhone", "From your phone"), Tg("nApps", "From TV apps"), Tg("nSys", "From FluidTV and your server"),
                Tg("hideNotif", "Hide message text on screen", h = "Shows \"New notification\" instead of who sent it and what it says."),
                Ac("Notification access", "perm:notif", v = { c -> if (Perms.granted(c.ctx, "notif")) "Allowed" else "Not allowed" }))
        }),
        Sec("Phone", "phone", sum = { c -> "${(c.D("phones") as? JsonArray)?.size ?: 0} paired" }, rows = { _ ->
            listOf(Ac("Open phone pairing", "phone"),
                Nt("Pair by scanning a code. Your phone opens a small remote served by this TV on your home network: remote, keyboard and a way to send photos and links. Nothing is installed and nothing leaves your network."))
        }),
        Sec("Sharing", "box", sum = { c -> c.D("share").s() + " · " + c.D("stRoot").s() }, rows = { c ->
            listOf(
                Cy("D.share", "Share with computer", listOf("Auto-sync", "Manual", "Off"), h = "Auto-sync keeps the FluidTV folder in step with your FluidTV server, which your computer can open."),
                Ac("Open Files", "shared"), Tg("D.inbox", "Accept links and files from phones"),
                Hd("Where files are kept"),
                Cy("D.stRoot", "Main folder", listOf("Download/FluidTV", "Documents/FluidTV", "Movies/FluidTV"),
                    h = "Everything FluidTV saves goes in one folder you can open in any file manager. Download and Documents are Android's standard shared folders, so your files stay even if FluidTV is removed."),
            ) + listOf("fromPc" to "Files from your PC", "toPc" to "Files sent to your PC", "phone" to "Photos and files from phones", "shots" to "Screenshots", "backups" to "Local backups")
                .map { (f, l) -> Ac(l, "stf:$f", v = { cc -> "…/" + cc.D("stDir.$f").s() }) } +
                listOf(Nt("Press OK on a folder to rename it."))
        }),
        Sec("Lock", "lock", sum = { c -> "Lock ${c.D("lockOn").s().lowercase()} · ${c.D("pinType").s()}" }, rows = { c ->
            listOf(
                Cy("D.lockOn", "Lock the TV", listOf("On start", "Off"), h = if (!c.hasPin()) "Set a PIN or password below first." else null),
                Cy("D.lockAfter", "Lock again after", listOf("Sleep", "15 min idle", "1 h idle", "Never")),
                Ac("Unlock with", "pintype", "Opens a choice of PIN or password. Nothing changes until you pick one and set it.", { cc -> cc.D("pinType").s() }),
                Ac(if (c.hasPin()) "Change ${c.pwName()}" else "Set a ${c.pwName()}", "pin"),
                Tg("D.autoWipe", "Erase FluidTV data after 10 wrong tries", h = "Protects you if someone keeps guessing. Your server backup is not touched."),
                Ac("Try the lock screen", "lock"))
        }),
        Sec("Decoy mode", "eye", sum = { c -> if (c.D("decoy").b()) "On" else "Off" }, rows = { c ->
            listOf(Tg("D.decoy", "Decoy mode", h = "A second PIN opens a plain, ordinary-looking home screen with only the apps you choose. Nothing in it shows that it is a decoy.",
                set = { cc, v -> if (v && !cc.hasPin()) cc.toast("Set your own ${cc.pwName()} first, in Lock") else { cc.set("D.decoy", if (v) 1 else 0); if (!v) { cc.set("D.startDecoy", 0); cc.set("D.panic", 0) } else if (cc.D("decoyHash").s().isEmpty()) cc.setDecoySecretFlow() } })) +
                (if (c.D("decoy").b()) listOf(
                    Ac("Decoy ${c.pwName()}", "dpin", "Same kind as your real one (PIN or password), different from it, and no longer than it. Use the same length so the dots look identical to anyone watching.", { cc -> "•".repeat(cc.D("decoyLen").i(0)) }),
                    Tg("D.startDecoy", "Always start in decoy mode", h = "The TV opens the decoy home every time, even without a PIN. Get back with Settings › Switch profile and your real PIN."),
                ) + (if (c.D("startDecoy").b()) listOf(Nt("While this is on, start-up skips the profile picker, the lock screen, your default profile and your auto-start app. They all work again as soon as you unlock with your real ${c.pwName()}.")) else emptyList()) + listOf(
                    Tg("D.panic", "Panic shortcut", h = "Hold Back for 3 seconds anywhere in FluidTV to jump to the decoy home. Off by default so it never happens by accident."),
                    Hd("Make it look real"),
                    Ac("Decoy apps", "decoyapps", "Pick everyday apps so it looks like a normal TV.", { cc -> "${cc.ZS["cats"].let { (it as? JsonArray)?.firstOrNull()?.obj()?.get("it").strs().size }} apps" }),
                    Ac("Copy my home style", "decoycopy", "Gives the decoy home your look and layout mode: tiles, effects, background, progress bars and screensaver. Apps stay different, and only widgets that cannot show anything personal come along."),
                    Ac("Customize the decoy home", "decoyedit", "Opens the decoy home with every setting available, just like your own home. Back brings you here."),
                    Ac("Preview the decoy home", "decoy", "Shows it as others would see it. Back brings you here."),
                ) else emptyList())
        }),
        Sec("Privacy", "eye", sum = { c -> "${listOf("incog", "noShots", "ads").count { c.bool(it) }} protections on" }, rows = { _ ->
            listOf(
                Ac("Privacy report", "report", "FluidTV's own connections today, and what web apps blocked."),
                Tg("incog", "Private browsing in web apps"), Tg("clearExit", "Clear web app data when you leave"), Tg("ads", "Block ads and trackers in web apps"),
                Tg("noShots", "Block screenshots and casting of FluidTV", set = { c, v -> c.set("noShots", if (v) 1 else 0); (c.activity as? io.github.lin8x.fluidtv.MainActivity)?.applyWindowFlags() }),
                Tg("blurRecents", "Hide FluidTV in recent apps", set = { c, v -> c.set("blurRecents", if (v) 1 else 0); (c.activity as? io.github.lin8x.fluidtv.MainActivity)?.applyWindowFlags() }),
                Tg("hideNotif", "Hide message text in notifications"),
                Ac("Random device address on networks", "wifiset", "Android picks a random address for each Wi-Fi network by itself. Check or change it in the Wi-Fi network's settings.", { _ -> "Android Wi-Fi" }, adv = true),
                Cy("D.crash", "Crash reports", listOf("Off", "To my FluidTV server", "Save to Files"),
                    h = "Only used if FluidTV crashes. A short error log (which screen, the error and the app version, never your apps, names, photos or addresses) goes to your own FluidTV server, or into your FluidTV folder for you to share. Off by default."),
                Hd("FluidTV itself"),
                Ac("FluidTV's own connections", "ownconn", "Every place FluidTV itself talks to, why, and how often. Nothing is hidden."),
                Tg("D.offline", "Offline mode", h = "FluidTV makes no internet connections of its own: no weather, no update checks. Your server on your home network still works, and your apps work normally."),
                Cy("D.wxSrc", "Weather from", listOf("Open-Meteo", "My FluidTV server", "Off"), h = "Open-Meteo is open data with no account or key. Only your city is sent, never your exact location.",
                    set = { c, v -> c.set("D.wxSrc", v); io.github.lin8x.fluidtv.FluidApp.app.live.refreshWeather(true) }),
                Ac("Weather location", "wxloc", v = { c -> c.D("loc").s().ifEmpty { "Not set" } }, whenF = { c -> c.D("wxSrc").s() != "Off" }),
                Cy("D.webDays", "Forget recently used apps after", listOf("1 day", "7 days", "30 days", "Never"), h = "Clears Continue and app history on this TV after this long."),
                Ac("Export my data", "export", "Saves everything FluidTV keeps about you as one readable file in your FluidTV folder."),
                Hd("More"), Ac("Hidden apps", "apps-hidden"), Ac("Wipe this TV's FluidTV data", "wipe", danger = true))
        }),
        Sec("Network", "updown", sum = { c -> "Secure connection: " + secName(c) }, rows = { _ ->
            val sec: (Ctl) -> Boolean = { c -> c.D("sec").b() }
            val tor: (Ctl) -> Boolean = { c -> sec(c) && c.D("via").s() == "Tor" }
            val vpn: (Ctl) -> Boolean = { c -> sec(c) && c.D("via").s() == "My VPN" }
            listOf(
                Ac("Open network monitor", "network", "Live traffic, data used per app, devices on your network and network settings."),
                Tg("D.sec", "Secure connection", h = "Tor: FluidTV's own traffic, FluidTV Browser and web apps go through Orbot. My VPN: the whole TV goes through your WireGuard tunnel or VPN app.",
                    set = { c, v -> c.setSecure(v) }),
                Cy("D.via", "Goes through", listOf("Tor", "My VPN"), whenF = sec, set = { c, v -> c.set("D.via", v); c.setSecure(true) },
                    h = "Tor runs in Orbot, the Tor app from the Guardian Project. It hides where you are but is slower. My VPN uses your own VPN, set up below."),
                Ac("Orbot", "orbot", "Bridges (obfs4, Snowflake) are set up in Orbot. For every app on the TV, turn on Orbot's VPN mode.",
                    { c -> if (!io.github.lin8x.fluidtv.feature.Tor.installed(c.ctx)) "Not installed" else io.github.lin8x.fluidtv.feature.Tor.status }, whenF = tor),
                Cy("D.vpnSetup", "My VPN setup", listOf("VPN app", "WireGuard file", "Manual"), whenF = vpn,
                    h = "VPN app: use an installed app like WireGuard, Mullvad or Proton. WireGuard file: import a .conf from your FluidTV folder. Manual: type the server details."),
                Ac("VPN app", "vpnapp", v = { c -> c.D("vpnApp").s().ifEmpty { "Choose" } }, whenF = { c -> vpn(c) && c.D("vpnSetup").s() == "VPN app" }),
                Ac("Import WireGuard file", "vpnfile", "Pick a .conf file from your FluidTV folder, or send it from your phone.", { c -> if (c.D("wgConf").s().isEmpty()) "None" else "Imported" }, { c -> vpn(c) && c.D("vpnSetup").s() == "WireGuard file" }),
                Ac("Server", "vm:srv", v = { c -> c.D("vm.srv").s().ifEmpty { "Not set" } }, whenF = { c -> vpn(c) && c.D("vpnSetup").s() == "Manual" }),
                Ac("Port", "vm:port", v = { c -> c.D("vm.port").s() }, whenF = { c -> vpn(c) && c.D("vpnSetup").s() == "Manual" }),
                Ac("Server public key", "vm:key", v = { c -> if (c.D("vm.key").s().isEmpty()) "Not set" else "Set" }, whenF = { c -> vpn(c) && c.D("vpnSetup").s() == "Manual" }),
                Ac("Your private key and address", "vm:priv", v = { c -> if (c.D("vm.priv").s().isEmpty()) "Not set" else "Set" }, whenF = { c -> vpn(c) && c.D("vpnSetup").s() == "Manual" }),
                Ac("DNS", "vm:dns", v = { c -> c.D("vm.dns").s() }, whenF = { c -> vpn(c) && c.D("vpnSetup").s() == "Manual" }),
                Tg("D.killsw", "Kill switch", whenF = sec, h = "If the secure connection drops, FluidTV's own traffic stops instead of using the normal connection. For the whole TV, also turn on \"Block connections without VPN\" in Android's VPN settings."),
                Ac("Private DNS", "privdns", "Android's Private DNS covers every app on the TV, FluidTV Browser included. For privacy try dns.quad9.net; for ad blocking, dns.adguard-dns.com.", { c -> privateDns(c) }),
                Ac("Open Android settings", "andset", "Opens Android's own Settings app for things FluidTV does not cover, like Wi-Fi passwords, Bluetooth pairing, display and sound. Home brings you back."))
        }),
        Sec("Encryption", "shield", sum = { _ -> "At rest and in backups" }, rows = { _ ->
            listOf(
                Ac("Encrypted at rest on this TV", "atrest", "FluidTV's settings and secrets on this TV are always encrypted with AES-256-GCM, with the key kept in the Android Keystore. PINs are stored only as salted hashes.", { _ -> "Always on" }),
                Tg("D.pinKey", "Protect backups with my PIN", h = "Turns on by itself when you set a PIN. Mixes your PIN into the backup key (PBKDF2), so a backup file cannot be opened without your PIN or your recovery key."),
                Cy("D.encMode", "Backups and sync", listOf("Off", "Standard", "Strong"), set = { c, v -> c.set("D.encMode", v); c.set("D.enc", if (v == "Off") 0 else 1); if (c.hasPin()) c.toast("Set your ${c.pwName()} again so backups can also open with it") },
                    h = "Standard: AES-256-GCM with a key only your TVs have. Strong: AES-256-GCM-SIV with a new key per file, Argon2id for your PIN, and post-quantum (X25519 + ML-KEM-768) keys when a TV joins; slower on small boxes. Off: backups and sync are only compressed, so your server and backup places can read them. Older backups keep opening whatever you pick."),
                Ac("Show recovery key", "recov", "Shown after your PIN. Keep it somewhere safe: it unlocks your backups if you forget the PIN."))
        }),
        Sec("Performance", "pulse", sum = { c -> "Lite mode ${c.str("lite").lowercase()}" }, rows = { _ ->
            listOf(Ac("System monitor", "monitor"),
                Cy("lite", "Lite mode", listOf("Auto", "On", "Off"), h = "Auto turns it on with about 1 GB of RAM or less: no blur, no animated backgrounds or reflections, shorter animations, smaller artwork."),
                Cy("img", "Artwork quality", listOf("High", "Balanced", "Low"), adv = true))
        }),
        Sec("Home button", "power", sum = { c -> c.D("home").s() }, rows = { c ->
            listOf(
                Cy("D.home", "Method", listOf("Both", "Accessibility", "ADB"), h = "Accessibility needs no computer but Google TV updates can break it. ADB turns the stock launcher off once from a computer and always works."),
                Ac("Set FluidTV as the default launcher", "setdef", "Makes FluidTV the home screen Android opens. On Android TV you pick it once; on Google TV (like the onn box) Android hides that choice, so FluidTV uses the method above.",
                    { cc -> if (cc.isDefaultHome()) "Done" else "Not yet" }),
                Ac("Status", "homestatus", v = { cc -> cc.homeStatus(long = false) }),
                if (c.D("homePaused").b()) Ac("Take the Home button back", "homeback", "FluidTV opens on Home again.")
                else Ac("Return to the TV's own home", "homeesc", "If something goes wrong: FluidTV lets go of the Home button and opens the TV's own home screen. Holding Home for 5 seconds does the same from anywhere."))
        }),
        Sec("Permissions", "key", sum = { c -> "${PERMS.count { Perms.granted(c.ctx, it.first) }} of ${PERMS.size} allowed" }, rows = { _ ->
            listOf(Nt("Android asks you once for each of these. FluidTV only uses a permission for the features listed under it.")) +
                PERMS.map { (k, l, why) -> Ac(l, "perm:$k", why, { c -> if (Perms.granted(c.ctx, k)) "Allowed" else "Not allowed" }) } +
                listOf(Ac("Allow everything", "permall", "Goes through each one with Android's own screens, then comes back here."))
        }),
        Sec("Screenshots and recording", "rec", sum = { c -> if (c.recOn) "Recording…" else "Saved to Files › " + c.D("stDir.shots").s() }, rows = { c ->
            listOf(
                Nt("Uses Android's own screen capture. Android asks you to allow it each time a recording starts. Protected video (Netflix, Disney+ and other paid streams) records as a black screen: that is Android protecting it, not a bug."),
                Ac("Take a screenshot", "shot", "Saves the screen to Files › ${c.D("stDir.shots").s()}."),
                Ac(if (c.recOn) "Stop recording" else "Start recording", "rec"),
                Hd("Options"),
                Cy("D.recQ", "Recording quality", listOf("720p", "1080p", "4K"), h = "720p is smoothest on 1 GB boxes. 4K needs a lot of space: about 1 GB every 5 minutes."),
                Cy("D.recAudio", "Record sound", listOf("Off", "TV sound"), h = "Android 10 and newer. Some apps do not allow their sound to be recorded."),
                Tg("D.recCount", "Count down 3 seconds first"),
                Cy("D.recShort", "Shortcut", listOf("Off", "Hold Menu for 2 seconds", "Quick panel only"), h = "Hold Menu works inside any app because it uses the Accessibility permission FluidTV already has for the Home button."),
                Ac("Open the folder", "shotsdir"),
            ) + (if (c.bool("noShots")) listOf(Nt("FluidTV's own screens are left out of captures while Block screenshots and casting of FluidTV is on (Privacy). Other apps record normally.")) else emptyList())
        }),
        Sec("Backup and server", "layers", sum = { c -> val b = (c.D("bks") as? JsonArray).orEmpty().map { it.obj() }; "${b.count { it["on"].b() }} of ${b.size} places on" }, rows = { c ->
            val bks = (c.D("bks") as? JsonArray).orEmpty().map { it.obj() }
            val on = bks.count { it["on"].b() }; val bad = bks.count { it["on"].b() && it["st"].s() == "fail" }
            listOf(
                Nt("Every backup is one small .fluidbak file: compressed with zstd, then end-to-end encrypted (AES-256-GCM) before it leaves the TV. It goes to every place that is on."),
                Ac("Your FluidTV server", "srvset", "The Docker companion server on your network: backups, sync between TVs and sharing files with your PC.", { cc -> cc.D("server.url").s().ifEmpty { "Not connected" } }),
                Ac("Backup places", "bkplaces", "Your FluidTV server, NAS, cloud, USB and more. Add as many as you like, turn each on or off.", { _ -> "$on on" + if (bad > 0) " · $bad failing" else "" }),
                Ac("Add a backup place", "bkadd"),
                Hd("Schedule and file"),
                Cy("D.bkComp", "Compression", listOf("Maximum", "Balanced", "Fast"), h = "Maximum makes the smallest file and takes a few extra seconds."),
                Cy("D.backup", "How often", io.github.lin8x.fluidtv.data.BackupRules.CHOICES, h = "Skips a backup if nothing changed."),
                Cy("D.bkKeep", "Keep", listOf("Last 5", "Last 30", "Forever")),
                Ac("Back up now", "bknow", if (on == 1) "Sends one backup to the place that is on." else "Sends one backup to all $on places that are on.", { cc -> cc.D("bkLast").l().let { if (it > 0) ago(it) else "Never" } }),
                Ac("Save a backup file to Files", "bkfile"),
                Ac("Restore from a file…", "bkrestore"),
                Ac("Restore an earlier version", "bkver"))
        }),
        Sec("Linked devices", "remote", sum = { c -> "${LinkUi.count(c)} connected" }, rows = { _ ->
            listOf(
                Nt("Your server, phone and PCs stay connected by themselves. Each one has its own key, and you can remove any of them at any time."),
                Ac("See linked devices", "devlist", v = { c -> "${LinkUi.count(c)} connected" }),
                Ac("Link a device", "devlink"))
        }),
        Sec("FluidTV server", "layers", sum = { c -> c.D("server.url").s().let { if (it.isEmpty()) "Not set up" else "Linked · " + it.substringAfter("://") } }, rows = { _ ->
            listOf(
                Nt("The server keeps your backups, keeps your TVs in sync, and keeps your phone and PC linked even when the TV is off. It's optional, and it only ever stores encrypted data."),
                Ac("How to run it", "srvhow", "Docker, Linux, macOS or Windows. Port 8686."),
                Ac("Link a server", "devlink"))
        }),
        Sec("Gaming PC", "pad", sum = { c -> c.D("pc.name").s().ifEmpty { if (c.D("pc.mac").s().isEmpty()) "Not set up" else "Your PC" } }, rows = { _ ->
            listOf(
                Nt("Play your PC games on the TV with Steam Link, or Moonlight if your PC runs Sunshine. FluidTV can wake your PC first."),
                Ac("Set up Steam Link", "steam"),
                Tg("D.pcWake", "Wake my PC when I open Steam", h = "Wake-on-LAN. Turn it on in your PC's BIOS and its network card settings, and add the PC's address below."),
                Ac("PC's network address (for waking it)", "pcset", "Its name, IP address and MAC address (on Windows: ipconfig /all, \"Physical Address\"; Linux: ip link). Android doesn't let apps look the MAC up, so type it once. No FluidTV server needed.",
                    { cc -> cc.D("pc.mac").s().ifEmpty { "Not set" } }),
                Tg("D.steamTile", "Show a Steam tile on Home", set = { c, v -> c.set("D.steamTile", if (v) 1 else 0); steamTile(c, v) }),
                Ac("Optional: link your PC with the FluidTV server", "pclink", "Lets the TV see when your PC is awake. Not needed for Steam Link or waking it."),
                Ac("Use Moonlight instead", "moonlight"))
        }),
        Sec("This TV", "play", sum = { c -> tvIp().ifEmpty { "Not connected" } + if (c.D("adbLater").b() && !io.github.lin8x.fluidtv.feature.Perms.a11yOn(c.ctx)) " · ADB not set up yet" else "" }, rows = { _ ->
            listOf(
                Ac("Address", "tvaddr", v = { _ -> tvIp().ifEmpty { "Not connected" } }),
                Ac("ADB from your PC", "adbtv", "Lifts Android's Accessibility block and sets up the Home button from a computer.",
                    { c -> if (io.github.lin8x.fluidtv.feature.Perms.a11yOn(c.ctx)) "Set up" else if (c.D("adbLater").b()) "ADB not set up yet" else "" }),
                Ac("Phone page", "phonepage", v = { c -> io.github.lin8x.fluidtv.feature.Remote.base(c)?.substringAfter("://") ?: "Off" }))
        }),
        Sec("TVs and sync", "remote", sum = { c -> if (c.D("syncMode").s() == "Off") "Off" else "${tvs(c.tvCount())} · ${c.D("syncMode").s().lowercase()}" }, rows = { c ->
            listOf(
                Nt("All your TVs share one sync group. When you change something on one TV, the others get it within seconds through your server, or within a few minutes through a backup place. Everything is end-to-end encrypted with a key only your TVs have."),
                Ac("Your TVs", "tvs", "See each TV, when it last synced, and what it keeps for itself.", { cc -> tvs(cc.tvCount()) }),
                Ac("Add another TV", "tvadd", "Shows six words. Type them on the new TV during setup and it copies everything from here."),
                Ac("How sync works", "synchow"),
                Hd("What to sync"),
                Cy("D.syncMode", "Keep in sync", listOf("Everything", "Choose what", "Off"), h = "Everything: every TV looks and works the same. Choose what: pick below."),
                Cy("D.syncEvery", "How often to sync", io.github.lin8x.fluidtv.data.SyncRules.CHOICES, whenF = { cc -> cc.D("syncMode").s() != "Off" },
                    h = "Live uses one open connection to your server, so changes show up in about a second without using the network the rest of the time. Without a server, the fastest is every minute."),
            ) + c.D("syncWhat").obj().keys.map { k -> Tg("D.syncWhat.$k", k, whenF = { cc -> cc.D("syncMode").s() == "Choose what" }) } + listOf(
                Tg("D.syncLocal", "Each TV keeps its own network, display and sound", whenF = { cc -> cc.D("syncMode").s() != "Off" },
                    h = "Never synced: Wi-Fi and VPN, Home button method, storage folders and this TV's name. You can mark more on each TV."),
                Hd("When two TVs change the same thing"),
                Cy("D.syncConf", "Pick", listOf("Newest change wins", "This TV wins"), h = "Changes to different things always merge. This only matters when two TVs change the same thing before they sync. The other version stays in Sync history, so you can undo it."),
                Hd("How changes travel"),
                Cy("D.syncVia", "Sync through", listOf("Server, then backup places", "Server only", "Backup places only"), h = "Your server passes changes on in about a second. A backup place such as a NAS works too: each TV checks it every 2 minutes."),
                Ac("Sync history", "synchist"), Ac("Sync now", "syncnow"))
        }),
        Sec("Browser", "globe", sum = { c -> if (c.D("br.on").b()) "FluidTV Browser · " + c.D("br.engine").s() else "Off · links open in " + c.D("br.open").s() }, rows = { c ->
            listOf(
                Tg("D.br.on", "FluidTV Browser", h = "A fast browser made for the remote, with no ads. Turn it off to hide it everywhere."),
                Cy("D.br.open", "Open web links with", listOf("FluidTV Browser", "Chrome", "Firefox", "TV Bro", "Ask every time"), h = "Pick any browser app you have installed. Web apps and links from your phone open here."),
            ) + (if (c.D("br.on").b()) listOf(
                Cy("D.br.engine", "Search with", listOf("DuckDuckGo", "Startpage", "Brave Search", "Google")),
                Tg("D.br.ads", "Block ads, trackers and pop-ups"),
                Cy("D.br.nav", "Start in", listOf("Links", "Pointer"), h = "Links: the arrows jump between links, buttons and text boxes. Pointer: they move a cursor like a mouse. Hold OK or press ⏯ to switch any time."),
                Tg("D.br.reader", "Offer reader view on articles"),
                Tg("D.br.priv", "Private by default", h = "Forgets history, cookies and logins when you close it."),
                Sl("D.br.zoom", "Text size", 75, 200, 25, "%"),
                Ac("Open FluidTV Browser", "browser")) else emptyList())
        }),
        Sec("Reset", "undo", sum = { _ -> "Settings, layout or everything" }, rows = { _ ->
            listOf(
                Ac("Reset my settings", "rs_me", "Puts this profile's look, effects, background, progress bars and behaviour back to how they started. Your apps, categories, favourites and widgets stay. Press Back within 5 seconds to undo."),
                Ac("Reset my home layout", "rs_lay", "Puts categories, favourites, app icons, hidden apps, widgets and the auto-start app back to the start. Your look stays. Undo with Back within 5 seconds."),
                Ac("Reset settings for every profile", "rs_all", "Resets settings and layout for every profile, including guest, kids and the decoy home. TV-wide options like your PIN, network and backups stay."),
                Ac("Erase everything and start over", "rs_wipe", "Asks for your PIN, then erases all FluidTV data on this TV: profiles, PIN, settings, layout and keys. First-time setup runs again. Your encrypted server backup stays, so you can restore it.", danger = true))
        }),
        Sec("About and updates", "info", sum = { _ -> io.github.lin8x.fluidtv.BuildConfig.VERSION_NAME }, rows = { _ ->
            listOf(
                Ac("Open About and updates", "about"),
                Cy("D.channel", "Update channel", listOf("Stable", "Beta")),
                Tg("D.autoUpd", "Check for updates automatically", h = "Checks once a day. Android always asks before an update installs, and the download is checked against the release's SHA-256."),
                Cy("D.updSrc", "Get updates from", listOf("GitHub releases", "F-Droid", "My FluidTV server"),
                    h = "F-Droid updates through the F-Droid app. My FluidTV server downloads updates for you, so the TV never contacts the internet for them."),
                Tg("D.updTor", "Check for updates through Tor", h = "Uses Orbot. Hides that this TV runs FluidTV from your internet provider."),
                Ac("Source code", "srcqr"),
                Ac("See the welcome tour again", "tour", "The same steps as the first start. Choices you make in it change your settings, and you can skip out any time."))
        }),
    )

    val PERM_KEYS = PERMS.map { it.first }
}

private fun tvs(n: Int) = if (n == 1) "1 TV" else "$n TVs"
