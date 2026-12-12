package com.example.soundboard

import android.content.Context
import android.media.*
import android.os.Looper
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.system.exitProcess

/**
 * Root (uid 0) process e chole: app_process diye start hoy.
 * Game er mic input ke replace kore soundboard er sound dhukay (AudioPolicy dynamic mix, recorder injection).
 * App er sathe stdin/stdout diye kotha bole: PLAY <path> | STOP | QUIT
 */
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
        try { setup() } catch (e: Throwable) {
            log("ERROR setup: " + android.util.Log.getStackTraceString(e)); exitProcess(1)
        }
        log("READY")
        Thread { readCommands() }.start()
        Looper.loop()
    }

    private fun setup() {
        val atCls = Class.forName("android.app.ActivityThread")
        val at = atCls.getMethod("systemMain").invoke(null)
        val ctx = atCls.getMethod("getSystemContext").invoke(at) as Context
        log("context ok")

        val ruleCls = Class.forName("android.media.audiopolicy.AudioMixingRule")
        val ruleB = Class.forName("android.media.audiopolicy.AudioMixingRule\$Builder")
        val mixCls = Class.forName("android.media.audiopolicy.AudioMix")
        val mixB = Class.forName("android.media.audiopolicy.AudioMix\$Builder")
        val polCls = Class.forName("android.media.audiopolicy.AudioPolicy")
        val polB = Class.forName("android.media.audiopolicy.AudioPolicy\$Builder")

        val presetRule = try { ruleCls.getField("RULE_MATCH_ATTRIBUTE_CAPTURE_PRESET").getInt(null) } catch (e: Throwable) { 2 }
        val rb = ruleB.getConstructor().newInstance()
        val addRule = ruleB.getMethod("addMixRule", Int::class.javaPrimitiveType, Any::class.java)
        val abB = AudioAttributes.Builder::class.java
        // MIC, CAMCORDER, VOICE_RECOGNITION, VOICE_COMMUNICATION, UNPROCESSED
        for (preset in intArrayOf(1, 5, 6, 7, 9)) {
            val b = AudioAttributes.Builder()
            try { abB.getMethod("setCapturePreset", Int::class.javaPrimitiveType).invoke(b, preset) }
            catch (e: NoSuchMethodException) { abB.getMethod("setInternalCapturePreset", Int::class.javaPrimitiveType).invoke(b, preset) }
            addRule.invoke(rb, presetRule, b.build())
        }
        val rule = ruleB.getMethod("build").invoke(rb)
        log("rule ok")

        var mix: Any? = null
        var lastErr: Throwable? = null
        for (mask in intArrayOf(AudioFormat.CHANNEL_IN_MONO, AudioFormat.CHANNEL_OUT_MONO)) {
            try {
                val fmt = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE).setChannelMask(mask).build()
                val mb = mixB.getConstructor(ruleCls).newInstance(rule)
                mixB.getMethod("setFormat", AudioFormat::class.java).invoke(mb, fmt)
                mixB.getMethod("setRouteFlags", Int::class.javaPrimitiveType).invoke(mb, 1) // ROUTE_FLAG_RENDER
                mix = mixB.getMethod("build").invoke(mb)
                val pb = polB.getConstructor(Context::class.java).newInstance(ctx)
                polB.getMethod("setLooper", Looper::class.java).invoke(pb, Looper.getMainLooper())
                polB.getMethod("addMix", mixCls).invoke(pb, mix)
                val pol = polB.getMethod("build").invoke(pb)
                val audio = ctx.getSystemService("audio")
                val r = audio.javaClass.getMethod("registerAudioPolicy", polCls).invoke(audio, pol) as Int
                log("registerAudioPolicy (mask=$mask) = $r")
                if (r != 0) { lastErr = RuntimeException("register returned $r"); continue }
                track = polCls.getMethod("createAudioTrackSource", mixCls).invoke(pol, mix) as AudioTrack
                track!!.play()
                policy = pol; am = audio
                lastErr = null
                break
            } catch (e: Throwable) {
                lastErr = e.cause ?: e
                log("try mask=$mask failed: " + android.util.Log.getStackTraceString(lastErr))
            }
        }
        if (lastErr != null || track == null) throw RuntimeException("mic mix setup fail", lastErr)
        log("track playing, mic inject ready")
        Runtime.getRuntime().addShutdownHook(Thread { cleanup() })
    }

    private fun cleanup() {
        try { track?.stop(); track?.release() } catch (_: Throwable) {}
        try { am!!.javaClass.getMethod("unregisterAudioPolicy",
            Class.forName("android.media.audiopolicy.AudioPolicy")).invoke(am, policy) } catch (_: Throwable) {}
    }

    private fun readCommands() {
        val r = System.`in`.bufferedReader()
        while (true) {
            val line = r.readLine() ?: break   // app bondho hole EOF -> server bondho
            when {
                line.startsWith("PLAY ") -> play(line.substring(5).trim())
                line == "STOP" -> { gen++ ; track?.let { try { it.pause(); it.flush(); it.play() } catch (_: Throwable) {} } }
                line == "QUIT" -> break
            }
        }
        cleanup(); exitProcess(0)
    }

    private fun play(path: String) {
        val my = ++gen
        worker?.join(300)
        worker = Thread {
            try {
                val pcm = cache.getOrPut(path) { decode(path) }
                val t = track ?: return@Thread
                var off = 0
                while (off < pcm.size && gen == my) {
                    val n = minOf(960, pcm.size - off)
                    t.write(pcm, off, n); off += n
                }
                log("played ${pcm.size} samples")
            } catch (e: Throwable) { log("ERROR play: " + android.util.Log.getStackTraceString(e)) }
        }.also { it.start() }
    }

    /** Kono format theke 48kHz mono 16-bit PCM */
    private fun decode(path: String): ShortArray {
        val ex = MediaExtractor(); ex.setDataSource(path)
        var idx = -1; var fmt: MediaFormat? = null
        for (i in 0 until ex.trackCount) {
            val f = ex.getTrackFormat(i)
            if (f.getString(MediaFormat.KEY_MIME)!!.startsWith("audio/")) { idx = i; fmt = f; break }
        }
        require(idx >= 0 && fmt != null) { "audio track nei" }
        ex.selectTrack(idx)
        val codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(fmt, null, null, 0); codec.start()
        val info = MediaCodec.BufferInfo()
        val pcm = ByteArrayOutputStream()
        var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var inDone = false; var outDone = false
        while (!outDone) {
            if (!inDone) {
                val i = codec.dequeueInputBuffer(10000)
                if (i >= 0) {
                    val b = codec.getInputBuffer(i)!!
                    val n = ex.readSampleData(b, 0)
                    if (n < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                    else { codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                }
            }
            val o = codec.dequeueOutputBuffer(info, 10000)
            if (o >= 0) {
                val b = codec.getOutputBuffer(o)!!
                val arr = ByteArray(info.size); b.position(info.offset); b.get(arr); pcm.write(arr)
                codec.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
            } else if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val nf = codec.outputFormat
                rate = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE); ch = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            }
        }
        codec.stop(); codec.release(); ex.release()
        val sb = ByteBuffer.wrap(pcm.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val all = ShortArray(sb.remaining()); sb.get(all)
        val frames = all.size / ch
        val mono = ShortArray(frames) { f -> var s = 0; for (c in 0 until ch) s += all[f * ch + c]; (s / ch).toShort() }
        if (rate == RATE) return mono
        val outLen = (frames.toLong() * RATE / rate).toInt()
        return ShortArray(outLen) {
            val pos = it.toDouble() * rate / RATE
            val i0 = pos.toInt(); val i1 = minOf(i0 + 1, frames - 1); val fr = pos - i0
            (mono[i0] * (1 - fr) + mono[i1] * fr).toInt().toShort()
        }
    }
}
