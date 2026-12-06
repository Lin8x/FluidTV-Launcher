package io.github.lin8x.fluidtv.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import io.github.lin8x.fluidtv.BuildConfig
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.feature.requestPerm

fun qrBitmap(text: String, size: Int = 25): ImageBitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 1))
    val b = Bitmap.createBitmap(m.width, m.height, Bitmap.Config.ARGB_8888)
    for (y in 0 until m.height) for (x in 0 until m.width) b.setPixel(x, y, if (m[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    return b.asImageBitmap()
}

@Composable
fun Qr(text: String, sizeU: Int = 230) {
    val bmp = remember(text) { qrBitmap(text) }
    Image(bmp, "QR code", Modifier.size(sizeU.u).clip(RoundedCornerShape(12.u)).background(Color.White).padding(8.u), filterQuality = FilterQuality.None)
}

@Composable
fun QrCard(l: Layer) {
    val ctl = LocalCtl.current
    CardBox(l.d["t"] as? String, l.d["sub"] as? String, 780) {
        Row(Modifier.padding(horizontal = 16.u), horizontalArrangement = Arrangement.spacedBy(24.u)) {
            Qr(l.d["url"] as String)
            Column { T(l.d["url"] as String, 22, 800, lines = 3); Spacer(Modifier.height(18.u)); Btn("Done", "qok", def = true) { ctl.pop() } }
        }
    }
}

/** Release notes, licences, privacy and FluidTV's own connections. */
fun docs(ctl: Ctl, v: String): Triple<String, String, List<Pair<String, List<String>>>> = when (v) {
    "notes" -> Triple("Release notes", "Newest first.", listOf(
        "${BuildConfig.VERSION_NAME} · installed" to listOf("First public release", "Fluid, X, P and S layout modes and 14 presets", "Profiles with PIN, kids, guest and a decoy home",
            "Encrypted backups to your FluidTV server, a NAS, cloud storage or USB", "Built-in Tor, FluidTV Browser, Files, screen recording", "Keep several TVs in sync")))
    "lic" -> Triple("Open-source licences", "FluidTV is free software under the Apache License 2.0. It is built on these projects, each under its own licence.", listOf(
        "FluidTV Launcher" to listOf("Apache License 2.0 · github.com/Lin8x/FluidTV-Launcher", "You may use, change and share it. The full text is in the LICENSE file of the source code."),
        "Libraries" to listOf("Jetpack Compose and Compose for TV · Apache 2.0", "AndroidX (Activity, Lifecycle, DataStore, WebKit) · Apache 2.0", "Kotlin, coroutines and serialization · Apache 2.0",
            "Coil image loading · Apache 2.0", "ZXing QR codes · Apache 2.0", "Zstandard (zstd-jni) · BSD", "Tor and tor-android · BSD 3-Clause", "JSch (SFTP) · BSD", "SMBJ (Windows shares) · Apache 2.0"),
        "Data and fonts" to listOf("Weather from Open-Meteo · CC BY 4.0, no account or key", "Plus Jakarta Sans · SIL Open Font License 1.1", "Icons drawn for FluidTV · Apache 2.0")))
    "conn" -> Triple("FluidTV's own connections", "Only these, and only when the feature is on. Offline mode turns off everything that leaves your home network.", listOf(
        "Weather" to listOf(if (ctl.D("wxSrc").s() == "Off") "Off" else if (ctl.D("wxSrc").s() == "My FluidTV server") "Your FluidTV server · every 30 minutes" else "api.open-meteo.com · every 30 minutes · sends your city only"),
        "Calendar" to listOf(if (ctl.D("calUrl").s().isEmpty()) "Off" else "Your calendar link · every 15 minutes"),
        "Updates" to listOf(if (!ctl.D("autoUpd").b()) "Only when you press Check again" else "Once a day · " + ctl.D("updSrc").s() + if (ctl.D("updTor").b()) " · through Tor" else ""),
        "Your FluidTV server" to listOf(ctl.D("server.url").s().ifEmpty { "Not connected" } + " · on your home network · backups, sync, file sharing"),
        "Backup places" to listOf("Only the places you set up, only encrypted files"),
        "Phone remote" to listOf("A small web page served by this TV on your home network, only while Phone pairing is open"),
        "Never" to listOf("No analytics, no ad networks, no Google services, no crash reports unless you turn them on, no fonts or images from the web")))
    else -> Triple("Privacy", "In plain words: what FluidTV keeps, and what never leaves your TV.", listOf(
        "What FluidTV never does" to listOf("No ads, no analytics, no tracking, no account", "Never sells or shares anything with anyone", "Never uploads your apps, photos, names or history"),
        "What stays on this TV" to listOf("Your profiles, layouts and settings, encrypted with a key in the Android Keystore", "Recently used apps, so Continue works. You can turn this down or clear it"),
        "When FluidTV goes online" to listOf("Weather: your city only, never your exact location", "Update checks: only if you turn them on", "Backups: only to places you set up, encrypted before they leave",
            "Crash reports: off unless you turn them on", "See every connection in Privacy › FluidTV's own connections"),
        "Your rights" to listOf("Export everything FluidTV stores as one file", "Erase it all from Settings › System › Reset", "Read the code yourself: it is all open source")))
}

@Composable
fun DocPanel(l: Layer) {
    val ctl = LocalCtl.current
    val (t, sub, secs) = docs(ctl, l.d["v"] as String)
    Side(t, sub, 620) {
        var k = 0
        secs.forEach { (h, ps) ->
            item { SecHead(h) }
            ps.forEach { p -> val key = "dr${k++}"; item { SRow(key, p, def = key == "dr0") } }
        }
    }
}

/** Mockup "Make FluidTV your launcher". */
@Composable
fun DefLaunch() {
    val ctl = LocalCtl.current
    CardBox("Make FluidTV your launcher", "Pick what fits your TV. You can change it any time.", 620) {
        SRow("dl0", "Android TV picker", "Opens Android's Default home app list. Choose FluidTV once.", def = true) {
            ctl.pop()
            val i = android.content.Intent(android.provider.Settings.ACTION_HOME_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            if (i.resolveActivity(ctl.ctx.packageManager) != null) ctl.activity?.startActivity(i)
            else runCatching { ctl.activity?.startActivity(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        SRow("dl1", "Google TV and onn boxes", "Android hides that list here, so FluidTV takes over the Home button with the Accessibility permission. Add the ADB step to turn the stock launcher off too.") {
            ctl.pop(); ctl.requestPerm("home")
        }
        SRow("dl2", "The ADB way", "Two minutes from a computer on your network. Always works.") { ctl.pop(); ctl.push("adbhome") }
    }
}

@Composable
fun AdbHome() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val p = ctl.ctx.packageName
    CardBox("Home button, the ADB way", "On a computer on the same network, install Android platform-tools, turn on Developer options › Network debugging on the TV, then run:", 900) {
        T("adb connect <TV address>\nadb shell cmd package set-home-activity $p/io.github.lin8x.fluidtv.MainActivity\nadb shell pm disable-user --user 0 com.google.android.apps.tv.launcherx\nadb shell pm disable-user --user 0 com.google.android.tvrecommendations",
            15, 600, look.tfg, Modifier.padding(horizontal = 16.u).clip(RoundedCornerShape(12.u)).background(look.card).padding(14.u), lines = 6)
        T("To undo it later: adb shell pm enable com.google.android.apps.tv.launcherx", 14, 500, look.tmut, Modifier.padding(16.u))
        Btn("Done", "ah0", def = true) { ctl.pop() }
    }
}

