package com.example.soundboard

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.Executors

/** App side: root server start/stop kore ar command pathay. */
object MicMode {
    var status by mutableStateOf("Off")
    val logs = mutableStateListOf<String>()
    @Volatile var ready = false
    private var proc: Process? = null
    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())

    private fun addLog(s: String) = ui.post { logs.add(s); while (logs.size > 40) logs.removeAt(0) }

    fun start(ctx: Context) {
        if (proc != null) return
        status = "Start hocche (root)..."; ready = false; logs.clear()
        val apk = ctx.applicationInfo.sourceDir
        Thread {
            try {
                val p = ProcessBuilder("su", "-c",
                    "CLASSPATH=$apk exec /system/bin/app_process /system/bin com.example.soundboard.MicServer")
                    .redirectErrorStream(true).start()
                proc = p
                p.inputStream.bufferedReader().forEachLine { line ->
                    addLog(line)
                    if (line.startsWith("READY")) { ready = true; ui.post { status = "On ✓ (game mic e jabe)" } }
                }
                p.waitFor()
            } catch (e: Throwable) { addLog("ERROR: ${e.message}") }
            ready = false; proc = null
            ui.post { status = "Off" }
        }.start()
    }

    fun stop() {
        io.execute { try { proc?.destroy() } catch (_: Throwable) {} }
    }

    fun send(cmd: String) {
        io.execute {
            try { proc?.outputStream?.apply { write((cmd + "\n").toByteArray()); flush() } }
            catch (e: Throwable) { addLog("send fail: ${e.message}") }
        }
    }
}
