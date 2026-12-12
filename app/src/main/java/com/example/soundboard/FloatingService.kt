package com.example.soundboard

import android.animation.Animator
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.*
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PixelFormat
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
import android.view.animation.OvershootInterpolator
import android.widget.*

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
        if (!License.isActive()) { stopSelf(); return }
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        showBubble()
        handler.postDelayed(licenseCheck, 60_000)
    }

    private fun lp(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }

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

    private fun styleSpeaker(tv: TextView) {
        val on = Player.monitor
        tv.text = if (on) "My Speaker: ON" else "My Speaker: OFF"
        tv.background = GradientDrawable().apply {
            cornerRadius = dpf(20)
            setColor(if (on) 0x66B65CFF else 0x22FFFFFF)
            setStroke(dp(1), if (on) 0xFFB65CFF.toInt() else 0x88FFFFFF.toInt())
        }
        tv.alpha = if (on) 1f else 0.8f
    }

    private fun showBubble() {
        val core = dp(60)
        val box = dp(96)
        bubble = FrameLayout(this)
        bubble.addView(AtomView(this), FrameLayout.LayoutParams(box, box, Gravity.CENTER))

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
        val sounds = Store.load(this)
        itemViews.clear()

        val grid = GridLayout(this).apply { columnCount = 3; setPadding(dp(6), dp(4), dp(6), dp(10)) }
        if (sounds.isEmpty()) grid.addView(TextView(this).apply {
            text = "No sounds yet"; setTextColor(Color.WHITE); setPadding(dp(12), dp(12), dp(12), dp(12))
        })
        sounds.forEachIndexed { i, s ->
            val h = item(s)
            itemViews[s.audioPath] = h
            grid.addView(h.col)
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
            setOnClickListener { closePanel() }
            setOnLongClickListener {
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
        val speaker = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 11f; gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(dp(12), dp(6), dp(12), dp(6))
            styleSpeaker(this)
            setOnClickListener { Player.setMonitor(!Player.monitor); styleSpeaker(this) }
            pressFeedback(0.92f)
        }
        val footer = TextView(this).apply {
            text = "©Zayan_tiktok: niyomarco"; setTextColor(Color.WHITE); alpha = 0.4f; textSize = 10f
            gravity = Gravity.CENTER; setPadding(dp(8), dp(4), dp(8), dp(8))
            setOnClickListener { openTikTok() }
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(header)
            addView(speaker, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(16); bottomMargin = dp(4) })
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
        col.setOnClickListener { Player.play(s.audioPath) }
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
