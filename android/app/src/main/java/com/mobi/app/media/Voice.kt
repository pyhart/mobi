package com.mobi.app.media

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import java.io.File

/** Records a voice note to an AAC/.m4a file in the cache dir, WhatsApp style. */
class VoiceRecorder(private val ctx: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L

    val outputFile: File? get() = file

    fun start(): Boolean {
        stop()
        val out = File(ctx.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
        return try {
            val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64000)
            r.setAudioSamplingRate(44100)
            r.setOutputFile(out.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            file = out
            startedAt = System.currentTimeMillis()
            true
        } catch (e: Exception) {
            Log.w("mobivoice", "record start failed: ${e.message}")
            try { out.delete() } catch (_: Exception) {}
            recorder = null
            file = null
            false
        }
    }

    /** Stops recording and returns the recorded seconds, or 0 if nothing usable was captured. */
    fun stop(): Int {
        val r = recorder ?: return 0
        recorder = null
        val secs = ((System.currentTimeMillis() - startedAt) / 1000).toInt()
        return try {
            r.stop()
            r.release()
            secs
        } catch (e: Exception) {
            r.release()
            try { file?.delete() } catch (_: Exception) {}
            file = null
            0
        }
    }

    fun cancel() {
        val r = recorder ?: return
        recorder = null
        try { r.stop() } catch (_: Exception) {}
        r.release()
        try { file?.delete() } catch (_: Exception) {}
        file = null
    }
}

/** One shared player for voice-note bubbles; only one plays at a time. */
object VoicePlayer {
    private var player: MediaPlayer? = null
    private var playingUrl: String? = null
    private var onDone: (() -> Unit)? = null

    val currentUrl: String? get() = playingUrl

    fun toggle(url: String, onStateChange: () -> Unit) {
        if (playingUrl == url) {
            stop(); onStateChange(); return
        }
        stopInternal()
        try {
            val p = MediaPlayer()
            p.setDataSource(url)
            p.setOnCompletionListener { stop(); onStateChange() }
            p.setOnPreparedListener { it.start(); onStateChange() }
            p.prepareAsync()
            player = p
            playingUrl = url
            onDone = onStateChange
        } catch (e: Exception) {
            Log.w("mobivoice", "play failed: ${e.message}")
            stopInternal()
        }
    }

    fun stop() {
        stopInternal()
    }

    private fun stopInternal() {
        try { player?.stop() } catch (_: Exception) {}
        try { player?.release() } catch (_: Exception) {}
        player = null
        playingUrl = null
    }
}
