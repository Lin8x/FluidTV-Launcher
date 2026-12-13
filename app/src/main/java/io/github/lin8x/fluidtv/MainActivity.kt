package io.github.lin8x.fluidtv

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.ui.FluidRoot
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val app get() = application as FluidApp
    private val ctl get() = app.ctl
    private var backDownAt = 0L
    private var panicFired = false
    private var menuDownAt = 0L
    private var pendingRt: (() -> Unit)? = null
    private var pendingImg: ((android.net.Uri?) -> Unit)? = null
    private var pendingProj: ((Int, Intent?) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // One FluidTV window at a time. Google TV can start a second one (a "home" task next to the
        // normal one, e.g. when Home and the launcher icon both open FluidTV). Both would draw the same
        // shared state, and focus requests would land in the other window: Settings or the lock showed,
        // but the remote kept moving and opening things on the home screen behind. The older one goes.
        live?.get()?.takeIf { it !== this && !it.isFinishing }?.finish()
        live = java.lang.ref.WeakReference(this)
        ctl.activity = this
        if (!ctl.ready) lifecycleScope.launch {
            ctl.start(app.store.load())
            app.live.start()
            ctl.boot(firstStart = savedInstanceState == null)
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { ctl.back() }
        })
        val rt = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) { pendingRt?.invoke(); pendingRt = null }
        ctl.askRuntime = { perms, after -> pendingRt = after; rt.launch(perms) }
        // Android's file manager (ACTION_OPEN_DOCUMENT, images only) where the TV really has one. Android TV
        // answers that intent with a stub that only says "You don't have an app that can do this", so skip the
        // stub and use ACTION_GET_CONTENT instead: that reaches any installed file manager or the photo picker.
        val pick = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri -> pendingImg?.invoke(uri); pendingImg = null }
        val pickAny = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri -> pendingImg?.invoke(uri); pendingImg = null }
        fun handled(action: String) = packageManager.queryIntentActivities(
            android.content.Intent(action).addCategory(android.content.Intent.CATEGORY_OPENABLE).setType("image/*"), 0
        ).any { it.activityInfo.packageName != "com.android.tv.frameworkpackagestubs" }
        ctl.askImage = { cb ->
            pendingImg = cb
            runCatching {
                when {
                    handled(android.content.Intent.ACTION_OPEN_DOCUMENT) -> pick.launch(arrayOf("image/*"))
                    handled(android.content.Intent.ACTION_GET_CONTENT) -> pickAny.launch("image/*")
                    else -> error("none")
                }
            }.onFailure { pendingImg = null; cb(null); ctl.toast("This TV has no file manager yet. Install one (Material Files on F-Droid works), or use your phone or a USB drive.") }
        }
        val proj = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r -> pendingProj?.invoke(r.resultCode, r.data); pendingProj = null }
        ctl.askProjection = { cb ->
            pendingProj = cb
            proj.launch(getSystemService(android.media.projection.MediaProjectionManager::class.java).createScreenCaptureIntent())
        }
        setContent { FluidRoot(ctl) }
    }

    override fun onResume() {
        super.onResume()
        if (live?.get() !== this) { live?.get()?.takeIf { !it.isFinishing }?.finish(); live = java.lang.ref.WeakReference(this) }
        ctl.activity = this
        applyWindowFlags()
        ctl.onResume()
        ctl.permReturn?.let { ctl.permReturn = null; it() }
        if (ctl.ready) { app.live.refreshBt(); io.github.lin8x.fluidtv.service.NotifListener.instance?.resync() }
    }

    override fun onPause() { super.onPause(); ctl.onPause() }

    /** Pressing Home while FluidTV is already in front goes back to the home screen, like any launcher. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) ctl.homePressed()
        ctl.handleIntent(intent)
    }

    fun applyWindowFlags() {
        // Privacy › Block screenshots and casting of FluidTV
        // "adb shell setprop debug.fluidtv.shots 1" lifts it for testing; nothing else can.
        val testing = runCatching { Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, "debug.fluidtv.shots") == "1" }.getOrDefault(false)
        if (ctl.ready && ctl.bool("noShots") && !testing) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (android.os.Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!(ctl.ready && ctl.bool("blurRecents")))
    }

    // TVs use the Back key, not the back gesture. Handling the key directly lets "hold Back" work
    // (panic shortcut, skip auto-start); a normal press still goes through ctl.back().
    @android.annotation.SuppressLint("GestureBackNavigation", "RestrictedApi")
    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (!ctl.ready) return true
        ctl.userActive()
        // Only arrow presses count as moving between tiles (Back closing a menu restores focus, it doesn't move it).
        if (e.action == KeyEvent.ACTION_DOWN && e.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT) ctl.tint.key(SystemClock.uptimeMillis())
        when (e.keyCode) {
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                // Hold Back 3 s: panic shortcut to the decoy home (if turned on). Short press: normal Back.
                if (e.action == KeyEvent.ACTION_DOWN) {
                    if (e.repeatCount == 0) { backDownAt = SystemClock.uptimeMillis(); panicFired = false }
                    else if (!panicFired && SystemClock.uptimeMillis() - backDownAt > 3000 && ctl.D("panic").b()) { panicFired = true; ctl.panic() }
                    ctl.backHeld = e.repeatCount > 0
                    return true
                }
                if (e.action == KeyEvent.ACTION_UP) {
                    ctl.backHeld = false
                    if (!panicFired) ctl.back()
                    return true
                }
            }
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BUTTON_Y -> {
                if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) menuDownAt = SystemClock.uptimeMillis()
                if (e.action == KeyEvent.ACTION_UP) ctl.menu()
                return true
            }
            KeyEvent.KEYCODE_HOME -> { if (e.action == KeyEvent.ACTION_UP) ctl.homePressed(); return true }
            KeyEvent.KEYCODE_SETTINGS -> { if (e.action == KeyEvent.ACTION_UP) ctl.openSet(); return true }
            KeyEvent.KEYCODE_NOTIFICATION -> { if (e.action == KeyEvent.ACTION_UP && !ctl.decoy) ctl.go("notif"); return true }
        }
        // Keyboard shortcuts from the mockup (handy with a keyboard or the phone remote).
        if (e.action == KeyEvent.ACTION_UP && e.isPrintingKey && ctl.layers.none { it.t in setOf("kb", "lock", "setup") } && ctl.scr != "browser") {
            when (e.keyCode) {
                KeyEvent.KEYCODE_M -> { ctl.menu(); return true }
                KeyEvent.KEYCODE_S -> { ctl.openSet(); return true }
                KeyEvent.KEYCODE_Q -> { if (!ctl.decoy && ctl.layers.isEmpty()) ctl.push("qp"); return true }
                KeyEvent.KEYCODE_N -> { if (!ctl.decoy && ctl.layers.isEmpty()) ctl.push("notif"); return true }
                KeyEvent.KEYCODE_H -> { ctl.goHome(); return true }
            }
        }
        if (ctl.interceptKey(e)) return true
        val handled = super.dispatchKeyEvent(e)
        // Nothing took a D-pad press: focus got lost in a redraw, so put it back.
        if (!handled && e.action == KeyEvent.ACTION_DOWN && e.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER) ctl.refocus++
        return handled
    }

    companion object {
        /** The one live window (see onCreate). */
        @Volatile private var live: java.lang.ref.WeakReference<MainActivity>? = null
    }
}
