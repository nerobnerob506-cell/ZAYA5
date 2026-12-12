package com.example.soundboard

import android.media.AudioTrack
import android.os.Looper
import kotlin.system.exitProcess

/** Root process e chole (app_process). Commands: PLAY <path> / STOP / QUIT */
object MicServer {
    private const val RATE = 48000
    private var track: AudioTrack? = null
    private var policy: Any? = null
    private var am: Any? = null
    @Volatile private var gen = 0
    private var worker: Thread? = null
    private val cache = HashMap<String, ShortArray>()

    private fun log(s: String) { println(s); System.out.flush() }

    @JvmStatic
    fun main(args: Array<String>) {
        Looper.prepareMainLooper()
        try {
            val r = PolicySetup.create(RATE) { log(it) }
            track = r.track; policy = r.policy; am = r.audio
        } catch (e: Throwable) {
            log("ERROR setup: " + android.util.Log.getStackTraceString(e)); exitProcess(1)
        }
        Runtime.getRuntime().addShutdownHook(Thread { cleanup() })
        log("READY")
        Thread { readCommands() }.start()
        Looper.loop()
    }

    private fun cleanup() {
        try { track?.stop(); track?.release() } catch (_: Throwable) {}
        try { am!!.javaClass.getMethod("unregisterAudioPolicy",
            Class.forName("android.media.audiopolicy.AudioPolicy")).invoke(am, policy) } catch (_: Throwable) {}
    }

    private fun readCommands() {
        val r = System.`in`.bufferedReader()
        while (true) {
            val line = r.readLine() ?: break
            if (line.startsWith("PLAY ")) play(line.substring(5).trim())
            else if (line == "STOP") { gen++ }
            else if (line == "QUIT") break
        }
        cleanup(); exitProcess(0)
    }

    private fun play(path: String) {
        val my = ++gen
        worker?.join(300)
        val w = Thread { playPcm(path, my) }
        worker = w
        w.start()
    }

    private fun playPcm(path: String, my: Int) {
        try {
            val pcm = cache.getOrPut(path) { decodeAudio(path, RATE) }
            val t = track ?: return
            var off = 0
            while (off != pcm.size) {
                if (gen != my) break
                val n = minOf(960, pcm.size - off)
                t.write(pcm, off, n)
                off += n
            }
            log("played " + pcm.size + " samples")
        } catch (e: Throwable) {
            log("ERROR play: " + android.util.Log.getStackTraceString(e))
        }
    }
}
