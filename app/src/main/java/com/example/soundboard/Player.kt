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

    /** Floating window listens here (always called on the main thread). */
    @Volatile var onChange: (() -> Unit)? = null

    private fun setPlaying(p: String?) {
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
        setPlaying(path)
        clearTask?.let { ui.removeCallbacks(it) }
        val r = Runnable { if (playing == path) setPlaying(null) }
        clearTask = r
        ui.postDelayed(r, duration(path) + 250)
    }

    /** Tap = play. Tap the same sound again while it plays = stop. */
    fun play(path: String) {
        if (playing == path) { stop(); return }
        if (MicMode.ready) { MicMode.send("PLAY $path"); started(path); return }   // Mic mode on: goes into the game mic
        mp?.runCatching { stop(); release() }; mp = null
        mp = MediaPlayer().apply {
            setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            setDataSource(path)
            setOnCompletionListener {
                it.release()
                if (mp === it) { mp = null; if (playing == path) setPlaying(null) }
            }
            prepare(); start()
        }
        started(path)
    }

    fun stop() {
        if (MicMode.ready) MicMode.send("STOP")
        mp?.runCatching { stop(); release() }; mp = null
        clearTask?.let { ui.removeCallbacks(it) }; clearTask = null
        setPlaying(null)
    }
}
