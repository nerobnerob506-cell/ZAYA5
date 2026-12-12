package com.example.soundboard

import android.animation.Animator
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.*
import android.view.animation.AccelerateInterpolator
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.*

/** Light band that glides across the glass panel again and again */
private class SheenView(ctx: Context) : View(ctx) {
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
private class FireflyView(ctx: Context) : View(ctx) {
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
                // new dart: a quick burst in a random direction, sometimes a short rest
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
private class AtomView(ctx: Context) : View(ctx) {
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

class FloatingService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var bubble: FrameLayout
    private lateinit var bubbleLp: WindowManager.LayoutParams
    private var panel: View? = null
    private var panelClosing = false
    private val handler = Handler(Looper.getMainLooper())
    private val animators = mutableListOf<Animator>()
    private val itemViews = HashMap<String, ItemHolder>()
    private var ticks = 0

    private class ItemHolder(val col: View, val ring: FrameLayout, val label: TextView) {
        var pulse: Animator? = null
    }

    private val licenseCheck = object : Runnable {
        override fun run() {
            // Key expired / revoked: close bubble and mic mode
            if (!License.isActive()) { MicMode.stop(); stopSelf(); return }
            if (++ticks % 10 == 0) License.recheckAsync(this@FloatingService)
            handler.postDelayed(this, 60_000)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun dpf(v: Int) = v * resources.displayMetrics.density

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("sb", "ZAYA", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "sb")
            .setContentTitle("ZAYA is running")
            .setSmallIcon(android.R.drawable.ic_media_play).build())
        if (!License.isActive()) { stopSelf(); return }   // no valid key = no bubble
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        showBubble()
        handler.postDelayed(licenseCheck, 60_000)
    }

    private fun lp(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }

    /** Glass look: dark translucent base + white shine gradient + bright edge */
    private fun glass(radius: Float, oval: Boolean = false): LayerDrawable {
        fun shape() = GradientDrawable().apply {
            if (oval) this.shape = GradientDrawable.OVAL else cornerRadius = radius
        }
        val base = shape().apply { setColor(0xB3101428.toInt()) }
        val shine = shape().apply {
            orientation = GradientDrawable.Orientation.TL_BR
            colors = intArrayOf(0x40FFFFFF, 0x0DFFFFFF, 0x26FFFFFF)
            setStroke(dp(1), 0x99FFFFFF.toInt())
        }
        return LayerDrawable(arrayOf(base, shine))
    }

    /** Squish on touch, bounce back on release. Does not eat the touch, so scrolling and clicks still work. */
    private fun View.pressFeedback(down: Float = 0.88f) {
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(down).scaleY(down)
                    .setDuration(90).setInterpolator(DecelerateInterpolator()).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f)
                    .setDuration(300).setInterpolator(OvershootInterpolator(3f)).start()
            }
            false
        }
    }

    private fun openTikTok() {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Config.TIKTOK_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun showBubble() {
        val core = dp(60)
        val box = dp(96)
        bubble = FrameLayout(this)
        bubble.addView(AtomView(this), FrameLayout.LayoutParams(box, box, Gravity.CENTER))

        // Pulse ring behind the bubble
        val ring = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(0); setStroke(dp(2), 0xCCB65CFF.toInt())
            }
        }
        bubble.addView(ring, FrameLayout.LayoutParams(core, core, Gravity.CENTER))

        val body = FrameLayout(this).apply {
            background = glass(0f, oval = true)
            setPadding(dp(5), dp(5), dp(5), dp(5))
            val img = ImageView(context).apply {
                setImageResource(R.drawable.logo)
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(v: View, o: android.graphics.Outline) { o.setOval(0, 0, v.width, v.height) }
                }
                clipToOutline = true
            }
            addView(img, FrameLayout.LayoutParams(dp(50), dp(50)))
            elevation = dpf(6)
        }
        bubble.addView(body, FrameLayout.LayoutParams(core, core, Gravity.CENTER))

        // Idle animations: expanding ring + gentle breathing
        animators += ObjectAnimator.ofPropertyValuesHolder(ring,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.45f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.45f),
            PropertyValuesHolder.ofFloat(View.ALPHA, 0.85f, 0f)).apply {
            duration = 1900; repeatCount = ValueAnimator.INFINITE; interpolator = DecelerateInterpolator(); start()
        }
        animators += ObjectAnimator.ofPropertyValuesHolder(body,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.07f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.07f)).apply {
            duration = 1500; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator(); start()
        }

        bubbleLp = lp(box, box).apply { x = dp(4); y = dp(190) }
        var sx = 0; var sy = 0; var tx = 0f; var ty = 0f; var moved = false
        bubble.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    sx = bubbleLp.x; sy = bubbleLp.y; tx = e.rawX; ty = e.rawY; moved = false
                    body.animate().scaleX(0.86f).scaleY(0.86f).setDuration(90).start()
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - tx).toInt(); val dy = (e.rawY - ty).toInt()
                    if (Math.abs(dx) > 10 || Math.abs(dy) > 10) moved = true
                    bubbleLp.x = sx + dx; bubbleLp.y = sy + dy
                    wm.updateViewLayout(bubble, bubbleLp)
                }
                MotionEvent.ACTION_UP -> {
                    body.animate().scaleX(1f).scaleY(1f).setDuration(300).setInterpolator(OvershootInterpolator(3f)).start()
                    if (!moved) togglePanel()
                }
                MotionEvent.ACTION_CANCEL ->
                    body.animate().scaleX(1f).scaleY(1f).setDuration(200).start()
            }
            true
        }
        wm.addView(bubble, bubbleLp)

        // Pop-in entrance
        bubble.scaleX = 0f; bubble.scaleY = 0f
        bubble.animate().scaleX(1f).scaleY(1f).setDuration(520).setInterpolator(OvershootInterpolator(2.2f)).start()
    }

    private fun togglePanel() { if (panel != null) closePanel() else openPanel() }

    private fun closePanel() {
        val p = panel ?: return
        if (panelClosing) return
        panelClosing = true
        Player.onChange = null
        p.animate().alpha(0f).scaleX(0.7f).scaleY(0.7f).setDuration(170).setInterpolator(AccelerateInterpolator())
            .withEndAction {
                runCatching { wm.removeView(p) }
                if (panel === p) panel = null
                panelClosing = false
                itemViews.values.forEach { it.pulse?.cancel() }
                itemViews.clear()
            }.start()
    }

    private fun openPanel() {
        val sounds = Store.load(this)   // always loads the latest saved sounds
        itemViews.clear()

        val grid = GridLayout(this).apply { columnCount = 3; setPadding(dp(6), dp(4), dp(6), dp(10)) }
        if (sounds.isEmpty()) grid.addView(TextView(this).apply {
            text = "No sounds yet"; setTextColor(Color.WHITE); setPadding(dp(12), dp(12), dp(12), dp(12))
        })
        sounds.forEachIndexed { i, s ->
            val h = item(s)
            itemViews[s.audioPath] = h
            grid.addView(h.col)
            // Staggered pop-in
            h.col.alpha = 0f; h.col.scaleX = 0.5f; h.col.scaleY = 0.5f; h.col.translationY = dpf(16)
            h.col.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                .setStartDelay(110L + (i * 30L).coerceAtMost(600L)).setDuration(360)
                .setInterpolator(OvershootInterpolator(1.7f)).start()
        }

        val title = TextView(this).apply {
            text = "ZAYA"; setTextColor(Color.WHITE); textSize = 15f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        val tiktok = TextView(this).apply {
            text = "♪ TikTok"; setTextColor(Color.WHITE); textSize = 11f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(dp(11), dp(5), dp(11), dp(5))
            background = GradientDrawable().apply {
                cornerRadius = dpf(20); setColor(0x446A2BFF); setStroke(dp(1), 0x88FFFFFF.toInt())
            }
            setOnClickListener { openTikTok() }
            pressFeedback(0.9f)
        }
        val close = TextView(this).apply {
            text = "\u2715"; setTextColor(0xE6FFFFFF.toInt()); textSize = 13f; gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(0x33FFFFFF); setStroke(dp(1), 0x88FFFFFF.toInt())
            }
            setOnClickListener { closePanel() }                       // tap = close the panel
            setOnLongClickListener {                                  // long press = close the floating window completely
                Toast.makeText(context, "Floating closed", Toast.LENGTH_SHORT).show()
                stopSelf(); true
            }
            pressFeedback(0.82f)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(12), dp(4))
            addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(tiktok)
            addView(close, LinearLayout.LayoutParams(dp(28), dp(28)).apply { leftMargin = dp(8) })
        }
        val footer = TextView(this).apply {
            text = "©Zayan_tiktok: niyomarco"; setTextColor(Color.WHITE); alpha = 0.4f; textSize = 10f
            gravity = Gravity.CENTER; setPadding(dp(8), dp(4), dp(8), dp(8))
            setOnClickListener { openTikTok() }
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(header)
            addView(ScrollView(context).apply { addView(grid) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(footer)
        }
        val root = FrameLayout(this).apply {
            background = glass(dpf(28))
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: android.graphics.Outline) { o.setRoundRect(0, 0, v.width, v.height, dpf(28)) }
            }
            clipToOutline = true
            addView(FireflyView(context), FrameLayout.LayoutParams(-1, -1))
            addView(content, FrameLayout.LayoutParams(-1, -1))
            addView(SheenView(context), FrameLayout.LayoutParams(-1, -1))
        }

        val p = lp(dp(300), dp(400)).apply { x = bubbleLp.x; y = bubbleLp.y + dp(88) }
        panel = root
        wm.addView(root, p)

        // Panel grows out of the bubble with a little overshoot
        root.pivotX = dpf(30); root.pivotY = 0f
        root.alpha = 0f; root.scaleX = 0.5f; root.scaleY = 0.5f
        root.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(340)
            .setInterpolator(OvershootInterpolator(1.3f)).start()

        Player.onChange = { refreshPlaying() }
        refreshPlaying()
    }

    private fun refreshPlaying() {
        itemViews.forEach { (path, h) -> styleItem(h, Player.playing == path) }
    }

    private fun styleItem(h: ItemHolder, playing: Boolean) {
        (h.ring.background as GradientDrawable).setStroke(
            dp(if (playing) 2 else 1), if (playing) 0xFFB65CFF.toInt() else 0xAAFFFFFF.toInt())
        h.label.setTextColor(if (playing) 0xFFE9D5FF.toInt() else Color.WHITE)
        h.pulse?.cancel(); h.pulse = null
        if (playing) {
            h.pulse = ObjectAnimator.ofPropertyValuesHolder(h.ring,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.14f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.14f)).apply {
                duration = 520; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
                interpolator = AccelerateDecelerateInterpolator(); start()
            }
        } else { h.ring.scaleX = 1f; h.ring.scaleY = 1f }
    }

    private fun item(s: Sound): ItemHolder {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            layoutParams = GridLayout.LayoutParams().apply { width = dp(92); height = dp(104) }
        }
        val ring = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(0x22FFFFFF); setStroke(dp(1), 0xAAFFFFFF.toInt())
            }
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }
        val img = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: android.graphics.Outline) { o.setOval(0, 0, v.width, v.height) }
            }
            clipToOutline = true
            val bm = s.picPath?.let { BitmapFactory.decodeFile(it) }
            if (bm != null) setImageBitmap(bm) else setImageResource(R.drawable.logo)
        }
        ring.addView(img, FrameLayout.LayoutParams(dp(54), dp(54)))
        val tv = TextView(this).apply {
            text = s.name; setTextColor(Color.WHITE); textSize = 11f
            gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(4), dp(4), dp(4), 0)
        }
        col.addView(ring, LinearLayout.LayoutParams(dp(60), dp(60))); col.addView(tv)
        col.setOnClickListener { Player.play(s.audioPath) }   // tap = play, tap again = stop
        col.pressFeedback()
        return ItemHolder(col, ring, tv)
    }

    override fun onDestroy() {
        handler.removeCallbacks(licenseCheck)
        Player.onChange = null
        animators.forEach { it.cancel() }; animators.clear()
        itemViews.values.forEach { it.pulse?.cancel() }; itemViews.clear()
        if (::wm.isInitialized) {
            panel?.let { runCatching { wm.removeView(it) } }
            if (::bubble.isInitialized) runCatching { wm.removeView(bubble) }
        }
        Player.stop()
        super.onDestroy()
    }
}
