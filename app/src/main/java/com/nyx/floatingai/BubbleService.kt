package com.nyx.floatingai

import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.*
import android.util.TypedValue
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
import java.net.URLEncoder

class BubbleService : Service() {

    companion object {
        const val ACTION_PROJECTION = "com.nyx.floatingai.PROJECTION"
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"

        class Model(val name: String, val emoji: String, val base: String, val qParam: String?) {
            fun url(query: String?): String =
                if (query == null || qParam == null) base
                else base + qParam + URLEncoder.encode(query, "UTF-8")
        }

        val MODELS = linkedMapOf(
            "google" to Model("Google AI Mode", "🟦", "https://www.google.com/search?udm=50", "&q="),
            "chatgpt" to Model("ChatGPT", "🟩", "https://chatgpt.com/", "?q="),
            "gemini" to Model("Gemini", "✨", "https://gemini.google.com/app", null),
            "claude" to Model("Claude", "🟧", "https://claude.ai/new", "?q="),
            "grok" to Model("Grok", "⬛", "https://grok.com/", "?q="),
            "browser" to Model("Browser", "🔎", "https://www.google.com/search", "?q=")
        )

        private val BLUE = Color.parseColor("#4C8DFF")
        private val BG = Color.parseColor("#202124")
        private val CARD = Color.parseColor("#2A2B2F")
        private val LINE = Color.parseColor("#55585F")
        private val GRAY = Color.parseColor("#A8ABB2")
    }

    private lateinit var wm: WindowManager
    private var bubbleView: View? = null
    private lateinit var bubbleParams: WindowManager.LayoutParams

    private var menuOpen = false
    private val menuViews = mutableListOf<View>()
    private var isHidden = false

    private val main = Handler(Looper.getMainLooper())
    private val sp by lazy { getSharedPreferences("tanyaai", MODE_PRIVATE) }

    // ---- pengaturan (tersimpan) ----
    private var auto: Boolean
        get() = sp.getBoolean("auto", true)
        set(v) { sp.edit().putBoolean("auto", v).apply() }
    private var batch: Boolean
        get() = sp.getBoolean("batch", false)
        set(v) { sp.edit().putBoolean("batch", v).apply() }
    private var multi: Boolean
        get() = sp.getBoolean("multi", false)
        set(v) { sp.edit().putBoolean("multi", v).apply() }
    private var mode: String
        get() = sp.getString("mode", "img") ?: "img"
        set(v) { sp.edit().putString("mode", v).apply() }
    private var cap: String
        get() = sp.getString("cap", "full") ?: "full"
        set(v) { sp.edit().putString("cap", v).apply() }
    private var models: List<String>
        get() = (sp.getString("models", "google") ?: "google").split(",").filter { MODELS.containsKey(it) }.ifEmpty { listOf("google") }
        set(v) { sp.edit().putString("models", v.joinToString(",")).apply() }

    // ---- state capture ----
    private var projection: MediaProjection? = null
    private var vdisplay: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var latest: Image? = null
    private val lock = Any()
    private var bgThread: HandlerThread? = null
    private var pendingScan = false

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
        startForegroundCompat(false)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        bgThread = HandlerThread("tanyaai-cap").also { it.start() }
        addBubble()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_PROJECTION) {
            val code = intent.getIntExtra(EXTRA_CODE, Activity.RESULT_CANCELED)
            val data: Intent? = if (Build.VERSION.SDK_INT >= 33)
                intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra(EXTRA_DATA)
            if (code == Activity.RESULT_OK && data != null) {
                startProjection(code, data)
                if (pendingScan) { pendingScan = false; main.postDelayed({ onSearch() }, 400) }
            } else {
                pendingScan = false
                toast("Izin rekam layar ditolak")
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        closeMenu(); closeSettings(); closePopup(); closeSelect()
        bubbleView?.let { runCatching { wm.removeView(it) } }
        stopProjection()
        bgThread?.quitSafely()
    }

    // =========================================================
    // Utilitas
    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun overlayType() =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

    private fun toast(t: String) = main.post { Toast.makeText(this, t, Toast.LENGTH_SHORT).show() }

    private fun realSize(): Point =
        if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds; Point(b.width(), b.height())
        } else {
            val p = Point(); @Suppress("DEPRECATION") wm.defaultDisplay.getRealSize(p); p
        }

    private fun rounded(color: Int, r: Int, stroke: Int = 0, strokeColor: Int = 0) =
        GradientDrawable().apply {
            setColor(color); cornerRadius = r.toFloat()
            if (stroke > 0) setStroke(stroke, strokeColor)
        }

    private fun tv(text: String, sp: Float = 16f, color: Int = Color.WHITE, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text; textSize = sp; setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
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
        items += "🔎" to { onSearch() }
        items += "⚙️" to { openSettings() }
        if (queue.isNotEmpty() || pending != null) items += "📤" to { sendPending() }
        items += "🙈" to { isHidden = true; bubbleView?.alpha = 0.35f }
        items += "❌" to { stopSelf() }

        items.forEachIndexed { i, (emoji, action) ->
            val v = actionButton(emoji)
            wm.addView(v, menuParamsFor(i, above))
            menuViews.add(v)
            v.setOnClickListener { closeMenu(); action() }
        }
        menuOpen = true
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
    // Foreground + MediaProjection
    private fun startForegroundCompat(projectionType: Boolean) {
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
        when {
            Build.VERSION.SDK_INT >= 34 -> startForeground(
                1, n,
                if (projectionType) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                else ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
            Build.VERSION.SDK_INT >= 29 && projectionType ->
                startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            else -> startForeground(1, n)
        }
    }

    private fun startProjection(code: Int, data: Intent) {
        stopProjection()
        startForegroundCompat(true) // wajib sebelum getMediaProjection
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val proj = mpm.getMediaProjection(code, data)
        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { main.post { stopProjection() } }
        }, main)
        projection = proj

        val size = realSize()
        val r = ImageReader.newInstance(size.x, size.y, PixelFormat.RGBA_8888, 3)
        r.setOnImageAvailableListener({ rd ->
            val img = rd.acquireLatestImage() ?: return@setOnImageAvailableListener
            synchronized(lock) { latest?.close(); latest = img }
        }, Handler(bgThread!!.looper))
        reader = r
        vdisplay = proj.createVirtualDisplay(
            "tanyaai", size.x, size.y, resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, null
        )
        toast("Rekam layar siap")
    }

    private fun stopProjection() {
        runCatching { vdisplay?.release() }; vdisplay = null
        runCatching { reader?.close() }; reader = null
        synchronized(lock) { latest?.close(); latest = null }
        runCatching { projection?.stop() }; projection = null
    }

    private fun grabBitmap(): Bitmap? = synchronized(lock) {
        val img = latest ?: return null
        val plane = img.planes[0]
        val w = plane.rowStride / plane.pixelStride
        val full = Bitmap.createBitmap(w, img.height, Bitmap.Config.ARGB_8888)
        plane.buffer.rewind()
        full.copyPixelsFromBuffer(plane.buffer)
        Bitmap.createBitmap(full, 0, 0, img.width, img.height)
    }

    // =========================================================
    // Alur scan
    private fun onSearch() {
        if (projection == null) {
            pendingScan = true
            startActivity(Intent(this, ProjectionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        closePopup(); closeSettings()
        when (cap) {
            "full" -> captureAndHandle(null)
            "fixed" -> {
                val a = loadArea()
                if (a == null) selectArea { saveArea(it); captureAndHandle(it) } else captureAndHandle(a)
            }
            else -> selectArea { captureAndHandle(it) }
        }
    }

    private fun captureAndHandle(area: RectF?) {
        bubbleView?.visibility = View.INVISIBLE
        main.postDelayed({
            val bmp = grabBitmap()
            bubbleView?.visibility = View.VISIBLE
            if (bmp == null) { toast("Belum ada frame layar, coba lagi"); return@postDelayed }
            handleBitmap(if (area == null) bmp else crop(bmp, area))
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
            batch -> { queue.add(bmp); toast("Terkumpul ${queue.size} layar. Tekan 📤 untuk kirim") }
            auto -> deliver(bmp)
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
        if (mode == "txt") {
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
            Thread {
                f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                lastFile = f
                main.post { showPopup(null); toast("Tekan tombol unggah di AI: gambar otomatis terlampir") }
            }.start()
        }
    }

    // =========================================================
    // Popup AI (satu jendela, tab per model)
    @SuppressLint("SetJavaScriptEnabled")
    private fun showPopup(query: String?) {
        closePopup()
        val dm = resources.displayMetrics
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(BG, dp(20))
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        bar.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; addView(tabs)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(tv("✕", 20f).apply {
            setPadding(dp(14), dp(6), dp(10), dp(6)); setOnClickListener { closePopup() }
        })
        val frame = FrameLayout(this)
        root.addView(bar)
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))

        val keys = models
        val webs = keys.map { k ->
            WebView(applicationContext).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webViewClient = WebViewClient()
                webChromeClient = object : WebChromeClient() {
                    override fun onShowFileChooser(
                        w: WebView?, cb: ValueCallback<Array<Uri>>?, p: FileChooserParams?
                    ): Boolean {
                        val f = lastFile
                        if (f != null && f.exists()) cb?.onReceiveValue(arrayOf(Uri.fromFile(f)))
                        else cb?.onReceiveValue(null)
                        return true
                    }
                }
                loadUrl(MODELS[k]!!.url(query))
                frame.addView(this, FrameLayout.LayoutParams(-1, -1))
            }
        }
        popupWebs = webs

        val tabViews = keys.map { k -> tv("${MODELS[k]!!.emoji} ${MODELS[k]!!.name}", 14f, Color.WHITE, true) }
        fun select(i: Int) {
            webs.forEachIndexed { j, 
