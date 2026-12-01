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
 * Jendela popup AI yang "hidup terus": ditutup = hanya disembunyikan, jadi chat tidak hilang.
 * Scan berikutnya dikirim ke chat yang sama. Tautan chat terakhir juga disimpan,
 * jadi setelah aplikasi dibuka lagi chat dilanjutkan.
 * Bisa digeser (garis di atas), diubah ukurannya (pojok kanan bawah), dan kecil/besar.
 */
class PopupPanel(
    private val ctx: Context,
    private val wm: WindowManager,
    private val ui: Ui,
    private val prefs: Prefs,
    private val keys: List<String>,
    private val lastFile: () -> File?,
    private val onClose: () -> Unit
) {
    private val dm = ctx.resources.displayMetrics
    private val sw = dm.widthPixels
    private val sh = dm.heightPixels
    private val webs = mutableListOf<WebView>()
    private val loaded = mutableSetOf<WebView>()
    private val queued = mutableMapOf<WebView, String>()
    private var root: LinearLayout? = null
    private lateinit var lp: WindowManager.LayoutParams
    private var attached = false
    private var big = false

    private val look = mapOf(
        "google" to Pair("G", "#4C8DFF"), "chatgpt" to Pair("C", "#19C37D"),
        "gemini" to Pair("✦", "#A78BFA"), "claude" to Pair("A", "#E8875A"),
        "grok" to Pair("X", "#8E93A0"), "browser" to Pair("B", "#5C6475")
    )

    private fun overlayType() =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

    private fun clamp(v: Int, lo: Int, hi: Int) = v.coerceIn(lo, maxOf(lo, hi))
    private fun col(s: String) = Color.parseColor(s)

    fun sameKeys(k: List<String>) = k == keys

    // =========================================================
    // API
    fun open(query: String?, imageB64: String?) {
        val first = root == null
        if (first) build()
        attach() // harus menempel ke layar dulu supaya skrip di halaman jalan normal
        if (first) {
            webs.forEachIndexed { i, w ->
                val k = keys[i]
                w.loadUrl(
                    if (query != null) AI_MODELS[k]!!.url(query)
                    else (prefs.lastUrl(k) ?: AI_MODELS[k]!!.url(null))
                )
            }
            if (imageB64 != null) webs.forEach { queued[it] = imageB64 }
        } else {
            if (query != null) webs.forEachIndexed { i, w ->
                loaded.remove(w)
                w.loadUrl(AI_MODELS[keys[i]]!!.url(query))
            }
            if (imageB64 != null) sendImage(imageB64)
        }
    }

    fun hide() {
        val r = root ?: return
        if (attached) runCatching { wm.removeView(r) }
        attached = false
    }

    fun destroy() {
        hide()
        webs.forEach { runCatching { it.destroy() } }
        webs.clear(); loaded.clear(); queued.clear()
        root = null
    }

    // =========================================================
    private fun attach() {
        val r = root ?: return
        if (attached) return
        r.alpha = 0f
        wm.addView(r, lp)
        attached = true
        r.animate().alpha(1f).setDuration(160).start()
    }

    private fun inject(w: WebView, b64: String) {
        w.evaluateJavascript(AutoSend.script(b64), null)
    }

    private fun sendImage(b64: String) {
        webs.forEach { w -> if (loaded.contains(w)) inject(w, b64) else queued[w] = b64 }
    }

    private fun saveUrl(k: String, url: String) {
        val host = Uri.parse(AI_MODELS[k]!!.base).host
        if (Uri.parse(url).host == host) prefs.saveUrl(k, url)
    }

    /** Chat baru: muat ulang halaman AI tanpa mengirim ulang gambar. */
    private fun resetChat() {
        queued.clear()
        webs.forEachIndexed { i, w ->
            prefs.saveUrl(keys[i], null)
            loaded.remove(w)
            w.clearHistory()
            w.loadUrl(AI_MODELS[keys[i]]!!.url(null))
        }
        Toast.makeText(ctx, "Chat baru", Toast.LENGTH_SHORT).show()
    }

    private fun toggleSize(btn: IconView) {
        big = !big
        btn.icon(if (big) Ic.MIN else Ic.MAX)
        lp.width = (sw * (if (big) 0.98f else 0.82f)).toInt()
        lp.height = (sh * (if (big) 0.9f else 0.4f)).toInt()
        lp.x = (sw - lp.width) / 2
        lp.y = maxOf(0, sh - lp.height - ui.dp(20))
        val r = root
        if (attached && r != null) wm.updateViewLayout(r, lp)
    }

    // =========================================================
    @SuppressLint("ClickableViewAccessibility")
    private fun build() {
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(col("#12141B"))
                cornerRadius = ui.dp(28).toFloat()
                setStroke(ui.dp(1), col("#2A2F42"))
            }
            clipToOutline = true
        }
        root = r

        // garis aksen gradasi di paling atas
        r.addView(
            View(ctx).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(col("#7C5CFF"), col("#3D8BFF"), col("#19C3FF"))
                )
            },
            LinearLayout.LayoutParams(-1, ui.dp(2))
        )

        // ---- garis tarik (geser jendela) ----
        val grip = FrameLayout(ctx)
        grip.addView(
            View(ctx).apply { background = ui.rounded(col("#3A3F52"), ui.dp(3)) },
            FrameLayout.LayoutParams(ui.dp(40), ui.dp(4), Gravity.CENTER)
        )
        r.addView(grip, LinearLayout.LayoutParams(-1, ui.dp(24)))

        var gx = 0f; var gy = 0f; var sx = 0; var sy = 0
        grip.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { gx = e.rawX; gy = e.rawY; sx = lp.x; sy = lp.y; true }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = clamp(sx + (e.rawX - gx).toInt(), 0, sw - lp.width)
                    lp.y = clamp(sy + (e.rawY - gy).toInt(), 0, sh - lp.height)
                    wm.updateViewLayout(r, lp)
                    true
                }
                else -> true
            }
        }

        // ---- isi web (satu per model) ----
        val frame = FrameLayout(ctx)
        keys.forEach { k ->
            val w = makeWeb(k)
            webs.add(w)
            frame.addView(w, FrameLayout.LayoutParams(-1, -1))
        }

        // ---- baris atas: lencana model + tombol datar ----
        val badges = LinearLayout(ctx)
        val bar = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(14), 0, ui.dp(12), ui.dp(10))
        }
        bar.addView(HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false; addView(badges)
        }, LinearLayout.LayoutParams(0, -2, 1f))

        fun flatBtn(ic: Ic, bg: String, tint: String, onClick: (IconView) -> Unit): IconView {
            val b = IconView(ctx, ic).flat(bg)
            b.tint = col(tint)
            b.setOnClickListener { onClick(b) }
            bar.addView(b, LinearLayout.LayoutParams(ui.dp(30), ui.dp(30)).apply { leftMargin = ui.dp(8) })
            return b
        }
        flatBtn(Ic.REFRESH, "#1F2333", "#C9CDD6") { resetChat() }
        flatBtn(Ic.MAX, "#1F2333", "#C9CDD6") { toggleSize(it) }
        flatBtn(Ic.CLOSE, "#2E1F27", "#FF8A8F") { onClose() }
        r.addView(bar)
        r.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))

        val badgeViews = keys.map { k ->
            val (g, c) = look[k] ?: Pair("?", "#5C6475")
            ModelBadge(ctx, g, col(c))
        }
        fun select(i: Int) {
            webs.forEachIndexed { j, w -> w.visibility = if (i == j) View.VISIBLE else View.GONE }
            badgeViews.forEachIndexed { j, b -> b.active = (i == j) }
        }
        badgeViews.forEachIndexed { i, b ->
            b.setOnClickListener { select(i) }
            b.setOnLongClickListener {
                Toast.makeText(ctx, AI_MODELS[keys[i]]!!.name, Toast.LENGTH_SHORT).show()
                true
            }
            badges.addView(b, LinearLayout.LayoutParams(ui.dp(30), ui.dp(30)).apply { rightMargin = ui.dp(8) })
        }
        select(0)

        // ---- pegangan ubah ukuran (pojok kanan bawah) ----
        val handle = object : View(ctx) {
            val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(120, 20, 22, 30) }
            val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = col("#9AA0B5"); strokeWidth = ui.dp(2).toFloat()
                strokeCap = Paint.Cap.ROUND
            }
            override fun onDraw(c: Canvas) {
                val w = width.toFloat(); val h = height.toFloat()
                c.drawCircle(w, h, w * 0.9f, shade)
                for (i in 1..3) {
                    val o = i * w / 4.6f
                    c.drawLine(w - ui.dp(5), h - o, w - o, h - ui.dp(5), line)
                }
            }
        }
        frame.addView(handle, FrameLayout.LayoutParams(ui.dp(34), ui.dp(34), Gravity.BOTTOM or Gravity.END))

        var rx = 0f; var ry = 0f; var rw = 0; var rh = 0
        handle.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { rx = e.rawX; ry = e.rawY; rw = lp.width; rh = lp.height; true }
                MotionEvent.ACTION_MOVE -> {
                    lp.width = clamp(rw + (e.rawX - rx).toInt(), ui.dp(240), sw - lp.x)
                    lp.height = clamp(rh + (e.rawY - ry).toInt(), ui.dp(240), sh - lp.y)
                    wm.updateViewLayout(r, lp)
                    true
                }
                else -> true
            }
        }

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
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun makeWeb(k: String): WebView =
        WebView(ctx.applicationContext).apply {
            setBackgroundColor(col("#12141B"))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    val v = view ?: return
                    loaded.add(v)
                    if (url != null) saveUrl(k, url)
                    queued.remove(v)?.let { inject(v, it) }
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
        }
}
