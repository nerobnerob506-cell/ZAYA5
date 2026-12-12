package com.example.soundboard

import android.app.*
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.*
import android.widget.*

class FloatingService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var bubble: FrameLayout
    private lateinit var bubbleLp: WindowManager.LayoutParams
    private var panel: View? = null
    private val handler = Handler(Looper.getMainLooper())
    private var ticks = 0
    private val licenseCheck = object : Runnable {
        override fun run() {
            // Key er meyad shesh / batil hole bubble o mic mode bondho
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
            .setContentTitle("ZAYA cholche")
            .setSmallIcon(android.R.drawable.ic_media_play).build())
        if (!License.isActive()) { stopSelf(); return }   // valid key chhara chalbe na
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

    private fun showBubble() {
        bubble = FrameLayout(this).apply {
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
        bubbleLp = lp(dp(60), dp(60)).apply { x = dp(8); y = dp(200) }
        var sx = 0; var sy = 0; var tx = 0f; var ty = 0f; var moved = false
        bubble.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = bubbleLp.x; sy = bubbleLp.y; tx = e.rawX; ty = e.rawY; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - tx).toInt(); val dy = (e.rawY - ty).toInt()
                    if (Math.abs(dx) > 10 || Math.abs(dy) > 10) moved = true
                    bubbleLp.x = sx + dx; bubbleLp.y = sy + dy
                    wm.updateViewLayout(bubble, bubbleLp)
                }
                MotionEvent.ACTION_UP -> if (!moved) togglePanel()
            }
            true
        }
        wm.addView(bubble, bubbleLp)
    }

    private fun togglePanel() {
        if (panel != null) { wm.removeView(panel); panel = null; return }
        val sounds = Store.load(this)   // khulle sob save kora sound load hoy
        val grid = GridLayout(this).apply { columnCount = 3; setPadding(dp(6), dp(4), dp(6), dp(10)) }
        if (sounds.isEmpty()) grid.addView(TextView(this).apply { text = "Kono sound nei"; setTextColor(Color.WHITE); setPadding(dp(12), dp(12), dp(12), dp(12)) })
        sounds.forEach { s -> grid.addView(item(s)) }

        val header = TextView(this).apply {
            text = "ZAYA"; setTextColor(Color.WHITE); textSize = 15f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(dp(16), dp(12), dp(16), dp(4))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glass(dpf(28))
            addView(header)
            addView(ScrollView(context).apply { addView(grid) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        val p = lp(dp(300), dp(380)).apply { x = bubbleLp.x; y = bubbleLp.y + dp(68) }
        panel = root
        wm.addView(root, p)
    }

    private fun item(s: Sound): View {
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
        col.setOnClickListener { Player.play(s.audioPath) }   // tap = sound bajbe
        return col
    }

    override fun onDestroy() {
        handler.removeCallbacks(licenseCheck)
        if (::wm.isInitialized) {
            panel?.let { wm.removeView(it) }
            if (::bubble.isInitialized) wm.removeView(bubble)
        }
        Player.stop()
        super.onDestroy()
    }
}
