package io.github.lin8x.fluidtv.feature

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.concurrent.thread

/** Wake-on-LAN and a quick "is the PC up?" check for the Gaming PC widget. */
object Wol {
    fun send(mac: String, ip: String) = thread {
        runCatching {
            val m = mac.split(':', '-').map { it.toInt(16).toByte() }
            require(m.size == 6)
            val p = ByteArray(6) { 0xFF.toByte() } + (1..16).flatMap { m }.toByteArray()
            DatagramSocket().use { s ->
                s.broadcast = true
                val targets = listOfNotNull("255.255.255.255", ip.takeIf { it.isNotBlank() }?.substringBeforeLast('.')?.plus(".255"))
                targets.forEach { t -> s.send(DatagramPacket(p, p.size, InetAddress.getByName(t), 9)) }
            }
        }
    }

    /** Steam's streaming port, then RDP and SMB: any answer means the PC is awake. */
    fun online(ip: String): Boolean = ip.isNotBlank() && listOf(27036, 3389, 445).any { port ->
        runCatching { Socket().use { it.connect(InetSocketAddress(ip, port), 700); true } }.getOrDefault(false)
    }
}
