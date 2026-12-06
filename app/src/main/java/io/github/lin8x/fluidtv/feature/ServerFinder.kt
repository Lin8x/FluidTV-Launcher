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
}
