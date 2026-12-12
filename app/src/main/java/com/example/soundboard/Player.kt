package com.example.soundboard

import android.media.AudioAttributes
import android.media.MediaPlayer

object Player {
    private var mp: MediaPlayer? = null

    /** Speaker way: sound phone speaker e bajbe, game mic ta dhore nibe. */
    fun play(path: String) {
        if (MicMode.ready) { MicMode.send("PLAY $path"); return }   // Mic mode on: game mic e jabe
        stop()
        mp = MediaPlayer().apply {
            setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            setDataSource(path)
            setOnCompletionListener { it.release(); if (mp === it) mp = null }
            prepare(); start()
        }
    }

    fun stop() { if (MicMode.ready) MicMode.send("STOP"); mp?.runCatching { stop(); release() }; mp = null }
}
