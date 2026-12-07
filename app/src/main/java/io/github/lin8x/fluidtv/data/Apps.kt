package io.github.lin8x.fluidtv.data

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max

/**
 * One thing that can sit on a tile. Ids:
 *  a:pkg/cls   an installed Android app (TV or phone launcher activity)
 *  sys:name    a FluidTV screen (Files, All apps, Settings, ...)
 *  w:n         a web app the user added
 *  p:n         a photo the user placed in a category
 */
data class Item(
    val id: String, val name: String, val kind: String, val desc: String, val src: String,
    val pkg: String? = null, val cls: String? = null, val url: String? = null, val uri: String? = null,
    val go: String? = null, val glyph: String = "box", val c1: Long = 0xFF262B36, val c2: Long = 0xFF5C667C,
    val game: Boolean = false, val installed: Long = 0, val system: Boolean = false,
)

val SYS_ITEMS = listOf(
    Item("sys:files", "Files", "FluidTV", "Your FluidTV folder: files from your PC and phones. Open, move, copy, rename and delete.", "sys", go = "shared", glyph = "folder", c1 = 0xFF1A3346, c2 = 0xFF3F87B8),
    Item("sys:apps", "All apps", "FluidTV", "Everything installed, every game and every web app.", "sys", go = "apps", glyph = "grid"),
    Item("sys:settings", "Settings", "FluidTV", "Look, tiles, effects, background, privacy and more.", "sys", go = "settings", glyph = "gear"),
    Item("sys:cats", "Customize", "FluidTV", "Add, rename, reorder and hide categories and what is in them.", "sys", go = "cats", glyph = "brush", c1 = 0xFF3A2346, c2 = 0xFFB05AD6),
    Item("sys:monitor", "System monitor", "FluidTV", "What is running, memory, storage, network and temperature.", "sys", go = "monitor", glyph = "pulse", c1 = 0xFF173A2A, c2 = 0xFF2FBF71),
    Item("sys:phone", "Phone", "FluidTV", "Pair your phone as a remote and keyboard, and send things to the TV.", "sys", go = "phone", glyph = "phone", c1 = 0xFF14324A, c2 = 0xFF2F8FD8),
    Item("sys:browser", "FluidTV Browser", "FluidTV", "Fast, ad-free web browser made for the remote. Turn it off or swap it for any browser in Settings.", "sys", go = "browser", glyph = "globe", c1 = 0xFF0B2A4A, c2 = 0xFF2F9BE0),
)

class AppRepo(private val ctx: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pm: PackageManager = ctx.packageManager
    private val _items = MutableStateFlow<Map<String, Item>>(SYS_ITEMS.associateBy { it.id })
    val items: StateFlow<Map<String, Item>> = _items
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded
    private var extras: List<Item> = emptyList()

    /** Colours sampled from each app's icon, filled in lazily as icons load. */
    val colors = mutableStateMapOf<String, Pair<Long, Long>>()

    init {
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED); addAction(Intent.ACTION_PACKAGE_REPLACED); addDataScheme("package")
        }
        val r = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) = reload() }
        if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(r, f, Context.RECEIVER_EXPORTED) else ctx.registerReceiver(r, f)
        reload()
    }

    fun setExtras(list: List<Item>) { extras = list; publish(_items.value.values.filter { it.src == "android" }) }

    fun reload() { scope.launch { val apps = queryApps(); publish(apps); _loaded.value = true; precomputeColors(apps) } }

    private val colorFile = java.io.File(ctx.filesDir, "app-colors.txt")

    /**
     * Each app's colours, worked out once in the background from its banner or icon and kept on disk,
     * so moving focus never samples an image. Lines: "id c1 c2".
     */
    private suspend fun precomputeColors(apps: List<Item>) {
        if (colors.isEmpty()) runCatching {
            val saved = colorFile.readLines().mapNotNull { l -> l.split(' ').takeIf { it.size == 3 }?.let { (id, a, b) -> id to (a.toLong() to b.toLong()) } }.toMap()
            kotlinx.coroutines.withContext(Dispatchers.Main) { colors.putAll(saved.filterKeys { k -> apps.any { it.id == k } }) }
        }
        val todo = apps.filter { it.pkg != null && it.id !in colors }
        if (todo.isEmpty()) return
        val found = HashMap<String, Pair<Long, Long>>()
        todo.forEach { it ->
            val d = runCatching { pm.getActivityBanner(ComponentName(it.pkg!!, it.cls!!)) ?: pm.getApplicationBanner(it.pkg) }.getOrNull()
                ?: runCatching { pm.getActivityIcon(ComponentName(it.pkg!!, it.cls!!)) }.getOrNull() ?: return@forEach
            runCatching { sample(render(d, 48, 48).asAndroidBitmap()) }.getOrNull()?.let { c -> found[it.id] = c }
        }
        kotlinx.coroutines.withContext(Dispatchers.Main) { colors.putAll(found) }
        runCatching { colorFile.writeText(colors.entries.joinToString("\n") { (k, v) -> "$k ${v.first} ${v.second}" }) }
    }

    private fun publish(apps: List<Item>) {
        _items.value = LinkedHashMap<String, Item>().apply {
            apps.forEach { put(it.id, it) }; SYS_ITEMS.forEach { put(it.id, it) }; extras.forEach { put(it.id, it) }
        }
    }

    private fun queryApps(): List<Item> {
        val own = ctx.packageName
        val seen = LinkedHashMap<String, Item>()
        fun add(cat: String, tvFirst: Boolean) {
            val ri = runCatching { pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(cat), 0) }.getOrDefault(emptyList())
            ri.forEach { r ->
                val a = r.activityInfo ?: return@forEach
                if (a.packageName == own) return@forEach
                // One tile per app: prefer the TV activity, skip the phone one if we already have it.
                if (!tvFirst && seen.values.any { it.pkg == a.packageName }) return@forEach
                val ai = a.applicationInfo
                val game = ai.category == ApplicationInfo.CATEGORY_GAME || (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0
                val installed = runCatching { pm.getPackageInfo(a.packageName, 0).firstInstallTime }.getOrDefault(0L)
                val id = "a:${a.packageName}/${a.name}"
                val (c1, c2) = hashColors(a.packageName)
                seen[id] = Item(id, r.loadLabel(pm).toString(), if (game) "Game" else "Android app",
                    if (tvFirst) "Opens the installed Android TV app." else "A phone app. It may not work well with a remote.",
                    "android", a.packageName, a.name, glyph = if (game) "pad" else "box", c1 = c1, c2 = c2, game = game,
                    installed = installed, system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0)
            }
        }
        add(Intent.CATEGORY_LEANBACK_LAUNCHER, true)
        add(Intent.CATEGORY_LAUNCHER, false)
        return seen.values.sortedBy { it.name.lowercase() }
    }

    fun launchIntent(it: Item): Intent? = if (it.pkg != null && it.cls != null)
        Intent(Intent.ACTION_MAIN).setComponent(ComponentName(it.pkg, it.cls)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    else null

    // ---------- usage ----------
    fun hasUsage(): Boolean {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        val m = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        else ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return m == AppOpsManager.MODE_ALLOWED
    }

    /** Packages by last use, newest first, within [days]. Empty without Usage access. */
    fun recentPackages(days: Int = 14): List<String> = usage(days).sortedByDescending { it.second }.map { it.first }
    fun mostUsedPackages(days: Int = 30): List<String> = usage(days, total = true).sortedByDescending { it.second }.map { it.first }

    private fun usage(days: Int, total: Boolean = false): List<Pair<String, Long>> {
        if (!hasUsage()) return emptyList()
        val um = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        val st = runCatching { um.queryUsageStats(UsageStatsManager.INTERVAL_BEST, now - days * 86_400_000L, now) }.getOrNull() ?: return emptyList()
        val m = HashMap<String, Long>()
        st.forEach { u ->
            if (u.packageName == ctx.packageName) return@forEach
            val v = if (total) u.totalTimeInForeground else u.lastTimeUsed
            if (v > 0) m[u.packageName] = if (total) (m[u.packageName] ?: 0) + v else max(m[u.packageName] ?: 0, v)
        }
        return m.toList()
    }

    // ---------- artwork ----------
    private val cache = object : LruCache<String, ImageBitmap>(
        (Runtime.getRuntime().maxMemory() / 1024 / 12).toInt().coerceIn(4 * 1024, 24 * 1024)) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 / 1024
    }

    fun clearArt() = cache.evictAll()

    /** TV banner if the app has one (wide 16:9), otherwise null. */
    fun banner(it: Item, w: Int): ImageBitmap? {
        if (it.pkg == null) return null
        val key = "b:${it.id}:$w"
        cache.get(key)?.let { b -> return b }
        val d = runCatching { pm.getActivityBanner(ComponentName(it.pkg, it.cls!!)) ?: pm.getApplicationBanner(it.pkg) }.getOrNull() ?: return null
        return render(d, w, w * 9 / 16).also { b -> cache.put(key, b) }
    }

    fun icon(it: Item, size: Int, pack: String? = null): ImageBitmap? {
        if (it.pkg == null) return null
        val key = "i:${it.id}:$size:${pack ?: ""}"
        cache.get(key)?.let { b -> return b }
        val d = pack?.let { p -> IconPacks.icon(ctx, p, it.pkg, it.cls!!) }
            ?: runCatching { pm.getActivityIcon(ComponentName(it.pkg, it.cls!!)) }.getOrNull()
            ?: runCatching { pm.getApplicationIcon(it.pkg) }.getOrNull() ?: return null
        val b = render(d, size, size)
        if (it.id !in colors) sample(b.asAndroidBitmap())?.let { c -> colors[it.id] = c }
        return b.also { x -> cache.put(key, x) }
    }

    private fun render(d: Drawable, w: Int, h: Int): ImageBitmap {
        if (d is BitmapDrawable && d.bitmap != null && d.bitmap.width <= w * 2) {
            return Bitmap.createScaledBitmap(d.bitmap, w, h, true).asImageBitmap()
        }
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, w, h); d.draw(Canvas(b))
        return b.asImageBitmap()
    }

    /** Picks a vivid colour from the icon and a dark partner for the gradient. */
    private fun sample(b: Bitmap): Pair<Long, Long>? {
        val s = Bitmap.createScaledBitmap(b, 12, 12, true)
        var best = 0; var bestScore = -1f
        val hsv = FloatArray(3)
        for (y in 0 until 12) for (x in 0 until 12) {
            val p = s.getPixel(x, y)
            if ((p ushr 24) < 200) continue
            android.graphics.Color.colorToHSV(p, hsv)
            val score = hsv[1] * 0.7f + hsv[2] * 0.3f
            if (score > bestScore) { bestScore = score; best = p }
        }
        if (bestScore < 0) return null
        android.graphics.Color.colorToHSV(best, hsv)
        hsv[2] = hsv[2].coerceIn(0.45f, 0.92f)
        val c2 = android.graphics.Color.HSVToColor(hsv)
        hsv[2] = hsv[2] * 0.32f; hsv[1] = (hsv[1] * 0.9f)
        val c1 = android.graphics.Color.HSVToColor(hsv)
        return (c1.toLong() and 0xFFFFFFFFL) to (c2.toLong() and 0xFFFFFFFFL)
    }

    companion object {
        fun hashColors(s: String): Pair<Long, Long> {
            val sw = SWATCHES[abs(s.hashCode()) % SWATCHES.size]
            return sw.first to sw.second
        }
    }
}

class Art(val bmp: ImageBitmap, val banner: Boolean)

/** Loads artwork off the main thread; shows nothing until ready, so scrolling stays smooth. */
@Composable
fun rememberArt(repo: AppRepo, item: Item, banner: Boolean, px: Int, pack: String? = null): State<Art?> =
    produceState<Art?>(null, item.id, banner, px, pack) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                (if (banner) repo.banner(item, px)?.let { Art(it, true) } else null)
                    ?: repo.icon(item, (px / 2.2f).toInt().coerceIn(48, 192), pack)?.let { Art(it, false) }
            }.getOrNull()
        }
    }
