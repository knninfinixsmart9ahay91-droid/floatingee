package com.nyx.floatingai

import android.annotation.SuppressLint
import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.*
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import androidx.core.app.NotificationCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File

class BubbleService : Service() {

    companion object {
        // dipertahankan supaya ProjectionActivity lama (kalau masih ada) tetap compile
        const val ACTION_PROJECTION = "com.nyx.floatingai.PROJECTION"
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
    }

    private lateinit var wm: WindowManager
    private var bubbleView: View? = null
    private lateinit var bubbleParams: WindowManager.LayoutParams

    private var menuOpen = false
    private val menuViews = mutableListOf<View>()
    private var isHidden = false

    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { Prefs(this) }
    private val ui by lazy { Ui(this) }

    private val queue = mutableListOf<Bitmap>()
    private var pending: Bitmap? = null
    private var lastFile: File? = null

    private var settingsView: View? = null
    private var popupView: View? = null
    private var popupWebs: List<WebView> = emptyList()
    private var selectView: View? = null

    // =========================================================
    override fun onCreate() {
        super.onCreate()
        startForegroundCompat()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        addBubble()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    override fun onDestroy() {
        super.onDestroy()
        closeMenu(); closeSettings(); closePopup(); closeSelect()
        bubbleView?.let { runCatching { wm.removeView(it) } }
    }

    // =========================================================
    // Utilitas
    private fun dp(v: Int): Int = ui.dp(v)

    private fun overlayType() =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

    private fun toast(t: String) = main.post { Toast.makeText(this, t, Toast.LENGTH_SHORT).show() }

    private fun startForegroundCompat() {
        val channelId = "floating_ai_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Floating AI", NotificationManager.IMPORTANCE_MIN)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val n: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Floating AI aktif")
            .setSmallIcon(android.R.drawable.presence_online)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }

    // =========================================================
    // Bubble
    @SuppressLint("ClickableViewAccessibility")
    private fun addBubble() {
        val view = LayoutInflater.from(this).inflate(R.layout.layout_bubble, null)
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
        var wasOpen = false

        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    wasOpen = menuOpen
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
                        if (isHidden) { isHidden = false; v.alpha = 1f }
                        else if (!wasOpen) toggleMenu()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun actionButton(emoji: String): TextView {
        val size = dp(48)
        return TextView(this).apply {
            text = emoji; textSize = 20f; gravity = Gravity.CENTER
            layoutParams = ViewGroup.LayoutParams(size, size)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }
            elevation = dp(6).toFloat()
        }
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
        val above = bubbleParams.y > resources.displayMetrics.heightPixels / 2

        val items = mutableListOf<Pair<String, () -> Unit>>()
        items.add("📸" to { onSearch() })
        items.add("⚙️" to { openSettings() })
        if (queue.isNotEmpty() || pending != null) items.add("📤" to { sendPending() })
        items.add("🙈" to { hideBubble() })
        items.add("❌" to { stopSelf() })

        items.forEachIndexed { i, (emoji, action) ->
            val v = actionButton(emoji)
            wm.addView(v, menuParamsFor(i, above))
            menuViews.add(v)
            v.setOnClickListener { closeMenu(); action() }
        }
        menuOpen = true
    }

    private fun hideBubble() {
        isHidden = true
        bubbleView?.alpha = 0f
    }

    private fun repositionMenuIfOpen() {
        if (!menuOpen) return
        val above = bubbleParams.y > resources.displayMetrics.heightPixels / 2
        menuViews.forEachIndexed { i, v -> runCatching { wm.updateViewLayout(v, menuParamsFor(i, above)) } }
    }

    private fun closeMenu() {
        menuViews.forEach { runCatching { wm.removeView(it) } }
        menuViews.clear()
        menuOpen = false
    }

    // =========================================================
    // Alur scan (screenshot via Accessibility)
    private fun needAccessibility() {
        toast("Aktifkan 'Tanya AI' di Aksesibilitas, lalu coba lagi")
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun onSearch() {
        if (Build.VERSION.SDK_INT < 30) { toast("Screenshot butuh Android 11 ke atas"); return }
        if (ScreenshotService.instance == null) { needAccessibility(); return }
        closePopup(); closeSettings()
        when (prefs.cap) {
            "full" -> captureAndHandle(null)
            "fixed" -> {
                val a = prefs.loadArea()
                if (a == null) selectArea { prefs.saveArea(it); captureAndHandle(it) }
                else captureAndHandle(a)
            }
            else -> selectArea { captureAndHandle(it) }
        }
    }

    private fun captureAndHandle(area: RectF?) {
        val svc = ScreenshotService.instance
        if (svc == null) { needAccessibility(); return }
        bubbleView?.visibility = View.INVISIBLE
        main.postDelayed({
            svc.shot { bmp ->
                main.post {
                    bubbleView?.visibility = View.VISIBLE
                    if (bmp == null) toast("Gagal ambil screenshot, coba lagi")
                    else handleBitmap(if (area == null) bmp else crop(bmp, area))
                }
            }
        }, 350)
    }

    private fun crop(b: Bitmap, a: RectF): Bitmap {
        val x = (a.left * b.width).toInt().coerceIn(0, b.width - 1)
        val y = (a.top * b.height).toInt().coerceIn(0, b.height - 1)
        val w = ((a.right - a.left) * b.width).toInt().coerceIn(1, b.width - x)
        val h = ((a.bottom - a.top) * b.height).toInt().coerceIn(1, b.height - y)
        return Bitmap.createBitmap(b, x, y, w, h)
    }

    private fun stitch(list: List<Bitmap>): Bitmap {
        if (list.size == 1) return list[0]
        val w = list.maxOf { it.width }
        val h = list.sumOf { it.height }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out); var y = 0f
        list.forEach { c.drawBitmap(it, 0f, y, null); y += it.height }
        return out
    }

    private fun handleBitmap(bmp: Bitmap) {
        when {
            prefs.batch -> { queue.add(bmp); toast("Terkumpul ${queue.size} layar. Tekan 📤 untuk kirim") }
            prefs.auto -> deliver(bmp)
            else -> { pending = bmp; toast("Scan selesai. Tekan 📤 untuk kirim") }
        }
    }

    private fun sendPending() {
        val bmp = when {
            queue.isNotEmpty() -> stitch(queue.toList()).also { queue.clear() }
            else -> pending?.also { pending = null }
        } ?: return
        deliver(bmp)
    }

    private fun deliver(bmp: Bitmap) {
        if (prefs.mode == "txt") {
            toast("Membaca teks...")
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                .process(InputImage.fromBitmap(bmp, 0))
                .addOnSuccessListener {
                    val t = it.text.trim()
                    if (t.isEmpty()) toast("Tidak ada teks terbaca")
                    else showPopup(t.take(1500) + "\n\nJelaskan / jawab teks di atas.")
                }
                .addOnFailureListener { toast("OCR gagal") }
        } else {
            val f = File(cacheDir, "scan.png")
            toast("Menyiapkan gambar...")
            Thread {
                f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                lastFile = f
                val b64 = AutoSend.toJpegBase64(bmp)
                main.post { showPopup(null, b64); toast("Gambar dikirim otomatis ke AI") }
            }.start()
        }
    }

    // =========================================================
    // Popup AI (satu jendela, tab per model)
    @SuppressLint("SetJavaScriptEnabled")
    private fun showPopup(query: String?, imageB64: String? = null) {
        closePopup()
        val dm = resources.displayMetrics
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ui.rounded(Ui.BG, dp(20))
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        bar.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; addView(tabs)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(ui.tv("✕", 20f).apply {
            setPadding(dp(14), dp(6), dp(10), dp(6)); setOnClickListener { closePopup() }
        })
        val frame = FrameLayout(this)
        root.addView(bar)
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))

        val keys = prefs.models
        val webs = keys.map { k ->
            WebView(applicationContext).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        if (imageB64 != null) view?.evaluateJavascript(AutoSend.script(imageB64), null)
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onShowFileChooser(
                        w: WebView?, cb: ValueCallback<Array<Uri>>?, p: WebChromeClient.FileChooserParams?
                    ): Boolean {
                        val f = lastFile
                        if (f != null && f.exists()) cb?.onReceiveValue(arrayOf(Uri.fromFile(f)))
                        else cb?.onReceiveValue(null)
                        return true
                    }
                }
                loadUrl(AI_MODELS[k]!!.url(query))
                frame.addView(this, FrameLayout.LayoutParams(-1, -1))
            }
        }
        popupWebs = webs

        val tabViews = keys.map { k -> ui.tv("${AI_MODELS[k]!!.emoji} ${AI_MODELS[k]!!.name}", 14f, Color.WHITE, true) }
        fun select(i: Int) {
            webs.forEachIndexed { j, w -> w.visibility = if (i == j) View.VISIBLE else View.GONE }
            tabViews.forEachIndexed { j, t ->
                t.background = ui.rounded(if (i == j) Color.parseColor("#34476B") else Color.TRANSPARENT, dp(16))
            }
        }
        tabViews.forEachIndexed { i, t ->
            t.setPadding(dp(12), dp(8), dp(12), dp(8))
            t.setOnClickListener { select(i) }
            tabs.addView(t)
        }
        select(0)

        val p = WindowManager.LayoutParams(
            (dm.widthPixels * 0.96).toInt(), (dm.heightPixels * 0.72).toInt(),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        p.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        p.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        wm.addView(root, p)
        popupView = root
    }

    private fun closePopup() {
        popupWebs.forEach { runCatching { it.destroy() } }
        popupWebs = emptyList()
        popupView?.let { runCatching { wm.removeView(it) } }
        popupView = null
    }

    // =========================================================
    // Pilih area (manual / area tetap)
    @SuppressLint("ClickableViewAccessibility")
    private fun selectArea(onDone: (RectF) -> Unit) {
        closeSelect()
        val dim = Paint().apply { color = Color.argb(140, 0, 0, 0) }
        val stroke = Paint().apply {
            color = Ui.BLUE; style = Paint.Style.STROKE; strokeWidth = dp(2).toFloat()
        }
        val hint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = dp(16).toFloat(); textAlign = Paint.Align.CENTER
        }
        val v = object : View(this) {
            var sx = 0f; var sy = 0f
            var r: RectF? = null
            @Suppress("DEPRECATION")
            override fun onDraw(c: Canvas) {
                val sel = r
                c.save()
                if (sel != null) c.clipRect(sel, Region.Op.DIFFERENCE)
                c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dim)
                c.restore()
                if (sel != null) c.drawRect(sel, stroke)
                else c.drawText("Seret untuk memilih area", width / 2f, height / 2f, hint)
            }
            override fun onTouchEvent(e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> { sx = e.x; sy = e.y; r = RectF(sx, sy, sx, sy) }
                    MotionEvent.ACTION_MOVE -> {
                        r = RectF(minOf(sx, e.x), minOf(sy, e.y), maxOf(sx, e.x), maxOf(sy, e.y))
                        invalidate()
                    }
                    MotionEvent.ACTION_UP -> {
                        val sel = r
                        closeSelect()
                        if (sel != null && sel.width() > dp(30) && sel.height() > dp(30)) {
                            onDone(RectF(sel.left / width, sel.top / height, sel.right / width, sel.bottom / height))
                        } else toast("Area dibatalkan")
                    }
                }
                return true
            }
        }
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        wm.addView(v, p)
        selectView = v
    }

    private fun closeSelect() {
        selectView?.let { runCatching { wm.removeView(it) } }
        selectView = null
    }

    // =========================================================
    // Panel pengaturan
    private fun openSettings() {
        if (settingsView != null) return
        val dm = resources.displayMetrics
        val panel = SettingsPanel(
            ctx = this, ui = ui, prefs = prefs,
            onClose = { closeSettings() },
            onBatchChange = { queue.clear() },
            onResetArea = {
                closeSettings()
                selectArea { prefs.saveArea(it); toast("Area tetap disimpan") }
            },
            onReset = {
                closePopup(); queue.clear(); pending = null
                toast("Percakapan dan antrean direset")
            }
        )
        val scroll = panel.build()
        val p = WindowManager.LayoutParams(
            (dm.widthPixels * 0.92).toInt(), (dm.heightPixels * 0.8).toInt(),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        p.gravity = Gravity.CENTER
        wm.addView(scroll, p)
        settingsView = scroll
    }

    private fun closeSettings() {
        settingsView?.let { runCatching { wm.removeView(it) } }
        settingsView = null
    }
}
