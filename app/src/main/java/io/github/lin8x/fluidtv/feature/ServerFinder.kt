package io.github.lin8x.fluidtv.feature

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume

/** Finds a FluidTV server on the home network: mDNS (_fluidtv._tcp), then fluidtv.local:8686. */
object ServerFinder {
    const val TYPE = "_fluidtv._tcp."

    suspend fun find(ctx: Context): String? = nsd(ctx) ?: withContext(Dispatchers.IO) {
        listOf("http://fluidtv.local:8686", "http://fluidtv:8686").firstOrNull { ping(it) }
    }

    fun ping(base: String): Boolean = runCatching {
        val c = URL(base.trimEnd('/') + "/api/ping").openConnection() as HttpURLConnection
        c.connectTimeout = 1500; c.readTimeout = 1500
        val ok = c.responseCode == 200 && c.inputStream.bufferedReader().readText().contains("fluidtv")
        c.disconnect(); ok
    }.getOrDefault(false)

    private suspend fun nsd(ctx: Context): String? = withTimeoutOrNull(4000) {
        val nm = ctx.getSystemService(NsdManager::class.java) ?: return@withTimeoutOrNull null
        suspendCancellableCoroutine { cont ->
            var done = false
            lateinit var l: NsdManager.DiscoveryListener
            fun finish(v: String?) { if (!done) { done = true; runCatching { nm.stopServiceDiscovery(l) }; cont.resume(v) } }
            l = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(t: String) {}
                override fun onDiscoveryStopped(t: String) {}
                override fun onStartDiscoveryFailed(t: String, e: Int) = finish(null)
                override fun onStopDiscoveryFailed(t: String, e: Int) {}
                override fun onServiceLost(s: NsdServiceInfo) {}
                override fun onServiceFound(s: NsdServiceInfo) {
                    @Suppress("DEPRECATION")
                    nm.resolveService(s, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(s: NsdServiceInfo, e: Int) {}
                        override fun onServiceResolved(s: NsdServiceInfo) {
                            @Suppress("DEPRECATION") val h = s.host?.hostAddress ?: return
                            finish("http://$h:${s.port}")
                        }
                    })
                }
            }
            runCatching { nm.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, l) }.onFailure { finish(null) }
            cont.invokeOnCancellation { runCatching { nm.stopServiceDiscovery(l) } }
        }
    }

    /** A FluidTV device found on the network, from its mDNS record (no secrets in it). */
    data class Found(val name: String, val address: String, val fp: String, val version: String, val kind: String)

    /**
     * Lists FluidTV servers announcing _fluidtv._tcp for [ms], calling [onFound] for each one as
     * it resolves. Resolves one at a time: older Androids refuse to resolve two at once.
     */
    suspend fun scan(ctx: Context, ms: Long = 8000, onFound: (Found) -> Unit) {
        val nm = ctx.getSystemService(NsdManager::class.java) ?: return
        val queue = kotlinx.coroutines.channels.Channel<NsdServiceInfo>(kotlinx.coroutines.channels.Channel.UNLIMITED)
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, e: Int) { queue.close() }
            override fun onStopDiscoveryFailed(t: String, e: Int) {}
            override fun onServiceLost(s: NsdServiceInfo) {}
            override fun onServiceFound(s: NsdServiceInfo) { queue.trySend(s) }
        }
        runCatching { nm.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, l) }.onFailure { return }
        try {
            withTimeoutOrNull(ms) {
                for (s in queue) {
                    val r = withTimeoutOrNull(3000) {
                        suspendCancellableCoroutine<NsdServiceInfo?> { cont ->
                            @Suppress("DEPRECATION")
                            nm.resolveService(s, object : NsdManager.ResolveListener {
                                override fun onResolveFailed(s: NsdServiceInfo, e: Int) { if (cont.isActive) cont.resume(null) }
                                override fun onServiceResolved(s: NsdServiceInfo) { if (cont.isActive) cont.resume(s) }
                            })
                        }
                    } ?: continue
                    val a = r.attributes.mapValues { (_, v) -> v?.decodeToString().orEmpty() }
                    @Suppress("DEPRECATION") val host = r.host?.hostAddress ?: continue
                    val fp = a["fp"].orEmpty()
                    val addr = "${if (fp.isNotEmpty()) "https" else "http"}://$host:${r.port}"
                    onFound(Found(a["n"]?.ifEmpty { null } ?: r.serviceName, addr, fp, a["v"].orEmpty(), a["kind"]?.ifEmpty { null } ?: "server"))
                }
            }
        } finally { runCatching { nm.stopServiceDiscovery(l) } }
    }
}
