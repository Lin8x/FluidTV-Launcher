package io.github.lin8x.fluidtv.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import io.github.lin8x.fluidtv.FluidApp
import io.github.lin8x.fluidtv.R
import io.github.lin8x.fluidtv.data.s
import io.github.lin8x.fluidtv.feature.Capture
import io.github.lin8x.fluidtv.feature.Files
import java.io.File
import kotlin.concurrent.thread
import kotlinx.coroutines.launch

/** Screen recording with Android's own screen capture (MediaProjection). */
class RecordService : Service() {
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var video: MediaCodec? = null
    private var audio: MediaCodec? = null
    private var rec: AudioRecord? = null
    private var muxer: MediaMuxer? = null
    @Volatile private var running = false
    private var vTrack = -1; private var aTrack = -1
    private var tracksWanted = 1; private var tracksAdded = 0
    @Volatile private var muxStarted = false
    private val lock = Object()
    private var out: File? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (i?.action == ACTION_STOP) { stopRec(); return START_NOT_STICKY }
        val code = i?.getIntExtra("code", 0) ?: 0
        @Suppress("DEPRECATION") val data = i?.getParcelableExtra<Intent>("data") ?: run { stopSelf(); return START_NOT_STICKY }
        startFg()
        val mpm = getSystemService(MediaProjectionManager::class.java)
        projection = mpm.getMediaProjection(code, data) ?: run { stopSelf(); return START_NOT_STICKY }
        projection!!.registerCallback(object : MediaProjection.Callback() { override fun onStop() { stopRec() } }, null)
        runCatching { begin() }.onFailure { FluidApp.app.ctl.toast("Recording could not start: ${it.message}"); stopRec() }
        return START_NOT_STICKY
    }

    private fun startFg() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("rec", "Screen recording", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 1, Intent(this, RecordService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "rec").setContentTitle("FluidTV is recording the screen").setSmallIcon(R.drawable.ic_launcher_fg)
            .setOngoing(true).addAction(Notification.Action.Builder(null, "Stop", stop).build()).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION) else startForeground(7, n)
    }

    private fun begin() {
        val ctl = FluidApp.app.ctl
        val dm = resources.displayMetrics
        val (w0, h0) = when (ctl.D("recQ").s("1080p")) { "720p" -> 1280 to 720; "4K" -> 3840 to 2160; else -> 1920 to 1080 }
        val scale = minOf(1f, maxOf(dm.widthPixels, dm.heightPixels).toFloat() / w0).let { if (it <= 0f) 1f else it }
        val w = ((w0 * scale).toInt() / 16) * 16; val h = ((h0 * scale).toInt() / 16) * 16
        out = File(Files.dir(ctl, "shots"), Capture.shotName("mp4", "Recording"))
        muxer = MediaMuxer(out!!.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

        val vf = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, (w * h * 30 * 0.12).toInt()); setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
        }
        video = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply { configure(vf, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE) }
        val surface = video!!.createInputSurface()

        val wantAudio = ctl.D("recAudio").s() == "TV sound" && Build.VERSION.SDK_INT >= 29 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (wantAudio) runCatching { setupAudio() }.onFailure { audio = null; rec = null }
        tracksWanted = if (audio != null) 2 else 1

        running = true
        video!!.start()
        display = projection!!.createVirtualDisplay("FluidTV", w, h, dm.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, surface, null, null)
        thread(name = "rec-video") { drain(video!!, true) }
        if (audio != null) {
            audio!!.start(); rec!!.startRecording()
            thread(name = "rec-audio-in") { feedAudio() }
            thread(name = "rec-audio") { drain(audio!!, false) }
        }
        ctl.recOn = true; ctl.recStart = System.currentTimeMillis()
    }

    @Suppress("MissingPermission")
    private fun setupAudio() {
        if (Build.VERSION.SDK_INT < 29) return
        val cfg = AudioPlaybackCaptureConfiguration.Builder(projection!!)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME).addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build()
        val fmt = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(44100).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build()
        rec = AudioRecord.Builder().setAudioFormat(fmt).setBufferSizeInBytes(AudioRecord.getMinBufferSize(44100, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT) * 4)
            .setAudioPlaybackCaptureConfig(cfg).build()
        val af = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 44100, 2).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC); setInteger(MediaFormat.KEY_BIT_RATE, 160_000)
        }
        audio = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply { configure(af, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE) }
    }

    private fun feedAudio() {
        val a = audio ?: return; val r = rec ?: return
        val buf = ByteArray(4096); val t0 = System.nanoTime()
        while (running) {
            val n = r.read(buf, 0, buf.size); if (n <= 0) continue
            val ix = runCatching { a.dequeueInputBuffer(10_000) }.getOrDefault(-1); if (ix < 0) continue
            a.getInputBuffer(ix)?.apply { clear(); put(buf, 0, n) }
            a.queueInputBuffer(ix, 0, n, (System.nanoTime() - t0) / 1000, 0)
        }
        runCatching { val ix = a.dequeueInputBuffer(10_000); if (ix >= 0) a.queueInputBuffer(ix, 0, 0, (System.nanoTime() - t0) / 1000, MediaCodec.BUFFER_FLAG_END_OF_STREAM) }
    }

    private fun drain(c: MediaCodec, isVideo: Boolean) {
        val info = MediaCodec.BufferInfo()
        while (true) {
            val ix = runCatching { c.dequeueOutputBuffer(info, 10_000) }.getOrDefault(MediaCodec.INFO_TRY_AGAIN_LATER)
            when {
                ix == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> synchronized(lock) {
                    val t = muxer!!.addTrack(c.outputFormat); if (isVideo) vTrack = t else aTrack = t
                    tracksAdded++; if (tracksAdded == tracksWanted) { muxer!!.start(); muxStarted = true; lock.notifyAll() }
                }
                ix >= 0 -> {
                    val b = c.getOutputBuffer(ix)
                    if (b != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) synchronized(lock) {
                        while (!muxStarted && running) lock.wait(100)
                        if (muxStarted) muxer!!.writeSampleData(if (isVideo) vTrack else aTrack, b, info)
                    }
                    c.releaseOutputBuffer(ix, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
                !running && isVideo -> { runCatching { c.signalEndOfInputStream() } }
            }
        }
    }

    private fun stopRec() {
        if (!running && muxer == null) { stopSelf(); return }
        running = false
        val ctl = FluidApp.app.ctl
        thread {
            runCatching { video?.signalEndOfInputStream() }
            Thread.sleep(600)
            runCatching { display?.release() }; runCatching { rec?.stop(); rec?.release() }
            runCatching { video?.stop(); video?.release() }; runCatching { audio?.stop(); audio?.release() }
            synchronized(lock) { runCatching { if (muxStarted) muxer?.stop() }; runCatching { muxer?.release() } }
            runCatching { projection?.stop() }
            muxer = null; video = null; audio = null; rec = null; display = null; projection = null
            val dur = (System.currentTimeMillis() - ctl.recStart) / 1000
            ctl.scope.launch { ctl.recOn = false; out?.let { ctl.toast("Saved ${it.name} (${dur / 60}:${"%02d".format(dur % 60)}) to Files › ${it.parentFile?.name}") } }
            stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
        }
    }

    companion object {
        const val ACTION_STOP = "io.github.lin8x.fluidtv.REC_STOP"
        fun stop(ctx: Context) { ctx.startService(Intent(ctx, RecordService::class.java).setAction(ACTION_STOP)) }
    }
}

