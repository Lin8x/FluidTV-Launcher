package io.github.lin8x.fluidtv.data

import kotlinx.serialization.json.JsonObject

/* Constants and defaults, ported from design/mockup/src/consts.js, v6b.js and v6k.js. */

data class Accent(val name: String, val dark: Long, val light: Long)

val ACCENTS = listOf(
    Accent("Glacier", 0xFF5EF1FF, 0xFF0089A8), Accent("Ember", 0xFFFF7A45, 0xFFD24A12),
    Accent("Violet", 0xFFA98BFF, 0xFF6A43E0), Accent("Lime", 0xFFB6F25A, 0xFF4F8A00),
    Accent("Rose", 0xFFFF6B9D, 0xFFC22D62), Accent("Gold", 0xFFFFD166, 0xFFA87A00),
)
const val ACC_MATCH = 6
val ACCENT_NAMES = ACCENTS.map { it.name }

/** Tile sizes in mockup pixels (1280x720 canvas). */
val DIM = mapOf(
    "Wide" to mapOf("S" to (150 to 84), "M" to (180 to 101), "L" to (220 to 124), "XL" to (264 to 148)),
    "Square" to mapOf("S" to (100 to 100), "M" to (126 to 126), "L" to (152 to 152), "XL" to (184 to 184)),
    "Poster" to mapOf("S" to (88 to 132), "M" to (106 to 159), "L" to (128 to 192), "XL" to (150 to 225)),
)

val SWATCHES = listOf(
    0xFF16245E to 0xFF3F6CFF, 0xFF5A1238 to 0xFFE0467C, 0xFF0F4A3C to 0xFF25C08F, 0xFF5A3A0F to 0xFFE09A2B,
    0xFF3B1658 to 0xFFA160E8, 0xFF0D3A5C to 0xFF2FA6E8, 0xFF5C0F0F to 0xFFFF4B3E, 0xFF1B1E26 to 0xFF4B5263,
)

/** Gradient stops for wallpapers: angle in degrees, then colour stops. */
data class Grad(val angle: Float, val stops: List<Pair<Float, Long>>)
val GRADS = linkedMapOf(
    "Aurora" to Grad(135f, listOf(0f to 0xFF0B1D3A, .45f to 0xFF1D6F6A, 1f to 0xFF6A3FA0)),
    "Sunset" to Grad(160f, listOf(0f to 0xFF2B1640, .6f to 0xFFC0607A, 1f to 0xFFF2A65A)),
    "Ocean" to Grad(160f, listOf(0f to 0xFF031B34, .55f to 0xFF0A4F7A, 1f to 0xFF19A3B8)),
    "Forest" to Grad(160f, listOf(0f to 0xFF0B1F17, .55f to 0xFF1F5A3A, 1f to 0xFF7AA35A)),
    "Ember" to Grad(160f, listOf(0f to 0xFF1A0B0B, .55f to 0xFF6A1D1D, 1f to 0xFFD2611C)),
    "Candy" to Grad(135f, listOf(0f to 0xFFFF9A9E, .5f to 0xFFA18CD1, 1f to 0xFF5EE7DF)),
    "Mono" to Grad(160f, listOf(0f to 0xFF0D0F13, 1f to 0xFF2B2F38)),
)
val COLS = linkedMapOf(
    "Midnight" to 0xFF0B1020, "Graphite" to 0xFF1C1F26, "Navy" to 0xFF13234A, "Plum" to 0xFF2B1640,
    "Forest" to 0xFF0F2A22, "Wine" to 0xFF3A1020, "Teal" to 0xFF0B3A3F, "Sand" to 0xFFE9E2D4,
    "Cloud" to 0xFFF3F4F6, "Accent" to 0L,
)
val PATS = listOf("Dots", "Grid", "Waves", "Diagonal", "Checks")
val BGT = listOf("Ambient", "Colour", "Gradient", "Photo", "Your image")
val BGFX = listOf("None", "Starfield", "Mesh", "Pattern", "Bokeh", "Aurora", "Snow", "Rain", "Grid")
val BGAN = listOf("None", "Drift", "Breathe", "Twinkle", "Flow", "Fall")
val CORNER_DEF = mapOf("Rounded" to 18, "Squircle" to 22, "Cut" to 14, "Leaf" to 28)

/** Widget key to (title, glyph). Order is the default widget order. */
val WID = linkedMapOf(
    "profile" to ("Profile" to "user"), "bt" to ("Bluetooth" to "bt"), "clock" to ("Clock" to "sun"),
    "notif" to ("Notifications" to "bell"), "weather" to ("Weather" to "cloud"), "network" to ("Network" to "updown"),
    "playing" to ("Now playing" to "note"), "cal" to ("Calendar" to "cal"), "system" to ("System" to "pulse"),
    "pc" to ("Gaming PC" to "power"), "backup" to ("Backup" to "shield"), "photo" to ("Photo frame" to "image"),
    "vpn" to ("Secure connection" to "onion"),
)
/** Widgets the decoy home may show: nothing personal. */
val DSAFE = setOf("clock", "weather", "photo", "bt")

/** Preset: description, inspired by, values. */
data class Preset(val desc: String, val like: String, val v: JsonObject)

private fun pre(shape: String, radius: Int, corner: String, names: String, icon: String, fx: String,
                shadow: String, stroke: String, gloss: String, grain: Int = 0, reflect: Int = 0, rstr: Int = 40,
                duo: String = "Off", sat: Int = 100, bri: Int = 100): JsonObject {
    val e = jo("shadow" to shadow, "stroke" to stroke, "gloss" to gloss, "grain" to grain, "reflect" to reflect,
        "rstr" to rstr, "duo" to duo, "inner" to 0, "sat" to sat, "bri" to bri)
    val m = mutableMapOf<String, Any?>("shape" to shape, "size" to "L", "radius" to radius, "corner" to corner,
        "names" to names, "icon" to icon, "fx" to fx, "e" to e)
    return js(m) as JsonObject
}

val PRESETS: LinkedHashMap<String, Preset> = linkedMapOf(
    "Shelf" to Preset("Big wide tiles, a soft sheen and a deep floating shadow", "Apple TV",
        pre("Wide", 16, "Rounded", "Focused", "Original", "Lift", "Float", "None", "Sheen")),
    "Cards" to Preset("Compact cards, names always shown, a clean outline on focus", "Google TV",
        pre("Wide", 12, "Rounded", "Always", "Original", "Outline", "Soft", "None", "None")),
    "Channels" to Preset("A big grid of square channel tiles with a frame on focus", "Roku",
        pre("Square", 8, "Rounded", "Never", "Original", "Outline", "None", "Thin", "None")),
    "Flat" to Preset("Square, sharp and flat, pops forward on focus", "Xbox",
        pre("Square", 2, "Sharp", "Always", "Original", "Pop", "None", "None", "None")),
    "Orbit" to Preset("Soft squares that glow when chosen", "PlayStation",
        pre("Square", 22, "Rounded", "Never", "Original", "Glow", "Soft", "None", "Matte")),
    "Console" to Preset("Big rounded squares in one row, a bright frame on focus", "Nintendo Switch",
        pre("Square", 10, "Rounded", "Focused", "Original", "Outline", "None", "None", "None")),
    "Bubbles" to Preset("Round icons with gloss that bounce on focus", "",
        pre("Square", 60, "Circle", "Focused", "Original", "Pop", "Float", "None", "Gloss", sat = 110)),
    "Glass" to Preset("Frosted glass tiles with a thin edge", "",
        pre("Wide", 26, "Squircle", "Focused", "Glass", "Lift", "Float", "Thin", "Gloss")),
    "Neon" to Preset("Dark tiles, accent outlines and a glow", "",
        pre("Wide", 16, "Rounded", "Always", "Mono", "Glow", "Glow", "Accent", "None")),
    "Minimal" to Preset("Small monochrome pills, nothing extra", "",
        pre("Wide", 40, "Pill", "Focused", "Mono", "Underline", "None", "None", "None")),
    "Retro" to Preset("Cut corners, hard shadows, film grain", "",
        pre("Square", 14, "Cut", "Always", "Original", "Pop", "Hard", "Thick", "None", grain = 1, sat = 125)),
    "Paper" to Preset("Muted colours, long shadows, matte finish", "",
        pre("Wide", 10, "Leaf", "Always", "Original", "Lift", "Long", "None", "Matte", grain = 1, sat = 70, bri = 105)),
    "Duotone" to Preset("Every icon washed in your accent colour", "",
        pre("Wide", 18, "Rounded", "Focused", "Original", "Shine", "Soft", "None", "Sheen", duo = "Accent")),
    "Mirror" to Preset("Glossy tiles standing on a soft reflection", "",
        pre("Square", 22, "Squircle", "Focused", "Original", "Lift", "Float", "None", "Gloss", reflect = 1, rstr = 30)),
)
val PRESET_KEYS = listOf("shape", "size", "radius", "corner", "names", "icon", "fx")

/** A profile's settings with a look applied: tile keys and effects only. Widgets, rows and apps stay as they are. */
fun withPreset(s: JsonObject, p: JsonObject, name: String): JsonObject {
    var r = s
    PRESET_KEYS.forEach { k -> p[k]?.let { r = r.with(k, it) } }
    p["e"]?.let { r = r.with("e", it) }
    return r.with("preset", js(name))
}

fun bgDefault(type: String = "Ambient", fx: String = "None", anim: String = "Drift", vig: Int = 0) = jo(
    "type" to type, "col" to "Midnight", "grad" to "Aurora", "img" to null, "fx" to fx, "pat" to "Dots", "fxop" to 70,
    "anim" to anim, "speed" to "Slow", "blur" to 0, "dim" to 0, "sat" to 100, "vig" to vig, "grain" to 0, "tint" to 0)

/** Per-profile settings, the mockup's defS(). Lists of apps hold app ids (see Apps.kt). */
fun defS(): JsonObject = jo(
    "mode" to "Fluid", "theme" to "Dark", "acc" to 0, "tintBg" to 0, "hero" to "Large", "shape" to "Wide", "size" to "M",
    "radius" to 18, "corner" to "Rounded", "names" to "Focused", "icon" to "Original", "rowt" to 1,
    "bars" to "Continue row only",
    "ss" to jo("src" to "Photos slideshow", "b" to bgDefault("Gradient", "Starfield", "Twinkle", 1).with("grad", js("Ocean")),
        "motion" to "Slow zoom", "clock" to 1, "date" to 1, "weather" to 1, "playing" to 0, "text" to "",
        "pos" to "Bottom left", "font" to "Bold", "size" to 120, "col" to "White", "dim" to 20, "shift" to 1),
    "pb" to jo("style" to "Line", "pos" to "Inside bottom", "h" to 3, "col" to "Accent", "track" to 1, "pct" to 0),
    "cont" to 1, "pinRow" to 1, "peek" to 1, "preset" to "Custom", "adv" to 1,
    "e" to jo("shadow" to "Soft", "stroke" to "None", "gloss" to "None", "grain" to 0, "reflect" to 0, "rstr" to 40,
        "duo" to "Off", "inner" to 0, "sat" to 100, "bri" to 100),
    "bg" to bgDefault(),
    "accT" to jo("ring" to 1, "glow" to 0, "sel" to 1, "clock" to 0, "rowt" to 0, "bars" to 0),
    "wd" to jo("profile" to "Top bar", "bt" to "Top bar", "clock" to "Top bar", "notif" to "Top bar", "weather" to "Top bar",
        "network" to "Off", "playing" to "Off", "cal" to "Off", "system" to "Off", "pc" to "Off", "backup" to "Off",
        "photo" to "Off", "vpn" to "Top bar"),
    "wOrder" to listOf("profile", "bt", "weather", "network", "playing", "cal", "system", "pc", "backup", "photo", "notif", "clock", "vpn"),
    "wPos" to "After favourites", "wArea" to "Right", "h24" to 0, "unit" to "°F",
    "anim" to "Auto", "openAnim" to "Grow from tile", "fx" to "Lift", "parallax" to 1, "saver" to "10 min",
    "auto" to null, "skip" to 1, "hidden" to emptyList<String>(), "ov" to emptyMap<String, Any>(),
    "pins" to emptyList<String>(), "bgKeep" to emptyList<String>(),
    "dnd" to 0, "pops" to 1, "nPhone" to 1, "nApps" to 1, "nSys" to 1, "hideNotif" to 0, "incog" to 1, "clearExit" to 0,
    "ads" to 1, "noShots" to 1, "blurRecents" to 1, "netAsk" to 1, "lite" to "Auto", "img" to "Balanced",
    "cats" to emptyList<Any>(), "known" to emptyList<String>(), "seeded" to 0,
)

/** Keys that make up the home layout (reset separately from the look). */
val LAYOUT_K = listOf("cats", "pins", "ov", "hidden", "wd", "wOrder", "auto")

const val STORAGE_ROOT_DEFAULT = "Download/FluidTV"

/** Device-wide state, the mockup's D object without its sample data. */
fun defD(): JsonObject = jo(
    "bks" to emptyList<Any>(), "updSrc" to "GitHub releases", "updTor" to 0, 
    "torApps" to 0, "torAppList" to emptyList<String>(),
    "btShow" to "Count and low battery", "pinType" to "PIN", "recAudio" to "TV sound", "recQ" to "1080p",
    "recShort" to "Hold Menu for 2 seconds", "recCount" to 1, "ob" to emptyMap<String, Int>(),
    "stRoot" to STORAGE_ROOT_DEFAULT, "stTree" to null,
    "stDir" to jo("fromPc" to "From PC", "toPc" to "To PC", "phone" to "From phone", "shots" to "Screenshots", "backups" to "Backups", "downloads" to "Downloads"),
    "webDays" to "7 days", "offline" to 0, "wxSrc" to "Open-Meteo", "loc" to "", "lat" to null, "lon" to null,
    "showPicker" to 1, "defProf" to "me",
    "pinHash" to "", "pinSalt" to "", "pinLen" to 0, "decoy" to 0, "decoyHash" to "", "decoyLen" to 0,
    "startDecoy" to 0, "panic" to 0, "lockOn" to "Off", "lockAfter" to "Sleep", "wrong" to 0,
    "guestHidden" to emptyList<String>(), "sec" to 0, "via" to "Tor", "vpnSetup" to "VPN app", "vpnApp" to "",
    "vm" to jo("proto" to "WireGuard", "srv" to "", "port" to "51820", "key" to "", "dns" to "1.1.1.1"),
    "wgConf" to "", "killsw" to 0, "dns" to "Private",
    "randMac" to 1, "netBlock" to emptyMap<String, Any>(),
    "enc" to 1, "encMode" to "Standard", "crash" to "Off", "atRest" to 1, "pinKey" to 1, "autoWipe" to 0,
    "syncEvery" to "Live (about 1 second)", "pcWake" to 1, "steamTile" to 0,
    "home" to "Both", "backup" to "Every change", "channel" to "Stable", "autoUpd" to 0,
    "bkComp" to "Maximum", "bkKeep" to "Last 30", "bkLast" to 0L,
    "br" to jo("on" to 1, "engine" to "DuckDuckGo", "ads" to 1, "nav" to "Links", "reader" to 1, "priv" to 0,
        "open" to "FluidTV Browser", "zoom" to 125, "home" to "", "bookmarks" to emptyList<Any>(), "reading" to emptyList<Any>()),
    "share" to "Auto-sync", "inbox" to 1,
    "ph" to jo("remote" to 1, "kb" to 1, "notif" to 1, "send" to 1, "clip" to 0, "wake" to 1, "find" to 1),
    "phones" to emptyList<Any>(),
    "server" to jo("url" to "", "token" to "", "name" to ""),
    "webapps" to emptyList<Any>(), "photos" to emptyList<Any>(),
    "syncMode" to "Everything", "syncConf" to "Newest change wins", "syncVia" to "Server, then backup places", "syncLocal" to 1,
    "syncWhat" to jo("Profiles, PINs and locks" to 1, "Apps, favourites and order" to 1, "Layout and look" to 1,
        "Widgets" to 1, "Wallpapers" to 1, "Continue watching" to 1, "Other settings" to 1),
    "tvName" to "", "tvOwn" to listOf("Network", "Display and sound"), "pc" to jo("name" to "", "mac" to "", "ip" to ""),
)

data class ProfileSeed(val id: String, val n: String, val c: Long, val kind: String, val hidden: Boolean, val lock: Boolean, val s: JsonObject)

fun defProfiles(): List<ProfileSeed> = listOf(
    ProfileSeed("me", "Me", 0xFF6A3CF5, "owner", false, true, defS()),
    ProfileSeed("kids", "Kids", 0xFFFF7A45, "kids", false, false, defS().with("acc", js(1))),
    ProfileSeed("guest", "Guest", 0xFF5C667C, "guest", false, false, defS()),
    ProfileSeed("decoy", "Home", 0xFF3A4F7A, "decoy", true, false, decoyS()),
)

private fun decoyS(): JsonObject {
    var s = defS()
    val wdOff = WID.keys.associateWith { if (it == "bt" || it == "clock") "Top bar" else "Off" }
    s = JsonObject(s + mapOf(
        "preset" to js("Cards"), "names" to js("Always"), "fx" to js("Outline"),
        "bg" to bgDefault("Colour", anim = "None").with("col", js("Graphite")).with("grad", js("Mono")),
        "wd" to js(wdOff), "cont" to js(0), "pinRow" to js(0), "hero" to js("Off"),
    ))
    return s
}

/** Android permissions FluidTV asks for: key, label, why. */
val PERMS = listOf(
    Triple("home", "Accessibility", "Makes the Home button open FluidTV, and the Hold Menu shortcut for screenshots."),
    Triple("usage", "Usage access", "Continue row, recently used apps and data used per app."),
    Triple("notif", "Notification access", "Shows your apps' notifications on the home screen."),
    Triple("overlay", "Display over other apps", "Notification pop-ups and the panic shortcut while another app is open."),
    Triple("files", "Photos, videos and files", "The Files app, photo frame and your own wallpapers."),
    Triple("bt", "Nearby devices", "Bluetooth devices and their battery in the Bluetooth widget."),
    Triple("install", "Install unknown apps", "Installs FluidTV updates and .apk files you open in Files. Android still asks every time."),
    Triple("vpn", "VPN", "For \"My VPN\": your own WireGuard tunnel. Skip it if you don't use one."),
)
val PERM_ICON = mapOf("home" to "power", "usage" to "pulse", "notif" to "bell", "overlay" to "layers", "files" to "folder",
    "bt" to "bt", "install" to "android", "vpn" to "shield")
val PERM_NO = mapOf(
    "home" to "The Home button keeps opening Google TV, not FluidTV.", "usage" to "No Continue row, and no data used per app.",
    "notif" to "Notifications from your apps do not show on FluidTV.", "overlay" to "No pop-ups while another app is open, and no panic shortcut.",
    "files" to "The Files app and photo widgets cannot open your files.", "bt" to "The Bluetooth widget cannot show devices or battery.",
    "install" to "Updates need you to download them yourself.", "vpn" to "Secure connection stays off.",
)

/** Backup place kinds and their default ports (null = not a network place). */
val PORTS = linkedMapOf<String, Int?>(
    "Fluid server" to 8686, "Folder on this TV" to null, "SFTP" to 22, "WebDAV" to 443,
    "SMB (Windows share)" to 445, "S3-compatible" to 443, "Nextcloud" to 443, "USB drive" to null,
    "FTPS" to 21, "FTP" to 21, "Google Drive" to null,
)
val BK_GLYPH = mapOf("Fluid server" to "shield", "SFTP" to "key", "WebDAV" to "globe", "SMB (Windows share)" to "grid",
    "S3-compatible" to "cloud", "Nextcloud" to "globe", "USB drive" to "box", "Folder on this TV" to "folder",
    "FTP" to "updown", "FTPS" to "updown", "Google Drive" to "cloud")
