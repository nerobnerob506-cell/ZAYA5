package com.example.soundboard

import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object Player {
    private var mp: MediaPlayer? = null
    private val ui = Handler(Looper.getMainLooper())
    private val durations = HashMap<String, Long>()
    private var clearTask: Runnable? = null

    /** Path of the sound that is playing right now (null = nothing). UI reads this to animate. */
    var playing by mutableStateOf<String?>(null)
        private set

    /** "My Speaker": when on (and Mic mode is on), sounds also play on this phone while going into the game mic. */
    @Volatile var monitor = false
        private set

    /** Floating window listens here (always called on the main thread). */
    @Volatile var onChange: (() -> Unit)? = null

    private fun publish(p: String?) {
        val apply = Runnable { playing = p; onChange?.invoke() }
        if (Looper.myLooper() == Looper.getMainLooper()) apply.run() else ui.post(apply)
    }

    private fun duration(path: String): Long = durations.getOrPut(path) {
        runCatching {
            val r = MediaMetadataRetriever()
            r.setDataSource(path)
            val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 5000L
            r.release()
            d
        }.getOrDefault(5000L)
    }

    private fun started(path: String) {
        publish(path)
        clearTask?.let { ui.removeCallbacks(it) }
        val r = Runnable { if (playing == path) publish(null) }
        clearTask = r
        ui.postDelayed(r, duration(path) + 250)
    }

    /** Plays the sound on this phone (speaker / earphone). */
    private fun startLocal(path: String) {
        mp = MediaPlayer().apply {
            setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            setDataSource(path)
            setOnCompletionListener {
                it.release()
                if (mp === it) { mp = null; if (playing == path) publish(null) }
            }
            prepare(); start()
        }
    }

    /** My Speaker on/off. Turning it off while Mic mode is on silences the local sound right away. */
    fun setMonitor(on: Boolean) {
        monitor = on
        if (!on && MicMode.ready) { mp?.runCatching { stop(); release() }; mp = null }
    }

    /** Tap = play. Tap the same sound again while it plays = stop. */
    fun play(path: String) {
        if (playing == path) { stop(); return }
        mp?.runCatching { stop(); release() }; mp = null
        if (MicMode.ready) {
            MicMode.send("PLAY $path")                          // Mic mode on: goes into the game mic
            if (monitor) runCatching { startLocal(path) }       // My Speaker on: you hear it too
            started(path)
            return
        }
        startLocal(path)
        started(path)
    }

    fun stop() {
        if (MicMode.ready) MicMode.send("STOP")
        mp?.runCatching { stop(); release() }; mp = null
        clearTask?.let { ui.removeCallbacks(it) }; clearTask = null
        publish(null)
    }
}
