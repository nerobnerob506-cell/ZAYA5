package com.example.soundboard

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Looper

class PolicyResult(val track: AudioTrack, val policy: Any, val audio: Any)

object PolicySetup {
    fun create(rate: Int, log: (String) -> Unit): PolicyResult {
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

        var lastErr: Throwable? = null
        for (mask in intArrayOf(AudioFormat.CHANNEL_IN_MONO, AudioFormat.CHANNEL_OUT_MONO)) {
            try {
                val fmt = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate).setChannelMask(mask).build()
                val mb = mixB.getConstructor(ruleCls).newInstance(rule)
                mixB.getMethod("setFormat", AudioFormat::class.java).invoke(mb, fmt)
                mixB.getMethod("setRouteFlags", Int::class.javaPrimitiveType).invoke(mb, 2) // ROUTE_FLAG_LOOP_BACK
                val mix = mixB.getMethod("build").invoke(mb)
                val pb = polB.getConstructor(Context::class.java).newInstance(ctx)
                polB.getMethod("setLooper", Looper::class.java).invoke(pb, Looper.getMainLooper())
                polB.getMethod("addMix", mixCls).invoke(pb, mix)
                val pol = polB.getMethod("build").invoke(pb)
                val audio = ctx.getSystemService("audio")
                val r = audio.javaClass.getMethod("registerAudioPolicy", polCls).invoke(audio, pol) as Int
                log("registerAudioPolicy (mask=" + mask + ") = " + r)
                if (r != 0) { lastErr = RuntimeException("register returned " + r); continue }
                val tr = polCls.getMethod("createAudioTrackSource", mixCls).invoke(pol, mix) as AudioTrack
                tr.play()
                log("track playing, mic inject ready")
                return PolicyResult(tr, pol, audio)
            } catch (e: Throwable) {
                lastErr = e.cause ?: e
                log("try mask=" + mask + " failed: " + android.util.Log.getStackTraceString(lastErr))
            }
        }
        throw RuntimeException("mic mix setup fail", lastErr)
    }
}
