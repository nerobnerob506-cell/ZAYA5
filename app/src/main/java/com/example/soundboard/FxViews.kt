package com.example.soundboard

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.view.animation.LinearInterpolator

/** Light band that glides across the glass panel again and again */
internal class SheenView(ctx: Context) : View(ctx) {
    private val paint = Paint()
    private var phase = 0f
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 4200; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val x = w * (phase * 2.4f - 0.7f)
        paint.shader = LinearGradient(x, 0f, x + w * 0.35f, h * 0.6f,
            intArrayOf(0x00FFFFFF, 0x26FFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
    }
}

/** Tiny glowing fireflies trapped inside the panel: they dart around in short bursts, pause and twinkle */
internal class FireflyView(ctx: Context) : View(ctx) {
    private class Fly(var x: Float, var y: Float) {
        var vx = 0f; var vy = 0f; var tvx = 0f; var tvy = 0f; var wait = 0f
        var size = 1f; var phase = 0f; var color = 0
    }
    private val flies = ArrayList<Fly>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rnd = java.util.Random()
    private val d = ctx.resources.displayMetrics.density
    private val colors = intArrayOf(0xFFFFE9A8.toInt(), 0xFFB8F3FF.toInt(), 0xFFE9C6FF.toInt(), 0xFFFFD27A.toInt())
    private var time = 0f
    private var last = 0L
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { step(); invalidate() }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        if (flies.isEmpty() && w > 0 && h > 0) repeat(20) {
            flies += Fly(rnd.nextFloat() * w, rnd.nextFloat() * h).apply {
                size = (1.1f + rnd.nextFloat() * 1.7f) * d
                phase = rnd.nextFloat() * 6.28f
                color = colors[rnd.nextInt(colors.size)]
            }
        }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); last = System.nanoTime(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    private fun step() {
        val now = System.nanoTime()
        val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f)
        last = now; time += dt
        val w = width.toFloat(); val h = height.toFloat()
        for (f in flies) {
            f.wait -= dt
            if (f.wait <= 0f) {
                val ang = rnd.nextFloat() * 6.2832f
                val sp = if (rnd.nextFloat() < 0.25f) 0f else (35f + rnd.nextFloat() * 110f) * d
                f.tvx = kotlin.math.cos(ang) * sp; f.tvy = kotlin.math.sin(ang) * sp
                f.wait = 0.2f + rnd.nextFloat() * 0.9f
            }
            val k = (dt * 7f).coerceAtMost(1f)
            f.vx += (f.tvx - f.vx) * k; f.vy += (f.tvy - f.vy) * k
            f.x += f.vx * dt; f.y += f.vy * dt
            val m = f.size * 2f
            if (f.x < m) { f.x = m; f.vx = -f.vx; f.tvx = -f.tvx }
            else if (f.x > w - m) { f.x = w - m; f.vx = -f.vx; f.tvx = -f.tvx }
            if (f.y < m) { f.y = m; f.vy = -f.vy; f.tvy = -f.tvy }
            else if (f.y > h - m) { f.y = h - m; f.vy = -f.vy; f.tvy = -f.tvy }
        }
    }

    private fun dot(c: Canvas, f: Fly, r: Float, a: Float) {
        paint.color = (f.color and 0x00FFFFFF) or ((a.coerceIn(0f, 1f) * 255).toInt() shl 24)
        c.drawCircle(f.x, f.y, r, paint)
    }

    override fun onDraw(c: Canvas) {
        for (f in flies) {
            val tw = 0.55f + 0.45f * kotlin.math.sin(time * 3.2f + f.phase)
            dot(c, f, f.size * 4.5f, 0.07f * tw)
            dot(c, f, f.size * 2.8f, 0.16f * tw)
            dot(c, f, f.size * 1.6f, 0.35f * tw + 0.1f)
            dot(c, f, f.size, 0.5f + 0.5f * tw)
        }
    }
}

/** Atom around the bubble: three tilted orbits with electrons racing along them */
internal class AtomView(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = ctx.resources.displayMetrics.density
    private var t = 0f
    private var last = 0L
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener {
            val now = System.nanoTime()
            t += ((now - last) / 1e9f).coerceIn(0f, 0.05f); last = now
            invalidate()
        }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); last = System.nanoTime(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    private val cols = intArrayOf(0xFFB65CFF.toInt(), 0xFF38BDF8.toInt(), 0xFFF0ABFC.toInt())

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val rx = width * 0.47f; val ry = rx * 0.34f
        for (k in 0 until 3) {
            c.save()
            c.rotate(k * 60f, cx, cy)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 1f * d; paint.color = 0x30FFFFFF
            c.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, paint)
            paint.style = Paint.Style.FILL
            val ph = t * (2.0f + 0.45f * k) + k * 2.1f
            val ex = cx + rx * kotlin.math.cos(ph); val ey = cy + ry * kotlin.math.sin(ph)
            paint.color = (cols[k] and 0x00FFFFFF) or 0x2A000000; c.drawCircle(ex, ey, 6f * d, paint)
            paint.color = (cols[k] and 0x00FFFFFF) or 0x80000000.toInt(); c.drawCircle(ex, ey, 3.6f * d, paint)
            paint.color = Color.WHITE; c.drawCircle(ex, ey, 1.9f * d, paint)
            c.restore()
        }
    }
}
