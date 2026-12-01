package com.nyx.floatingai

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.Toast
import java.io.File

/**
 * Jendela popup AI: bisa digeser (tarik garis di atas), diubah ukurannya
 * (tarik pojok kanan bawah), dan punya tombol kecil/besar.
 */
class PopupPanel(
    private val ctx: Context,
    private val wm: WindowManager,
    private val ui: Ui,
    private val keys: List<String>,
    private val query: String?,
    private val imageB64: String?,
    private val lastFile: () -> File?,
    private val onClose: () -> Unit
) {
    private val dm = ctx.resources.displayMetrics
    private val sw = dm.widthPixels
    private val sh = dm.heightPixels
    private val webs = mutableListOf<WebView>()
    private lateinit var root: LinearLayout
    private lateinit var lp: WindowManager.LayoutParams
    private var big = false
    private var img: String? = imageB64

    private val dotColors = mapOf(
        "google" to "#4C8DFF", "chatgpt" to "#19C37D", "gemini" to "#A78BFA",
        "claude" to "#E8875A", "grok" to "#C9CDD6", "browser" to "#8E93A0"
    )

    private fun overlayType() =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

    private fun clamp(v: Int, lo: Int, hi: Int) = v.coerceIn(lo, maxOf(lo, hi))

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#15171E"))
                cornerRadius = ui.dp(24).toFloat()
                setStroke(ui.dp(1), Color.parseColor("#2D3140"))
            }
            clipToOutline = true
        }

        // ---- garis tarik (geser jendela) ----
        val grip = FrameLayout(ctx)
        grip.addView(
            View(ctx).apply { background = ui.rounded(Color.parseColor("#3A3F52"), ui.dp(3)) },
            FrameLayout.LayoutParams(ui.dp(44), ui.dp(5), Gravity.CENTER)
        )
        root.addView(grip, LinearLayout.LayoutParams(-1, ui.dp(24)))

        var gx = 0f; var gy = 0f; var sx = 0; var sy = 0
        grip.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { gx = e.rawX; gy = e.rawY; sx = lp.x; sy = lp.y; true }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = clamp(sx + (e.rawX - gx).toInt(), 0, sw - lp.width)
                    lp.y = clamp(sy + (e.rawY - gy).toInt(), 0, sh - lp.height)
                    wm.updateViewLayout(root, lp)
                    true
                }
                else -> true
            }
        }

        // ---- baris tab + tombol ----
        val tabs = LinearLayout(ctx)
        val bar = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(10), 0, ui.dp(10), ui.dp(8))
        }
        bar.addView(HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false; addView(tabs)
        }, LinearLayout.LayoutParams(0, -2, 1f))

        val resetBtn = IconView(ctx, Ic.REFRESH)
        resetBtn.setOnClickListener { resetChat() }
        bar.addView(resetBtn, LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)).apply { leftMargin = ui.dp(8) })

        val sizeBtn = IconView(ctx, Ic.MAX)
        sizeBtn.setOnClickListener { toggleSize(sizeBtn) }
        bar.addView(sizeBtn, LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)).apply { leftMargin = ui.dp(8) })

        val closeBtn = IconView(ctx, Ic.CLOSE).colors("#5A2A33", "#2B161C")
        closeBtn.setOnClickListener { onClose() }
        bar.addView(closeBtn, LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)).apply { leftMargin = ui.dp(8) })
        root.addView(bar)

        // ---- isi web ----
        val frame = FrameLayout(ctx)
        keys.forEach { k ->
            val w = makeWeb(k)
            webs.add(w)
            frame.addView(w, FrameLayout.LayoutParams(-1, -1))
        }

        // ---- pegangan ubah ukuran (pojok kanan bawah) ----
        val handle = object : View(ctx) {
            val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 20, 22, 30) }
            val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#9AA0B5"); strokeWidth = ui.dp(2).toFloat()
                strokeCap = Paint.Cap.ROUND
            }
            override fun onDraw(c: Canvas) {
                val w = width.toFloat(); val h = height.toFloat()
                c.drawCircle(w, h, w * 0.95f, shade)
                for (i in 1..3) {
                    val o = i * w / 4.6f
                    c.drawLine(w - ui.dp(5), h - o, w - o, h - ui.dp(5), line)
                }
            }
        }
        frame.addView(handle, FrameLayout.LayoutParams(ui.dp(38), ui.dp(38), Gravity.BOTTOM or Gravity.END))

        var rx = 0f; var ry = 0f; var rw = 0; var rh = 0
        handle.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { rx = e.rawX; ry = e.rawY; rw = lp.width; rh = lp.height; true }
                MotionEvent.ACTION_MOVE -> {
                    lp.width = clamp(rw + (e.rawX - rx).toInt(), ui.dp(240), sw - lp.x)
                    lp.height = clamp(rh + (e.rawY - ry).toInt(), ui.dp(240), sh - lp.y)
                    wm.updateViewLayout(root, lp)
                    true
                }
                else -> true
            }
        }
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))

        // ---- tab ----
        val chips = keys.map { k ->
            val m = AI_MODELS[k]!!
            val chip = LinearLayout(ctx).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(ui.dp(12), ui.dp(7), ui.dp(14), ui.dp(7))
            }
            val dot = View(ctx).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor(dotColors[k] ?: "#8E93A0"))
                }
            }
            chip.addView(dot, LinearLayout.LayoutParams(ui.dp(8), ui.dp(8)).apply { rightMargin = ui.dp(7) })
            chip.addView(ui.tv(m.name, 13f, Color.WHITE, true))
            chip
        }
        fun select(i: Int) {
            webs.forEachIndexed { j, w -> w.visibility = if (i == j) View.VISIBLE else View.GONE }
            chips.forEachIndexed { j, t ->
                t.background = if (i == j) ui.rounded(Color.parseColor("#2B3350"), ui.dp(16), ui.dp(1), Ui.BLUE)
                else ui.rounded(Color.TRANSPARENT, ui.dp(16), ui.dp(1), Color.TRANSPARENT)
            }
        }
        chips.forEachIndexed { i, t ->
            t.setOnClickListener { select(i) }
            tabs.addView(t, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = ui.dp(6) })
        }
        select(0)

        // ---- jendela ----
        val w0 = (sw * 0.94).toInt()
        val h0 = (sh * 0.6).toInt()
        lp = WindowManager.LayoutParams(
            w0, h0, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = (sw - w0) / 2
        lp.y = sh - h0 - ui.dp(24)
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        root.alpha = 0f
        wm.addView(root, lp)
        root.animate().alpha(1f).setDuration(160).start()
    }

    private fun toggleSize(btn: IconView) {
        big = !big
        btn.icon(if (big) Ic.MIN else Ic.MAX)
        lp.width = (sw * (if (big) 0.98f else 0.82f)).toInt()
        lp.height = (sh * (if (big) 0.9f else 0.4f)).toInt()
        lp.x = (sw - lp.width) / 2
        lp.y = maxOf(0, sh - lp.height - ui.dp(20))
        wm.updateViewLayout(root, lp)
    }

    /** Chat baru: muat ulang halaman AI tanpa mengirim ulang gambar. */
    private fun resetChat() {
        img = null
        webs.forEachIndexed { i, w ->
            w.clearHistory()
            w.loadUrl(AI_MODELS[keys[i]]!!.url(null))
        }
        Toast.makeText(ctx, "Chat baru", Toast.LENGTH_SHORT).show()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun makeWeb(k: String): WebView =
        WebView(ctx.applicationContext).apply {
            setBackgroundColor(Color.parseColor("#15171E"))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    val b = img
                    if (b != null) view?.evaluateJavascript(AutoSend.script(b), null)
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(
                    w: WebView?, cb: ValueCallback<Array<Uri>>?, p: WebChromeClient.FileChooserParams?
                ): Boolean {
                    val f = lastFile()
                    if (f != null && f.exists()) cb?.onReceiveValue(arrayOf(Uri.fromFile(f)))
                    else cb?.onReceiveValue(null)
                    return true
                }
            }
            loadUrl(AI_MODELS[k]!!.url(query))
        }

    fun destroy() {
        webs.forEach { runCatching { it.destroy() } }
        webs.clear()
        if (::root.isInitialized) runCatching { wm.removeView(root) }
    }
}
