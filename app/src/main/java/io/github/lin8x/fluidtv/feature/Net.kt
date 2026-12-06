package io.github.lin8x.fluidtv.feature

import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.ui.Ctl
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.net.URLConnection

/** FluidTV's own connections. Goes through the built-in Tor when the user asked for that. */
object Net {
    @Volatile var torSocks: Int = 0

    fun proxy(ctl: Ctl?, tor: Boolean = false): Proxy {
        val want = tor || (ctl != null && ctl.D("sec").b() && ctl.D("via").let { it is kotlinx.serialization.json.JsonPrimitive && it.content == "Tor" })
        // Asked for Tor: use Orbot's SOCKS port. If Orbot is not running the request fails instead of leaking.
        if (tor) return Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", if (torSocks > 0) torSocks else Tor.DEFAULT_SOCKS))
        return if (want && torSocks > 0) Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", torSocks)) else Proxy.NO_PROXY
    }

    fun open(u: URL, ctl: Ctl?, tor: Boolean = false): URLConnection {
        if (ctl != null && ctl.D("offline").b() && !u.host.endsWith(".local") && !isLan(u.host)) error("Offline mode is on")
        // Kill switch: with Tor chosen but not ready, FluidTV's own traffic waits instead of leaking.
        if (ctl != null && ctl.D("sec").b() && ctl.D("killsw").b() && ctl.D("via").let { it is kotlinx.serialization.json.JsonPrimitive && it.content == "Tor" } &&
            torSocks == 0 && !u.host.endsWith(".local") && !isLan(u.host)) error("Secure connection is not ready yet")
        return u.openConnection(proxy(ctl, tor))
    }

    fun isLan(h: String) = h.startsWith("192.168.") || h.startsWith("10.") || h.startsWith("127.") || h == "localhost" ||
        Regex("^172\\.(1[6-9]|2[0-9]|3[01])\\.").containsMatchIn(h)
}
