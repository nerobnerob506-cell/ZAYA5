package com.example.soundboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer

data class Sound(val id: Long, val name: String, val audioPath: String, val picPath: String?)

object Store {
    private fun db(ctx: Context) = File(ctx.filesDir, "sounds.json")

    fun load(ctx: Context): List<Sound> {
        val f = db(ctx)
        if (!f.exists()) return emptyList()
        val a = JSONArray(f.readText())
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Sound(o.getLong("id"), o.getString("name"), o.getString("audio"),
                if (o.isNull("pic")) null else o.getString("pic"))
        }
    }

    private fun save(ctx: Context, list: List<Sound>) {
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().put("id", it.id).put("name", it.name)
                .put("audio", it.audioPath).put("pic", it.picPath ?: JSONObject.NULL))
        }
        db(ctx).writeText(a.toString())
    }

    /** Audio hole copy, video hole audio extract kore save kore. */
    fun add(ctx: Context, uri: Uri, name: String, pic: Uri?): Boolean {
        val id = System.currentTimeMillis()
        val mime = ctx.contentResolver.getType(uri) ?: ""
        val out = File(ctx.filesDir, "s$id.m4a")
        if (mime.startsWith("video/")) {
            if (!extractAudio(ctx, uri, out)) return false
        } else {
            ctx.contentResolver.openInputStream(uri)?.use { i -> out.outputStream().use { i.copyTo(it) } }
                ?: return false
        }
        var picPath: String? = null
        if (pic != null) {
            ctx.contentResolver.openInputStream(pic)?.use { s ->
                BitmapFactory.decodeStream(s)?.let { bm ->
                    val sc = Bitmap.createScaledBitmap(bm, 256, 256, true)
                    val pf = File(ctx.filesDir, "p$id.jpg")
                    pf.outputStream().use { sc.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                    picPath = pf.path
                }
            }
        }
        save(ctx, load(ctx) + Sound(id, name.ifBlank { "Sound" }, out.path, picPath))
        return true
    }

    fun delete(ctx: Context, s: Sound) {
        File(s.audioPath).delete(); s.picPath?.let { File(it).delete() }
        save(ctx, load(ctx).filter { it.id != s.id })
    }

    private fun extractAudio(ctx: Context, uri: Uri, out: File): Boolean = try {
        val ex = MediaExtractor()
        ex.setDataSource(ctx, uri, null)
        var idx = -1
        var fmt: MediaFormat? = null
        for (i in 0 until ex.trackCount) {
            val f = ex.getTrackFormat(i)
            if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { idx = i; fmt = f; break }
        }
        if (idx < 0 || fmt == null) false else {
            ex.selectTrack(idx)
            val mux = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val t = mux.addTrack(fmt)
            mux.start()
            val buf = ByteBuffer.allocate(1 shl 20)
            val info = MediaCodec.BufferInfo()
            while (true) {
                val size = ex.readSampleData(buf, 0)
                if (size < 0) break
                info.set(0, size, ex.sampleTime, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                mux.writeSampleData(t, buf, info)
                ex.advance()
            }
            mux.stop(); mux.release(); ex.release()
            true
        }
    } catch (e: Exception) { false }
}
