package com.nyx.floatingai

import android.app.*
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.util.TypedValue
import android.view.*
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat

class BubbleService : Service() {

    private lateinit var wm: WindowManager
    private var bubbleView: View? = null
    private var panelView: View? = null
    private lateinit var bubbleParams: WindowManager.LayoutParams

    private var menuOpen = false
    private val menuViews = mutableListOf<View>()
    private var isHidden = false

    override fun onCreate() {
        super.onCreate()
        startForegroundCompat()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        addBubble()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        closeMenu()
        bubbleView?.let { runCatching { wm.removeView(it) } }
        panelView?.let { runCatching { wm.removeView(it) } }
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun overlayType() =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            WindowManager.LayoutParams.TYPE_PHONE

    private fun addBubble() {
        val inflater = LayoutInflater.from(this)
        val view = inflater.inflate(R.layout.layout_bubble, null)
        bubbleView = view

        bubbleParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        bubbleParams.gravity = Gravity.TOP or Gravity.START
        bubbleParams.x = 800
        bubbleParams.y = 400

        wm.addView(view, bubbleParams)

        var downX = 0f; var downY = 0f
        var startX = 0; var startY = 0
        var moved = false

        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    if (menuOpen) closeMenu()
                    downX = event.rawX; downY = event.rawY
                    startX = bubbleParams.x; startY = bubbleParams.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (kotlin.math.abs(dx) > 8 || kotlin.math.abs(dy) > 8) moved = true
                    bubbleParams.x = startX + dx
                    bubbleParams.y = startY + dy
                    wm.updateViewLayout(v, bubbleParams)
                    repositionMenuIfOpen()
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        if (isHidden) {
                            isHidden = false
                            v.alpha = 1f
                        } else {
                            toggleMenu()
                        }
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun actionButton(emoji: String): TextView {
        val size = dp(48)
        val tv = TextView(this)
        tv.text = emoji
        tv.textSize = 20f
        tv.gravity = Gravity.CENTER
        tv.layoutParams = ViewGroup.LayoutParams(size, size)
        val bg = GradientDrawable()
        bg.shape = GradientDrawable.OVAL
        bg.setColor(Color.WHITE)
        tv.background = bg
        tv.elevation = dp(6).toFloat()
        return tv
    }

    private fun menuParamsFor(index: Int, above: Boolean): WindowManager.LayoutParams {
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        p.gravity = Gravity.TOP or Gravity.START
        val gap = dp(60)
        p.x = bubbleParams.x + dp(4)
        p.y = if (above) bubbleParams.y - gap * (index + 1)
              else bubbleParams.y + dp(60) + gap * index
        return p
    }

    private fun toggleMenu() {
        if (menuOpen) { closeMenu(); return }

        val screenHeight = resources.displayMetrics.heightPixels
        val above = bubbleParams.y > screenHeight / 2

        val search = actionButton("🔎")
        val hide = actionButton("🙈")
        val quit = actionButton("❌")

        val items = listOf(search, hide, quit)
        items.forEachIndexed { i, v ->
            wm.addView(v, menuParamsFor(i, above))
            menuViews.add(v)
        }

        search.setOnClickListener { closeMenu(); togglePanel() }
        hide.setOnClickListener {
            closeMenu()
            isHidden = true
            bubbleView?.alpha = 0.35f
        }
        quit.setOnClickListener { stopSelf() }

        menuOpen = true
    }

    private fun repositionMenuIfOpen() {
        if (!menuOpen) return
        val screenHeight = resources.displayMetrics.heightPixels
        val above = bubbleParams.y > screenHeight / 2
        menuViews.forEachIndexed { i, v ->
            runCatching { wm.updateViewLayout(v, menuParamsFor(i, above)) }
        }
    }

    private fun closeMenu() {
        menuViews.forEach { runCatching { wm.removeView(it) } }
        menuViews.clear()
        menuOpen = false
    }

    private fun togglePanel() {
        if (panelView != null) {
            wm.removeView(panelView)
            panelView = null
            return
        }
        val container = FrameLayout(this)
        val webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = WebViewClient()
            loadUrl("file:///android_asset/popup.html")
        }
        container.addView(webView)

        val displayMetrics = resources.displayMetrics
        val width = (displayMetrics.widthPixels * 0.9).toInt()
        val height = (displayMetrics.heightPixels * 0.75).toInt()

        val params = WindowManager.LayoutParams(
            width,
            height,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.CENTER

        wm.addView(container, params)
        panelView = container
    }

    private fun startForegroundCompat() {
        val channelId = "floating_ai_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId, "Floating AI", NotificationManager.IMPORTANCE_MIN
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Floating AI aktif")
            .setSmallIcon(android.R.drawable.presence_online)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
        startForeground(1, notification)
    }
}
