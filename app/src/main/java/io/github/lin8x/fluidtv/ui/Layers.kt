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
        else -> CardBox(l.t, "Coming in a later phase") { Btn("Close", "x", def = true) { ctl.pop() } }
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
