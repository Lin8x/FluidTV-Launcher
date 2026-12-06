package io.github.lin8x.fluidtv

import android.app.Application
import io.github.lin8x.fluidtv.data.AppRepo
import io.github.lin8x.fluidtv.data.Store
import io.github.lin8x.fluidtv.feature.Live
import io.github.lin8x.fluidtv.ui.Ctl

class FluidApp : Application() {
    lateinit var repo: AppRepo; private set
    lateinit var store: Store; private set
    lateinit var ctl: Ctl; private set
    lateinit var live: Live; private set

    override fun onCreate() {
        super.onCreate()
        // Debug builds log disk and network work on the main thread, and leaked resources.
        if (BuildConfig.DEBUG) {
            android.os.StrictMode.setThreadPolicy(android.os.StrictMode.ThreadPolicy.Builder().detectDiskReads().detectDiskWrites().detectNetwork().detectCustomSlowCalls().penaltyLog().build())
            android.os.StrictMode.setVmPolicy(android.os.StrictMode.VmPolicy.Builder().detectLeakedClosableObjects().detectLeakedRegistrationObjects().detectActivityLeaks().penaltyLog().build())
        }
        app = this
        store = Store(this)
        repo = AppRepo(this)
        ctl = Ctl(this, repo, store)
        live = Live(this, ctl)
        installCrashReports()
    }

    /** Settings › Privacy › Crash reports. Off by default. Never includes apps, names, photos or addresses. */
    private fun installCrashReports() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val mode = if (ctl.ready) ctl.D("crash").let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content } else null
                if (mode != null && mode != "Off") {
                    val text = buildString {
                        append("FluidTV ").append(BuildConfig.VERSION_NAME).append(" on Android ").append(android.os.Build.VERSION.RELEASE).append('\n')
                        append("Screen: ").append(ctl.scr).append(" · layers: ").append(ctl.layers.joinToString { it.t }).append('\n')
                        append(e.stackTraceToString().lines().take(40).joinToString("\n"))
                    }
                    if (mode == "To my FluidTV server") {
                        val base = ctl.D("server.url").let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }.orEmpty()
                        val tok = ctl.D("server.token").let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }.orEmpty()
                        if (base.isNotEmpty()) kotlin.concurrent.thread {
                            runCatching {
                                val c = java.net.URL("$base/api/crash").openConnection() as java.net.HttpURLConnection
                                c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 2000; c.setRequestProperty("Authorization", "Bearer $tok")
                                c.outputStream.use { it.write(text.toByteArray()) }; c.responseCode
                            }
                        }.join(2500)
                    } else java.io.File(io.github.lin8x.fluidtv.feature.Files.root(ctl), "fluidtv-crash-${System.currentTimeMillis()}.txt").writeText(text)
                }
            }
            prev?.uncaughtException(t, e)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Low-RAM boxes: drop decoded artwork first, it reloads as tiles come back on screen.
        if (level >= TRIM_MEMORY_RUNNING_LOW) repo.clearArt()
    }

    companion object { lateinit var app: FluidApp; private set }
}
