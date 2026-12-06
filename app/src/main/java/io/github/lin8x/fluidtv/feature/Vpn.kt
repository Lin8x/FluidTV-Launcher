package io.github.lin8x.fluidtv.feature

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.ui.Ctl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "My VPN": a WireGuard tunnel run by FluidTV (from a .conf file or typed in), or your own VPN app. */
object Vpn {
    var status by mutableStateOf("Off")
    private var backend: GoBackend? = null
    private val tunnel = object : Tunnel {
        override fun getName() = "fluidtv"
        override fun onStateChange(s: Tunnel.State) { status = if (s == Tunnel.State.UP) "On" else "Off" }
    }

    /** Builds a wg-quick style config from the Manual fields. */
    fun manualConf(ctl: Ctl): String {
        val priv = ctl.D("vm.priv").s().split('|')
        return """
            [Interface]
            PrivateKey = ${priv.getOrElse(0) { "" }}
            Address = ${priv.getOrElse(1) { "10.0.0.2/32" }}
            DNS = ${ctl.D("vm.dns").s("1.1.1.1")}
            [Peer]
            PublicKey = ${ctl.D("vm.key").s()}
            Endpoint = ${ctl.D("vm.srv").s()}:${ctl.D("vm.port").s("51820")}
            AllowedIPs = 0.0.0.0/0, ::/0
        """.trimIndent()
    }

    fun up(ctl: Ctl, conf: String) {
        val ctx = ctl.ctx.applicationContext
        status = "Connecting"
        CoroutineScope(Dispatchers.Main).launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val b = backend ?: GoBackend(ctx).also { backend = it }
                    b.setState(tunnel, Tunnel.State.UP, Config.parse(conf.byteInputStream()))
                }
            }
            r.onSuccess { status = "On"; ctl.toast("Secure connection on, through your WireGuard tunnel") }
                .onFailure { status = "Off"; ctl.toast("WireGuard could not start: ${it.message ?: "check the settings"}") }
        }
    }

    fun down() {
        val b = backend ?: return
        CoroutineScope(Dispatchers.IO).launch { runCatching { b.setState(tunnel, Tunnel.State.DOWN, null) }; status = "Off" }
    }

    /** Installed apps that offer a VPN service. */
    fun apps(ctx: Context): List<Pair<String, String>> {
        val pm = ctx.packageManager
        return runCatching { pm.queryIntentServices(Intent("android.net.VpnService"), 0) }.getOrDefault(emptyList())
            .map { it.serviceInfo.packageName }.distinct().filter { it != ctx.packageName }
            .map { p -> p to runCatching { pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString() }.getOrDefault(p) }
    }
}
