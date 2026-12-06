package io.github.lin8x.fluidtv.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import io.github.lin8x.fluidtv.FluidApp
import io.github.lin8x.fluidtv.MainActivity
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.ui.escapeHome
import io.github.lin8x.fluidtv.feature.Capture

/**
 * Google TV keeps its own launcher on the Home button and hides the "default home app" choice.
 * This service takes the Home button back: it catches the Home key, and if the stock launcher
 * still comes to the front, it brings FluidTV forward instead. It never reads screen content.
 * It also powers "Hold Menu for 2 seconds" for screenshots inside any app.
 */
class HomeService : AccessibilityService() {
    private var menuDown = 0L
    private var menuFired = false
    private var lastOpen = 0L
    private var homeDown = false
    private var escaped = false
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val escape = Runnable { if (homeDown) { escaped = true; runCatching { FluidApp.app.ctl.escapeHome() } } }

    override fun onServiceConnected() { instance = this; if (io.github.lin8x.fluidtv.BuildConfig.DEBUG) registerTestKeys() }
    override fun onDestroy() { if (instance === this) instance = null; testKeys?.let { runCatching { unregisterReceiver(it) } }; super.onDestroy() }

    private var testKeys: android.content.BroadcastReceiver? = null

    /**
     * Debug builds only: replays a held key through onKeyEvent, because emulators can't hold a
     * remote button for 5 seconds. adb shell am broadcast -p io.github.lin8x.fluidtv.debug
     * -a io.github.lin8x.fluidtv.TEST_KEY --ei code 3 --ei hold 6000
     */
    private fun registerTestKeys() {
        val r = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, i: Intent) {
                val code = i.getIntExtra("code", KeyEvent.KEYCODE_HOME); val hold = i.getIntExtra("hold", 0).toLong()
                val t = SystemClock.uptimeMillis()
                onKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
                main.postDelayed({ onKeyEvent(KeyEvent(t, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0)) }, hold)
            }
        }
        testKeys = r
        androidx.core.content.ContextCompat.registerReceiver(this, r, android.content.IntentFilter("io.github.lin8x.fluidtv.TEST_KEY"), androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
    }
    override fun onInterrupt() {}

    private fun enabled(): Boolean {
        val c = runCatching { FluidApp.app.ctl }.getOrNull() ?: return true
        if (runCatching { c.D("homePaused").b() }.getOrDefault(false)) return false
        val m = runCatching { c.D("home").s("Both") }.getOrDefault("Both")
        return m == "Both" || m == "Accessibility"
    }

    override fun onKeyEvent(e: KeyEvent): Boolean {
        when (e.keyCode) {
            KeyEvent.KEYCODE_HOME -> if (enabled()) {
                // Hold Home 5 seconds: the way out if something goes wrong. FluidTV lets go of the
                // Home button and opens the TV's own home screen.
                if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) { homeDown = true; escaped = false; main.postDelayed(escape, ESCAPE_MS) }
                if (e.action == KeyEvent.ACTION_UP) { homeDown = false; main.removeCallbacks(escape); if (!escaped) openFluid() }
                return true
            }
            KeyEvent.KEYCODE_MENU -> {
                val short = runCatching { FluidApp.app.ctl.D("recShort").s() }.getOrDefault("")
                if (short != "Hold Menu for 2 seconds") return false
                if (e.action == KeyEvent.ACTION_DOWN) {
                    if (e.repeatCount == 0) { menuDown = SystemClock.uptimeMillis(); menuFired = false }
                    else if (!menuFired && SystemClock.uptimeMillis() - menuDown > 2000) { menuFired = true; Capture.screenshot(this) }
                    return menuFired
                }
                if (e.action == KeyEvent.ACTION_UP && menuFired) return true
            }
        }
        return false
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || !enabled()) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg in STOCK && SystemClock.uptimeMillis() - lastOpen > 1500) openFluid()
    }

    private fun openFluid() {
        lastOpen = SystemClock.uptimeMillis()
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            .setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
    }

    fun back() = performGlobalAction(GLOBAL_ACTION_BACK)
    fun home() = performGlobalAction(GLOBAL_ACTION_HOME)

    companion object {
        @Volatile var instance: HomeService? = null
        const val ESCAPE_MS = 5000L
        /** Stock TV launchers that FluidTV steps in front of. */
        val STOCK = setOf(
            "com.google.android.apps.tv.launcherx", "com.google.android.tvlauncher", "com.google.android.leanbacklauncher",
            "com.android.tv.launcher", "com.amazon.tv.launcher", "com.mitv.tvhome", "com.droidlogic.mboxlauncher",
        )
        fun canScreenshot() = Build.VERSION.SDK_INT >= 30 && instance != null
    }
}
