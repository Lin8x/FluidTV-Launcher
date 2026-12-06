package io.github.lin8x.fluidtv.ui

import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.feature.Files
import io.github.lin8x.fluidtv.feature.Tor
import io.github.lin8x.fluidtv.feature.Vpn
import io.github.lin8x.fluidtv.feature.requestPerm

/** One switch: Tor (built in) or My VPN (WireGuard here, or your VPN app). */
fun Ctl.setSecure(on: Boolean) {
    set("D.sec", if (on) 1 else 0)
    if (!on) {
        Tor.stop(ctx); Vpn.down()
        toast("Secure connection off. Normal home connection."); return
    }
    if (D("via").s("Tor") == "Tor") {
        Vpn.down(); Tor.start(this)
        toast("Secure connection on, through Tor built into FluidTV. FluidTV and its browser use it.")
        return
    }
    Tor.stop(ctx)
    when (D("vpnSetup").s("VPN app")) {
        "VPN app" -> {
            val pkg = D("vpnPkg").s()
            if (pkg.isEmpty()) { setAct("vpnapp"); return }
            runCatching { activity?.startActivity(ctx.packageManager.getLaunchIntentForPackage(pkg)) }
            toast("Turn the tunnel on in ${D("vpnApp").s()}. For every app, turn on Always-on VPN in Android's VPN settings.")
        }
        "WireGuard file" -> D("wgConf").s().takeIf { it.isNotEmpty() }?.let { conf -> requestPerm("vpn") { Vpn.up(this, conf) } } ?: setAct("vpnfile")
        else -> if (D("vm.srv").s().isEmpty() || D("vm.key").s().isEmpty()) toast("Fill in Server and keys below first") else requestPerm("vpn") { Vpn.up(this, Vpn.manualConf(this)) }
    }
}

fun Ctl.toggleSecure() = setSecure(!D("sec").b())

/** Called once at start: brings the secure connection back up if it was on. */
fun Ctl.resumeSecure() { if (D("sec").b() && D("via").s() == "Tor") Tor.start(this) }

fun Ctl.installSecureActs() {
    acts["bridgelines"] = {
        push("kb", "t" to "Bridge lines (one per line, from bridges.torproject.org)", "v" to D("bridgeLines").s(), "cb" to { v: String ->
            set("D.bridgeLines", v.trim()); if (Tor.status != "Off") Tor.restart(this)
        })
    }
    acts["vpnapp"] = {
        val apps = Vpn.apps(ctx)
        if (apps.isEmpty()) toast("No VPN apps installed. WireGuard, Mullvad and Proton VPN are on F-Droid or the Play Store.")
        else push("choice", "t" to "VPN app", "sub" to "FluidTV opens it so you can turn the tunnel on.", "cur" to D("vpnApp").s(),
            "opts" to apps.map { Triple(it.second, it.first, "shield") }, "cb" to { v: String ->
                val p = apps.first { it.second == v }; set("D.vpnApp", p.second); set("D.vpnPkg", p.first)
            })
    }
    acts["vpnfile"] = {
        val confs = runCatching { Files.root(this).walkTopDown().maxDepth(4).filter { it.isFile && it.extension == "conf" }.toList() }.getOrDefault(emptyList())
        if (confs.isEmpty()) toast("Put a WireGuard .conf file in ${D("stRoot").s()} (from your PC or phone), then try again")
        else push("choice", "t" to "Import WireGuard file", "sub" to "Found in your FluidTV folder", "opts" to confs.map { Triple(it.name, it.parentFile?.name ?: "", "key") },
            "cb" to { v: String ->
                val f = confs.first { it.name == v }
                val txt = f.readText()
                if (!txt.contains("[Interface]")) toast("That is not a WireGuard file")
                else { set("D.wgConf", txt); toast("Imported ${f.name}. It is kept encrypted with FluidTV's settings."); if (D("sec").b()) setSecure(true) }
            })
    }
    acts["vm"] = { f ->
        val t = mapOf("srv" to "VPN server address", "port" to "Port", "key" to "Server public key", "dns" to "DNS server",
            "priv" to "Your private key, then | and your address (like KEY|10.0.0.2/32)")[f] ?: f
        push("kb", "t" to t, "v" to (if (f == "priv") "" else D("vm.$f").s()), "num" to (f == "port"), "mask" to (f == "priv"), "cb" to { v: String -> set("D.vm.$f", v.trim()) })
    }
}
