package io.github.lin8x.fluidtv.feature

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import io.github.lin8x.fluidtv.ui.Ctl
import java.util.concurrent.Executor

/**
 * Tor through Orbot (Guardian Project). FluidTV does not ship Tor itself: it asks Orbot to start
 * (Orbot's public START intent), then sends its own traffic, FluidTV Browser and web apps through
 * Orbot's local proxy (SOCKS 127.0.0.1:9050, HTTP 8118). Bridges are set up in Orbot.
 * For every app on the TV, turn on Orbot's VPN mode.
 */
object Tor {
    const val ORBOT = "org.torproject.android"
    private const val ACTION_START = "org.torproject.android.intent.action.START"
    private const val ACTION_STATUS = "org.torproject.android.intent.action.STATUS"
    private const val EXTRA_PACKAGE = "org.torproject.android.intent.extra.PACKAGE_NAME"
    private const val EXTRA_STATUS = "org.torproject.android.intent.extra.STATUS"
    private const val EXTRA_SOCKS = "org.torproject.android.intent.extra.SOCKS_PROXY_PORT"
    const val DEFAULT_SOCKS = 9050
    const val DEFAULT_HTTP = 8118

    var status by mutableStateOf("Off")   // Off, Starting, On, Not installed
    var socks by mutableStateOf(0)
    private var receiver: BroadcastReceiver? = null

    fun installed(ctx: Context) = runCatching { ctx.packageManager.getPackageInfo(ORBOT, 0) }.isSuccess
    fun on() = socks > 0 && status == "On"

    fun start(ctl: Ctl) {
        val ctx = ctl.ctx.applicationContext
        if (!installed(ctx)) { status = "Not installed"; return }
        if (receiver == null) {
            receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    when (i.getStringExtra(EXTRA_STATUS)) {
                        "ON" -> { socks = i.getIntExtra(EXTRA_SOCKS, DEFAULT_SOCKS).takeIf { it > 0 } ?: DEFAULT_SOCKS; Net.torSocks = socks; status = "On"; webProxy(true) }
                        "STARTING" -> status = "Starting"
                        "OFF", "STOPPING" -> { status = "Off"; socks = 0; Net.torSocks = 0; webProxy(false) }
                    }
                }
            }
            ContextCompat.registerReceiver(ctx, receiver, IntentFilter(ACTION_STATUS), ContextCompat.RECEIVER_EXPORTED)
        }
        status = "Starting"
        ctx.sendBroadcast(Intent(ACTION_START).setPackage(ORBOT).putExtra(EXTRA_PACKAGE, ctx.packageName))
    }

    /** FluidTV stops using Orbot. Orbot keeps running for other apps; turn it off in Orbot. */
    fun stop(ctx: Context) {
        receiver?.let { runCatching { ctx.applicationContext.unregisterReceiver(it) } }; receiver = null
        socks = 0; Net.torSocks = 0; status = "Off"; webProxy(false)
    }

    fun open(ctl: Ctl) {
        ctl.ctx.packageManager.getLaunchIntentForPackage(ORBOT)?.let { ctl.activity?.startActivity(it) } ?: offerInstall(ctl)
    }

    /** F-Droid first (Guardian Project's repo carries Orbot), then any store, then a QR to orbot.app. */
    fun offerInstall(ctl: Ctl) {
        ctl.push("choice", "t" to "Install Orbot", "sub" to "Orbot is the Tor app from the Guardian Project. FluidTV uses it for Tor, so Tor is not built into FluidTV.",
            "opts" to listOf(Triple("Open an app store", "F-Droid or Google Play, if this TV has one", "box"), Triple("Show a link for my phone", "orbot.app/download", "phone")),
            "cb" to { v: String ->
                if (v.startsWith("Open")) runCatching { ctl.activity?.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$ORBOT")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { ctl.push("qr", "t" to "Get Orbot", "url" to "https://orbot.app/download", "sub" to "No app store on this TV. Download Orbot on your phone or PC and send the APK to Files.") }
                else ctl.push("qr", "t" to "Get Orbot", "url" to "https://orbot.app/download", "sub" to "Scan to download Orbot, then send the APK to this TV with the phone remote and open it in Files.")
            })
    }

    fun webProxy(on: Boolean) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return
        val ex = Executor { it.run() }
        runCatching {
            if (on && socks > 0) ProxyController.getInstance().setProxyOverride(ProxyConfig.Builder().addProxyRule("socks5://127.0.0.1:$socks").build(), ex) {}
            else ProxyController.getInstance().clearProxyOverride(ex) {}
        }
    }
}
