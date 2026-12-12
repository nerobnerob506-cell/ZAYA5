package com.example.soundboard

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Kono format theke mono 16-bit PCM (outRate Hz) */
fun decodeAudio(path: String, outRate: Int): ShortArray {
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
    if (rate == outRate) return mono
    val outLen = (frames.toLong() * outRate / rate).toInt()
    return ShortArray(outLen) {
        val pos = it.toDouble() * rate / outRate
        val i0 = pos.toInt(); val i1 = minOf(i0 + 1, frames - 1); val fr = pos - i0
        (mono[i0] * (1 - fr) + mono[i1] * fr).toInt().toShort()
    }
}
