package io.github.lin8x.fluidtv.feature

import android.Manifest
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Environment
import android.os.Process
import android.provider.Settings
import androidx.core.content.ContextCompat
import io.github.lin8x.fluidtv.service.HomeService
import io.github.lin8x.fluidtv.service.NotifListener
import io.github.lin8x.fluidtv.data.obj
import io.github.lin8x.fluidtv.ui.Ctl

/** The eight permissions from the mockup, checked and requested with Android's own screens. */
object Perms {
    fun granted(ctx: Context, k: String): Boolean = when (k) {
        "home" -> a11yOn(ctx)
        "usage" -> op(ctx, AppOpsManager.OPSTR_GET_USAGE_STATS)
        "notif" -> NotifListener.instance != null || (Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: "").contains(ctx.packageName)
        "overlay" -> Settings.canDrawOverlays(ctx)
        "files" -> if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager() || has(ctx, Manifest.permission.READ_MEDIA_IMAGES)
            else has(ctx, Manifest.permission.READ_EXTERNAL_STORAGE)
        "bt" -> Build.VERSION.SDK_INT < 31 || has(ctx, Manifest.permission.BLUETOOTH_CONNECT)
        "install" -> ctx.packageManager.canRequestPackageInstalls()
        "vpn" -> VpnService.prepare(ctx) == null
        else -> false
    }

    private fun has(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    private fun op(ctx: Context, name: String): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        @Suppress("DEPRECATION")
        val m = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(name, Process.myUid(), ctx.packageName) else ops.checkOpNoThrow(name, Process.myUid(), ctx.packageName)
        return m == AppOpsManager.MODE_ALLOWED
    }

    /**
     * Android 13+ blocks Accessibility for apps installed from a USB drive, a browser or a file
     * manager ("Restricted setting"). Google TV has no "Allow restricted settings" menu to undo it,
     * so it takes one ADB command. True when that block is on for FluidTV.
     */
    fun restricted(ctx: Context): Boolean = sideloaded(ctx) && !a11yOn(ctx)

    /**
     * Installed from a file (USB drive, file manager or browser download) on Android 13+: exactly
     * the installs Android puts the block on. Apps can't read the block itself (that needs a system
     * permission), so this is how FluidTV knows to explain it.
     */
    fun sideloaded(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        // scripts/emulator.sh --restricted: an adb install isn't a file install, so debug builds can be told to act like one.
        if (io.github.lin8x.fluidtv.BuildConfig.DEBUG && runCatching { Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, "debug.fluidtv.sideloaded") == "1" }.getOrDefault(false)) return true
        val src = runCatching { ctx.packageManager.getInstallSourceInfo(ctx.packageName).packageSource }.getOrDefault(android.content.pm.PackageInstaller.PACKAGE_SOURCE_UNSPECIFIED)
        return src == android.content.pm.PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE || src == android.content.pm.PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE
    }

    /**
     * "adb -s <this TV>:5555": every command FluidTV shows names this TV, so a computer that also has
     * an emulator or another device connected doesn't answer "more than one device/emulator".
     */
    fun adbCmd(ip: String) = if (ip.isEmpty()) "adb" else "adb -s $ip:5555"

    /** The commands that lift the block and turn FluidTV's Accessibility service on, from a computer. */
    fun restrictedFix(ctx: Context, ip: String = ""): String {
        val p = ctx.packageName; val a = adbCmd(ip)
        return (if (ip.isNotEmpty()) "adb connect $ip:5555\n" else "") +
            "$a shell appops set $p ACCESS_RESTRICTED_SETTINGS allow\n" +
            "$a shell settings put secure enabled_accessibility_services $p/${HomeService::class.java.name}\n" +
            "$a shell settings put secure accessibility_enabled 1"
    }

    fun a11yOn(ctx: Context): Boolean = HomeService.instance != null ||
        (Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "").contains(ctx.packageName + "/")

    /** The intent that opens Android's screen for [k], or null when it is a runtime prompt. */
    fun screen(ctx: Context, k: String): Intent? {
        val pkg = Uri.parse("package:${ctx.packageName}")
        return when (k) {
            "home" -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            "usage" -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, pkg)
            "notif" -> if (Build.VERSION.SDK_INT >= 30) Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(ctx, NotifListener::class.java).flattenToString())
                else Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
            "overlay" -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg)
            "files" -> if (Build.VERSION.SDK_INT >= 30) Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkg) else null
            "install" -> Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkg)
            "vpn" -> VpnService.prepare(ctx)
            else -> null
        }
    }

    fun runtime(k: String): Array<String>? = when (k) {
        "bt" -> if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_CONNECT) else null
        "files" -> when {
            Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
            Build.VERSION.SDK_INT < 30 -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            else -> null
        }
        else -> null
    }

    /** One-line ADB commands for TVs that hide these screens (Google TV hides several). */
    fun adb(ctx: Context, k: String, ip: String = ""): String {
        val p = ctx.packageName; val a = adbCmd(ip)
        return when (k) {
            "home" -> restrictedFix(ctx, ip)
            "usage" -> "$a shell appops set $p GET_USAGE_STATS allow"
            "notif" -> "$a shell cmd notification allow_listener $p/${NotifListener::class.java.name}"
            "overlay" -> "$a shell appops set $p SYSTEM_ALERT_WINDOW allow"
            "files" -> "$a shell appops set $p MANAGE_EXTERNAL_STORAGE allow"
            "bt" -> "$a shell pm grant $p android.permission.BLUETOOTH_CONNECT"
            "install" -> "$a shell appops set $p REQUEST_INSTALL_PACKAGES allow"
            else -> ""
        }
    }
}

/** Asks Android for one permission. Runtime ones prompt; special ones open the settings screen. */
fun Ctl.requestPerm(k: String, after: (() -> Unit)? = null) {
    val act = activity ?: return
    if (Perms.granted(ctx, k)) { toast("Already allowed"); after?.invoke(); return }
    if (k == "home" && Perms.restricted(ctx)) { push("restricted", "onpop" to after); return }
    val rt = Perms.runtime(k)
    if (rt != null) {
        // Said no twice (or "Don't ask again"): Android won't show its dialog, so open FluidTV's App info instead.
        val askedBefore = D("permAsked").obj()[k] != null
        if (askedBefore && rt.none { act.shouldShowRequestPermissionRationale(it) }) {
            toast("Android won't ask again. Open Permissions here and allow it")
            permReturn = after
            runCatching { act.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                .onFailure { permReturn = null; push("adbhelp", "k" to k, "onpop" to after) }
            return
        }
        set("D.permAsked", kotlinx.serialization.json.JsonObject(D("permAsked").obj() + (k to io.github.lin8x.fluidtv.data.js(1))))
        askRuntime(rt) { after?.invoke() }; return
    }
    // The VPN consent dialog answers through onActivityResult; in a new task Android cancels it at
    // once, so it opens in FluidTV's task. Settings screens open in their own.
    val i = Perms.screen(ctx, k)?.let { if (k == "vpn") it else it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    if (i == null || (i.resolveActivity(ctx.packageManager) == null && k != "vpn")) { push("adbhelp", "k" to k, "onpop" to after); return }
    permReturn = after
    runCatching { if (k == "vpn") act.startActivityForResult(i, 77) else act.startActivity(i) }.onFailure { permReturn = null; push("adbhelp", "k" to k, "onpop" to after) }
}
