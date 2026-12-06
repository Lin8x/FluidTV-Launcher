package io.github.lin8x.fluidtv.feature

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
import androidx.core.content.ContextCompat
import io.github.lin8x.fluidtv.FluidApp
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Screenshots and screen recording. Recording lives in RecordService. */
object Capture {
    fun shotName(ext: String, prefix: String = "Screenshot") = "$prefix ${SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date())}.$ext"

    fun save(b: Bitmap): File {
        val ctl = FluidApp.app.ctl
        val f = File(Files.dir(ctl, "shots"), shotName("png"))
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f
    }

    /** Any app, through the accessibility service (Android 11 and newer). */
    fun screenshot(svc: AccessibilityService) {
        if (Build.VERSION.SDK_INT < 30) return
        svc.takeScreenshot(Display.DEFAULT_DISPLAY, ContextCompat.getMainExecutor(svc), object : AccessibilityService.TakeScreenshotCallback {
            override fun onSuccess(r: AccessibilityService.ScreenshotResult) {
                val hb = r.hardwareBuffer
                val bmp = Bitmap.wrapHardwareBuffer(hb, r.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                hb.close()
                if (bmp != null) runCatching { save(bmp) }.onSuccess { FluidApp.app.ctl.toast("Saved ${it.name} to Files › ${it.parentFile?.name}") }
            }
            override fun onFailure(code: Int) { FluidApp.app.ctl.toast("Android did not allow the screenshot (code $code)") }
        })
    }
}
