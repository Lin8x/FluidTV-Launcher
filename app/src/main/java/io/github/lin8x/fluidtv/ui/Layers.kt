package io.github.lin8x.fluidtv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import io.github.lin8x.fluidtv.data.PERMS
import io.github.lin8x.fluidtv.feature.Perms
import io.github.lin8x.fluidtv.feature.requestPerm

/** Draws one overlay layer by its type. */
@Composable
fun LayerView(l: Layer) {
    val ctl = LocalCtl.current
    when (l.t) {
        "imenu" -> ItemMenu(l)
        "wmenu" -> WidgetMenu(l)
        "addcat" -> AddCat(l)
        "catpick" -> CatPick(l)
        "newcat" -> NewCat()
        "cmenu" -> CatMenu(l)
        "apppick" -> AppPick(l)
        "kb" -> Keyboard(l)
        "choice" -> Choice(l)
        "appinfo" -> AppInfo(l)
        "icon" -> IconEditor(l)
        "imgpick" -> ImagePick(l)
        "btlist" -> BtList()
        "weather" -> WeatherCard()
        "notif" -> NotifPanel()
        "qp" -> QuickPanel()
        "usr" -> SearchResults(l)
        "photo" -> PhotoView(l)
        "boot" -> BootSplash()
        "adbhelp" -> AdbHelp(l)
        "restricted" -> RestrictedHelp()
        "devices" -> DevicesScreen()
        "devpanel" -> DevicePanel(l)
        "link" -> LinkDialog(l)
        "lkcheck" -> CheckCode(l)
        "srvhow" -> ServerHowTo()
        "steam" -> SteamSetup()
        "adbtv" -> AdbTv()
        "settings" -> SettingsPanel(l)
        "pedit" -> ProfileEdit(l)
        "picpick" -> PicturePick(l)
        "pcrop" -> PicCrop(l)
        "plist" -> ProfileList()
        "reccheck" -> RecCheck()
        "fmenu" -> FileMenu(l)
        "finfo" -> FileInfo(l)
        "brmenu" -> BrowserMenu()
        "bkplaces" -> BkPlaces(l)
        "bkadd" -> BkAdd()
        "bkedit" -> BkEdit(l)
        "bkmenu" -> BkMenu(l)
        "gsign" -> GoogleSignIn(l)
        "bkversions" -> BkVersions()
        "reckey" -> RecKey()
        "server" -> ServerCard()
        "tvs" -> TvsScreen()
        "tvinfo" -> TvInfo(l)
        "tvadd" -> TvAdd()
        "synchow" -> SyncHow()
        "synchist" -> SyncHist()
        "lock" -> LockScreen(l)
        "who" -> WhoScreen(l)
        "setup" -> Setup(l)
        "sres" -> SettingsSearch(l)
        "deflaunch" -> DefLaunch()
        "adbhome" -> AdbHome()
        "qr" -> QrCard(l)
        "doc" -> DocPanel(l)
        "saver" -> Saver(photosOnly = l.d["photos"] == true)
        else -> androidx.compose.runtime.LaunchedEffect(l) { ctl.pop() }
    }
}

@Composable
fun BootSplash() {
    val ctl = LocalCtl.current
    Box(Modifier.fillMaxSize().background(Color(0xFF07090F)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.u)) {
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(io.github.lin8x.fluidtv.R.drawable.ic_logo), null, Modifier.size(120.u))
            T("FluidTV", 34, 800, Color.White)
            val auto = ctl.str("auto").takeIf { it.isNotEmpty() }
            T(if (auto == null) "Starting…" else "Opening ${ctl.nm(auto)} · hold Back to skip", 16, 500, Color(0xFF98A1B6))
        }
    }
}

/** When a TV hides a permission screen, the one-time ADB command does the same thing. */
@Composable
fun AdbHelp(l: Layer) {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val k = l.d["k"] as String
    val label = PERMS.firstOrNull { it.first == k }?.second ?: k
    CardBox("$label from a computer", "This TV does not show Android's screen for it. Run this once from a computer on the same network (adb connect <TV address> first). FluidTV notices as soon as it is allowed.", 820) {
        T(Perms.adb(ctl.ctx, k), 17, 600, look.tfg, Modifier.padding(horizontal = 16.u).clip(RoundedCornerShape(12.u)).background(look.card).padding(14.u), lines = 4)
        Spacer(Modifier.height(14.u))
        androidx.compose.foundation.layout.Row(Modifier.padding(horizontal = 16.u), horizontalArrangement = Arrangement.spacedBy(10.u)) {
            Btn("Done", "ad0", def = true) { ctl.pop() }
            Btn("Open Android settings", "ad1") { ctl.openAndroidSettings() }
        }
    }
}

/**
 * Android 13+ blocks Accessibility for apps that weren't installed from a store, and Google TV has
 * no "Allow restricted settings" menu to lift it. Explain that, and give the one-time ADB fix as
 * text and as a QR code (scan it with a phone to copy the commands).
 */
@Composable
fun RestrictedHelp() {
    val ctl = LocalCtl.current; val look = LocalLook.current
    val ip = io.github.lin8x.fluidtv.FluidApp.app.live.connection().third.split('|').firstOrNull()?.takeIf { it.isNotEmpty() } ?: "<TV address>"
    val cmds = "adb connect $ip:5555\n" + io.github.lin8x.fluidtv.feature.Perms.restrictedFix(ctl.ctx)
    // Leave once the block is lifted (FluidTV is checked again when you come back to it).
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) { kotlinx.coroutines.delay(1500); if (io.github.lin8x.fluidtv.feature.Perms.a11yOn(ctl.ctx)) { ctl.toast("Accessibility is on"); ctl.pop(); break } }
    }
    CardBox("Android blocked Accessibility for FluidTV",
        "Android 13 and newer block Accessibility for apps installed from a USB drive, a browser or a file manager. That's why the switch turns itself off. Phones have an \"Allow restricted settings\" menu; Google TV doesn't, so it takes one minute from a computer, once.", 1000) {
        androidx.compose.foundation.layout.Row(Modifier.padding(horizontal = 16.u), horizontalArrangement = Arrangement.spacedBy(20.u)) {
            androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                T("1. On the TV: Settings › System › About, press OK on Android TV OS build 7 times. Then Settings › System › Developer options › USB debugging (and Network debugging) on.", 15, 500, look.tmut, lines = 3)
                Spacer(Modifier.height(8.u))
                T("2. On a computer on the same Wi-Fi, with Android platform-tools, run:", 15, 500, look.tmut, lines = 2)
                Spacer(Modifier.height(6.u))
                T(cmds, 14, 600, look.tfg, Modifier.clip(RoundedCornerShape(12.u)).background(look.card).padding(12.u), lines = 5)
                Spacer(Modifier.height(8.u))
                T("Or run ./scripts/adb-setup.sh $ip from FluidTV's source code: it does all of this.", 14, 500, look.tmut, lines = 2)
            }
            androidx.compose.foundation.layout.Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                Qr(cmds, 200); T("Scan to copy the commands", 13, 600, look.tmut, Modifier.padding(top = 6.u))
            }
        }
        Spacer(Modifier.height(14.u))
        androidx.compose.foundation.layout.Row(Modifier.padding(horizontal = 16.u), horizontalArrangement = Arrangement.spacedBy(10.u)) {
            Btn("Done", "rs0", def = true) { ctl.pop() }
            Btn("Try Android's switch anyway", "rs1") {
                ctl.pop(); runCatching { ctl.activity?.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            Btn("Use the ADB home instead", "rs2") { ctl.pop(); ctl.push("adbhome") }
        }
    }
}
