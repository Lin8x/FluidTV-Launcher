package io.github.lin8x.fluidtv.feature

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.PendingIntent
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.text.format.Formatter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.i
import io.github.lin8x.fluidtv.data.js
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.data.with
import io.github.lin8x.fluidtv.service.NotifListener
import io.github.lin8x.fluidtv.ui.Ctl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Calendar

data class Note(
    val key: String, val pkg: String, val app: String, val title: String, val text: String, val time: Long,
    val color: Long, val intent: PendingIntent?, val icon: Icon?, val fromPhone: Boolean = false,
)

data class BtDev(val name: String, val glyph: String, val battery: Int, val kind: String, val address: String)

data class Weather(
    val temp: Int, val feels: Int, val code: Int, val wind: Int, val hi: Int, val lo: Int,
    val days: List<Triple<String, Int, Pair<Int, Int>>>, val city: String, val at: Long,
)

data class Playing(val title: String, val sub: String, val pkg: String, val progress: Float, val left: String, val playing: Boolean)

/** Everything that changes on its own: time, weather, network, devices, notifications. */
class Live(private val ctx: Context, private val ctl: Ctl) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    var minute by mutableStateOf(System.currentTimeMillis() / 60_000)
    val notes = mutableStateListOf<Note>()
    var popup by mutableStateOf<Note?>(null)
    val bt = mutableStateListOf<BtDev>()
    var weather by mutableStateOf<Weather?>(null)
    var weatherErr by mutableStateOf<String?>(null)
    val netDown = mutableStateListOf<Float>().apply { repeat(16) { add(0f) } }
    val netUp = mutableStateListOf<Float>().apply { repeat(16) { add(0f) } }
    var playing by mutableStateOf<Playing?>(null)
    var foreground by mutableStateOf(true)
    var pcOnline by mutableStateOf(false)
    val cal = CalState()
    class CalState { var next by mutableStateOf<Pair<String, String>?>(null) }
    private var netJob: Job? = null

    fun start() {
        scope.launch { while (isActive) { minute = System.currentTimeMillis() / 60_000; delay(60_000 - System.currentTimeMillis() % 60_000) } }
        scope.launch { while (isActive) { refreshWeather(); delay(30 * 60_000L) } }
        scope.launch {
            while (isActive) {
                val ip = ctl.D("pc.ip").s()
                if (ip.isNotBlank() && foreground) pcOnline = withContext(Dispatchers.IO) { Wol.online(ip) }
                delay(60_000)
            }
        }
        scope.launch { while (isActive) { refreshCal(); delay(15 * 60_000L) } }
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED); addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED")
        }
        ContextCompat.registerReceiver(ctx, object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.action) {
                    Intent.ACTION_SCREEN_OFF -> ctl.onScreenOff()
                    else -> scope.launch { delay(800); refreshBt() }
                }
            }
        }, f, ContextCompat.RECEIVER_EXPORTED)
        refreshBt()
        startNet()
        NotifListener.live = this
        NotifListener.instance?.resync()
    }

    fun setFg(on: Boolean) { foreground = on; if (on) { startNet(); refreshBt(); NotifListener.instance?.resync() } }

    // ---------- network ----------
    private fun startNet() {
        if (netJob?.isActive == true) return
        netJob = scope.launch {
            var rx = TrafficStats.getTotalRxBytes(); var tx = TrafficStats.getTotalTxBytes(); var t = System.nanoTime()
            while (isActive && foreground) {
                delay(1500)
                val r2 = TrafficStats.getTotalRxBytes(); val t2x = TrafficStats.getTotalTxBytes(); val now = System.nanoTime()
                val sec = (now - t) / 1e9f
                if (r2 >= 0 && sec > 0) {
                    netDown.add((r2 - rx) * 8 / 1e6f / sec); netDown.removeAt(0)
                    netUp.add((t2x - tx) * 8 / 1e6f / sec); netUp.removeAt(0)
                }
                rx = r2; tx = t2x; t = now
            }
        }
    }

    fun connection(): Triple<String, String, String> {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return Triple("Offline", "No network", "")
        val lp = cm.getLinkProperties(cm.activeNetwork)
        val ip = lp?.linkAddresses?.firstOrNull { it.address is java.net.Inet4Address }?.address?.hostAddress ?: ""
        val gw = lp?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is java.net.Inet4Address }?.gateway?.hostAddress ?: ""
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> Triple("VPN", "Secure connection", ip)
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Triple("Ethernet", "Wired", ip)
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> {
                @Suppress("DEPRECATION")
                val wi = (ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).connectionInfo
                val ssid = wi?.ssid?.trim('"')?.takeIf { it.isNotBlank() && it != "<unknown ssid>" } ?: "Wi-Fi"
                Triple(ssid, "Wi-Fi · ${wi?.linkSpeed ?: 0} Mb/s link", ip)
            }
            else -> Triple("Connected", "", ip)
        }.let { if (gw.isNotEmpty()) Triple(it.first, it.second, "$ip|$gw") else it }
    }

    // ---------- bluetooth ----------
    @SuppressLint("MissingPermission")
    fun refreshBt() {
        if (Build.VERSION.SDK_INT >= 31 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) { bt.clear(); return }
        val ad = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        val list = runCatching { ad.bondedDevices.orEmpty() }.getOrDefault(emptySet()).filter { d ->
            runCatching { d.javaClass.getMethod("isConnected").invoke(d) as Boolean }.getOrDefault(false)
        }.map { d ->
            val n = runCatching { d.name }.getOrNull() ?: "Device"
            val bat = runCatching { d.javaClass.getMethod("getBatteryLevel").invoke(d) as Int }.getOrDefault(-1)
            val cls = runCatching { d.bluetoothClass?.majorDeviceClass }.getOrNull()
            val (g, k) = when {
                Regex("controller|gamepad|xbox|dualsense|dualshock|joy-?con|8bitdo", RegexOption.IGNORE_CASE).containsMatchIn(n) -> "pad" to "Controller"
                Regex("remote", RegexOption.IGNORE_CASE).containsMatchIn(n) -> "remote" to "Remote"
                Regex("keyboard|k[0-9]{3}", RegexOption.IGNORE_CASE).containsMatchIn(n) -> "kbd" to "Keyboard"
                cls == BluetoothClass.Device.Major.AUDIO_VIDEO -> "hp" to "Headphones"
                cls == BluetoothClass.Device.Major.PERIPHERAL -> "remote" to "Remote"
                else -> "bt" to "Device"
            }
            BtDev(n, g, bat, k, d.address)
        }
        bt.clear(); bt.addAll(list)
    }

    // ---------- weather (Open-Meteo, no key, city only) ----------
    fun refreshWeather(force: Boolean = false) {
        val src = ctl.D("wxSrc").s("Open-Meteo")
        if (src == "Off" || ctl.D("offline").b()) { weather = null; return }
        val city = ctl.D("loc").s().trim()
        if (city.isEmpty()) { weather = null; weatherErr = "Set your city in Settings › Privacy › Weather location"; return }
        val unitF = ctl.str("unit", "°F") == "°F"
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val base = if (src == "My FluidTV server") ctl.D("server.url").s().trimEnd('/') + "/api/weather" else null
                    var lat = ctl.D("lat").sOrNullNum(); var lon = ctl.D("lon").sOrNullNum()
                    if (lat == null || lon == null || ctl.D("geoCity").s() != city) {
                        val g = if (base != null) get("$base/geo?name=${enc(city)}") else get("https://geocoding-api.open-meteo.com/v1/search?count=1&name=${enc(city)}")
                        val r = io.github.lin8x.fluidtv.data.JSON.parseToJsonElement(g).jsonObject["results"]?.jsonArray?.firstOrNull()?.jsonObject
                            ?: error("City not found")
                        lat = r["latitude"]!!.jsonPrimitive.content.toDouble(); lon = r["longitude"]!!.jsonPrimitive.content.toDouble()
                        withContext(Dispatchers.Main) { ctl.d = ctl.d.with("lat", js(lat)).with("lon", js(lon)).with("geoCity", js(city)) }
                    }
                    val q = "latitude=$lat&longitude=$lon&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m" +
                        "&daily=weather_code,temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=6" +
                        (if (unitF) "&temperature_unit=fahrenheit&wind_speed_unit=mph" else "&wind_speed_unit=kmh")
                    val j = io.github.lin8x.fluidtv.data.JSON.parseToJsonElement(get((base ?: "https://api.open-meteo.com/v1/forecast") + "?" + q)).jsonObject
                    val cur = j["current"]!!.jsonObject; val dl = j["daily"]!!.jsonObject
                    fun arr(k: String) = dl[k]!!.jsonArray.map { it.jsonPrimitive.content.toDouble() }
                    val hi = arr("temperature_2m_max"); val lo = arr("temperature_2m_min"); val wc = arr("weather_code")
                    val dates = dl["time"]!!.jsonArray.map { it.jsonPrimitive.content }
                    val days = (1 until minOf(6, dates.size)).map { k ->
                        val cal = Calendar.getInstance().apply { time = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(dates[k])!! }
                        Triple(cal.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, java.util.Locale.getDefault()) ?: "", wc[k].toInt(), hi[k].toInt() to lo[k].toInt())
                    }
                    Weather(cur["temperature_2m"]!!.jsonPrimitive.content.toDouble().toInt(), cur["apparent_temperature"]!!.jsonPrimitive.content.toDouble().toInt(),
                        cur["weather_code"]!!.jsonPrimitive.content.toDouble().toInt(), cur["wind_speed_10m"]!!.jsonPrimitive.content.toDouble().toInt(),
                        hi[0].toInt(), lo[0].toInt(), days, city, System.currentTimeMillis())
                }
            }.onSuccess { weather = it; weatherErr = null }.onFailure { weatherErr = it.message ?: "Weather unavailable" }
        }
    }

    private fun kotlinx.serialization.json.JsonElement?.sOrNullNum(): Double? = (this as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull()

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    fun get(url: String): String {
        // The linked server's own certificate is pinned; everything else is ordinary HTTPS.
        val srv = ctl.D("server.url").s()
        val c = if (srv.isNotEmpty() && url.startsWith(srv)) Link.open(ctl, url) else Net.open(URL(url), ctl)
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", "FluidTV")
        return c.inputStream.bufferedReader().use { it.readText() }.also { (c as? HttpURLConnection)?.disconnect() }
    }

    fun refreshCal() {
        val url = ctl.D("calUrl").s().trim()
        if (url.isEmpty() || ctl.D("offline").b()) { cal.next = null; return }
        scope.launch { runCatching { withContext(Dispatchers.IO) { Cal.next(get(url.replace("webcal://", "https://"))) } }.onSuccess { cal.next = it } }
    }

    // ---------- notifications (fed by NotifListener) ----------
    fun posted(n: Note, fresh: Boolean) {
        val ix = notes.indexOfFirst { it.key == n.key }
        if (ix >= 0) notes[ix] = n else notes.add(0, n)
        if (fresh && ctl.bool("pops") && !ctl.bool("dnd") && !ctl.decoy && ctl.bool("nApps")) popup = n
    }
    fun removed(key: String) { notes.removeAll { it.key == key } }

    fun mediaChanged(cs: List<MediaController>) {
        val c = cs.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: cs.firstOrNull()
        val md = c?.metadata
        if (c == null || md == null) { playing = null; return }
        val dur = md.getLong(android.media.MediaMetadata.METADATA_KEY_DURATION)
        val pos = c.playbackState?.position ?: 0
        val label = runCatching { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(c.packageName, 0)).toString() }.getOrDefault(c.packageName)
        playing = Playing(
            md.getString(android.media.MediaMetadata.METADATA_KEY_TITLE) ?: label,
            listOfNotNull(md.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST), label).joinToString(" · "),
            c.packageName, if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f,
            if (dur > 0) "${((dur - pos) / 60_000).coerceAtLeast(0)} min left" else "",
            c.playbackState?.state == PlaybackState.STATE_PLAYING,
        )
    }

    fun mediaSessions(): MediaSessionManager? = ctx.getSystemService(MediaSessionManager::class.java)
    fun listenerComponent() = ComponentName(ctx, NotifListener::class.java)

    // ---------- system ----------
    data class Sys(val memUsed: Long, val memTotal: Long, val stoUsed: Long, val stoTotal: Long, val tempC: Int?, val own: Long)

    fun sys(): Sys {
        val am = ctx.getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val st = StatFs(Environment.getDataDirectory().path)
        val temp = (0..9).asSequence().mapNotNull { k ->
            runCatching { File("/sys/class/thermal/thermal_zone$k/temp").readText().trim().toInt() }.getOrNull()
        }.firstOrNull()?.let { if (it > 1000) it / 1000 else it }
        val own = runCatching { am.getProcessMemoryInfo(intArrayOf(android.os.Process.myPid()))[0].totalPss * 1024L }.getOrDefault(0L)
        return Sys(mi.totalMem - mi.availMem, mi.totalMem, st.totalBytes - st.availableBytes, st.totalBytes, temp, own)
    }

    fun fmt(b: Long): String = Formatter.formatShortFileSize(ctx, b)
}

/** Weather codes from Open-Meteo (WMO) to words and a glyph. */
fun wmo(code: Int): Pair<String, String> = when (code) {
    0 -> "Clear" to "sun"; 1, 2 -> "Partly cloudy" to "cloud"; 3 -> "Cloudy" to "cloud"; 45, 48 -> "Fog" to "cloud"
    in 51..57 -> "Drizzle" to "cloud"; in 61..67 -> "Rain" to "cloud"; in 71..77 -> "Snow" to "cloud"
    in 80..82 -> "Showers" to "cloud"; 85, 86 -> "Snow showers" to "cloud"; in 95..99 -> "Thunderstorm" to "bolt"
    else -> "—" to "cloud"
}
