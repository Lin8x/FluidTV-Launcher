package io.github.lin8x.fluidtv.ui

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import io.github.lin8x.fluidtv.data.b
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.feature.Capture
import io.github.lin8x.fluidtv.feature.Files
import io.github.lin8x.fluidtv.service.HomeService
import io.github.lin8x.fluidtv.service.RecordService
import kotlinx.coroutines.delay

/** Screenshot: any app through the accessibility service, otherwise FluidTV's own screen. */
fun Ctl.screenshot() {
    val svc = HomeService.instance
    if (svc != null && android.os.Build.VERSION.SDK_INT >= 30) { Capture.screenshot(svc); return }
    val act = activity ?: return
    val v = act.window.decorView
    val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
    PixelCopy.request(act.window, b, { r ->
        if (r == PixelCopy.SUCCESS) runCatching { Capture.save(b) }.onSuccess { toast("Saved ${it.name} to Files › ${it.parentFile?.name}") }
        else toast("Could not take the screenshot")
    }, Handler(Looper.getMainLooper()))
}

fun Ctl.toggleRecording() {
    if (recOn) { RecordService.stop(ctx); return }
    push("reccheck")
}

/** After "Start now": count down, then Android's own capture question, then record. */
fun Ctl.startRecording() {
    clearL()
    val go = {
        askProjection { code, data ->
            if (data == null || code != android.app.Activity.RESULT_OK) toast("Recording cancelled")
            else ctx.startForegroundService(Intent(ctx, RecordService::class.java).putExtra("code", code).putExtra("data", data))
        }
    }
    val withAudio = { if (D("recAudio").s() == "TV sound") askRuntime(arrayOf(Manifest.permission.RECORD_AUDIO)) { go() } else go() }
    if (D("recCount").b()) { toast("Recording in 3"); later(800) { toast("Recording in 2") }; later(1600) { toast("Recording in 1") }; later(2400) { withAudio() } }
    else withAudio()
}

fun Ctl.installCaptureActs() {
    acts["shot"] = { clearL(); later(350) { screenshot() } }
    acts["rec"] = { toggleRecording() }
    acts["shotsdir"] = { clearL(); filesOpen = Files.dir(this, "shots"); go("shared") }
}

@Composable
fun RecCheck() {
    val ctl = LocalCtl.current
    CardBox("Start recording?", "FluidTV will capture everything on the screen" + (if (ctl.D("recAudio").s() == "TV sound") " and the TV sound" else "") +
        ", in ${ctl.D("recQ").s()}. Android asks you to allow it next. Paid streams show as black.") {
        SRow("rc0", "Start now", def = true) { ctl.startRecording() }
        SRow("rc1", "Cancel") { ctl.pop() }
    }
}

@Composable
fun RecIndicator() {
    val ctl = LocalCtl.current
    if (!ctl.recOn) return
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    val s = ((now - ctl.recStart) / 1000).coerceAtLeast(0)
    Box(Modifier.fillMaxSize().padding(top = 24.u, start = 24.u), contentAlignment = Alignment.TopStart) {
        Row(Modifier.clip(CircleShape).background(Color(0xE0B00020)).padding(horizontal = 14.u, vertical = 6.u), horizontalArrangement = Arrangement.spacedBy(8.u), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.u).clip(CircleShape).background(Color.White)); T("REC ${s / 60}:${"%02d".format(s % 60)}", 15, 800, Color.White)
        }
    }
}
