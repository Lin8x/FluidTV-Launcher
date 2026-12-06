package io.github.lin8x.fluidtv.feature

import IPtProxy.Controller
import IPtProxy.IPtProxy
import IPtProxy.OnTransportEvents
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.os.IBinder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import io.github.lin8x.fluidtv.data.JSON
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.ui.Ctl
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.torproject.jni.TorService
import java.io.File
import java.util.concurrent.Executor

/**
 * Tor built into FluidTV (tor-android from the Guardian Project), with obfs4 and Snowflake bridges
 * through IPtProxy. It carries FluidTV's own connections, FluidTV Browser and web apps.
 * Sending every other app through Tor would need the VPN slot and a tun2socks layer, so the
 * whole-TV option is "My VPN" (WireGuard) or Orbot.
 */
object Tor {
    var status by mutableStateOf("Off")      // Off, Starting, Bootstrapping 45%, On, Error: ...
    var socks by mutableStateOf(0)
    private var svc: TorService? = null
    private var pt: Controller? = null
    private var conn: ServiceConnection? = null
    private var receiver: BroadcastReceiver? = null

    fun on() = socks > 0 && status == "On"

    fun start(ctl: Ctl) {
        if (svc != null || status.startsWith("Start")) return
        val ctx = ctl.ctx.applicationContext
        status = "Starting"
        runCatching { writeTorrc(ctx, ctl) }.onFailure { status = "Error: ${it.message}"; return }
        receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val st = i.getStringExtra(TorService.EXTRA_STATUS) ?: return
                when (st) {
                    TorService.STATUS_ON -> { socks = svc?.socksPort ?: 0; Net.torSocks = socks; status = "On"; webProxy(true) }
                    TorService.STATUS_OFF -> { status = "Off"; socks = 0; Net.torSocks = 0 }
                    TorService.STATUS_STARTING -> status = "Starting"
                }
            }
        }
        ContextCompat.registerReceiver(ctx, receiver, IntentFilter(TorService.ACTION_STATUS), ContextCompat.RECEIVER_NOT_EXPORTED)
        conn = object : ServiceConnection {
            override fun onServiceConnected(n: ComponentName?, b: IBinder?) { svc = (b as? TorService.LocalBinder)?.service }
            override fun onServiceDisconnected(n: ComponentName?) { svc = null; socks = 0; Net.torSocks = 0; status = "Off" }
        }
        ctx.bindService(Intent(ctx, TorService::class.java), conn!!, Context.BIND_AUTO_CREATE)
    }

    fun stop(ctx: Context) {
        val c = ctx.applicationContext
        conn?.let { runCatching { c.unbindService(it) } }; conn = null
        receiver?.let { runCatching { c.unregisterReceiver(it) } }; receiver = null
        runCatching { pt?.stop(IPtProxy.Obfs4); pt?.stop(IPtProxy.Snowflake) }; pt = null
        svc = null; socks = 0; Net.torSocks = 0; status = "Off"
        webProxy(false)
    }

    fun restart(ctl: Ctl) { stop(ctl.ctx); start(ctl) }

    /** torrc: our own SOCKS port, a cache dir, and bridges through local pluggable transports. */
    private fun writeTorrc(ctx: Context, ctl: Ctl) {
        val lines = mutableListOf("SocksPort auto", "AvoidDiskWrites 1", "ClientOnly 1")
        val mode = ctl.D("bridge").s("Off")
        if (mode != "Off") {
            val custom = ctl.D("bridgeLines").s().lines().map { it.trim().removePrefix("Bridge ").trim() }.filter { it.isNotEmpty() }
            val defaults = JSON.parseToJsonElement(ctx.assets.open("bridges.json").bufferedReader().readText()).jsonObject
            val bridges = when (mode) {
                "Snowflake" -> defaults["snowflake"]!!.jsonArray.map { it.jsonPrimitive.content }
                "obfs4" -> custom.ifEmpty { defaults["obfs4"]!!.jsonArray.map { it.jsonPrimitive.content } }
                else -> custom
            }
            if (bridges.isEmpty()) error("Add bridge lines first")
            val p = pt ?: IPtProxy.newController(File(ctx.cacheDir, "pt").apply { mkdirs() }.path, false, false, "ERROR", object : OnTransportEvents {
                override fun connected(t: String?) {}
                override fun error(t: String?, e: Exception?) { status = "Error: bridge $t ${e?.message ?: ""}".trim() }
                override fun stopped(t: String?, e: Exception?) {}
            }).also { pt = it }
            val kinds = bridges.map { it.substringBefore(' ') }.toSet()
            kinds.forEach { k ->
                val name = when (k) { "snowflake" -> IPtProxy.Snowflake; "webtunnel" -> IPtProxy.Webtunnel; "meek_lite" -> IPtProxy.MeekLite; else -> IPtProxy.Obfs4 }
                p.start(name, "")
                lines += "ClientTransportPlugin $k socks5 127.0.0.1:${p.port(name)}"
            }
            lines += "UseBridges 1"
            bridges.forEach { lines += "Bridge $it" }
        }
        TorService.getTorrc(ctx).writeText(lines.joinToString("\n") + "\n")
    }

    /** FluidTV Browser and web apps (all WebViews in this app) go through Tor when it is on. */
    fun webProxy(on: Boolean) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return
        val ex = Executor { it.run() }
        runCatching {
            if (on && socks > 0) ProxyController.getInstance().setProxyOverride(
                ProxyConfig.Builder().addProxyRule("socks5://127.0.0.1:$socks").build(), ex) {}
            else ProxyController.getInstance().clearProxyOverride(ex) {}
        }
    }
}
