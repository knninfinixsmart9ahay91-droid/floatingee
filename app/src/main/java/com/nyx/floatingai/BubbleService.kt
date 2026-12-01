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
            val data: Intent? = readProjectionData(intent)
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

    @Suppress("DEPRECATION")
    private fun readProjectionData(i: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        else i.getParcelableExtra<Intent>(EXTRA_DATA)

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

    private fun tv(text: String, textSp: Float = 16f, color: Int = Color.WHITE, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text; textSize = textSp; setTextColor(color)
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
        items.add("🔎" to { onSearch() })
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
        bubbleView?.alpha = 0.35f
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

    private fun grabBitmap(): Bitmap? {
        synchronized(lock) {
            val img = latest ?: return null
            return try {
                val plane = img.planes[0]
                val w = plane.rowStride / plane.pixelStride
                val full = Bitmap.createBitmap(w, img.height, Bitmap.Config.ARGB_8888)
                plane.buffer.rewind()
                full.copyPixelsFromBuffer(plane.buffer)
                Bitmap.createBitmap(full, 0, 0, img.width, img.height)
            } catch (e: Exception) {
                null
            }
        }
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
                        w: WebView?, cb: ValueCallback<Array<Uri>>?, p: WebChromeClient.FileChooserParams?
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
            webs.forEachIndexed { j, w -> w.visibility = if (i == j) View.VISIBLE else View.GONE }
            tabViews.forEachIndexed { j, t ->
                t.background = rounded(if (i == j) Color.parseColor("#34476B") else Color.TRANSPARENT, dp(16))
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
    private fun saveArea(r: RectF) {
        sp.edit().putString("area", "${r.left},${r.top},${r.right},${r.bottom}").apply()
    }

    private fun loadArea(): RectF? =
        sp.getString("area", null)?.split(",")?.mapNotNull { it.toFloatOrNull() }
            ?.takeIf { it.size == 4 }?.let { RectF(it[0], it[1], it[2], it[3]) }

    @SuppressLint("ClickableViewAccessibility")
    private fun selectArea(onDone: (RectF) -> Unit) {
        closeSelect()
        val dim = Paint().apply { color = Color.argb(140, 0, 0, 0) }
        val stroke = Paint().apply {
            color = BLUE; style = Paint.Style.STROKE; strokeWidth = dp(2).toFloat()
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
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
        }
        val scroll = ScrollView(this).apply {
            background = rounded(BG, dp(24)); addView(col)
        }
        fillSettings(col)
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

    private fun fillSettings(col: LinearLayout) {
        col.removeAllViews()
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(tv("Tanya AI", 22f, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(tv("✕", 20f).apply {
            setPadding(dp(12), dp(4), dp(4), dp(4)); setOnClickListener { closeSettings() }
        })
        col.addView(head)
        col.addView(tv("Tanya AI tentang isi layar", 14f, GRAY))

        col.addView(toggleRow("Kirim Otomatis", "Kirim ke AI otomatis setelah Anda scan", auto) { auto = it })

        col.addView(chips(listOf("img" to "🖼 Gambar", "txt" to "☰ Teks"), mode) { mode = it; fillSettings(col) })
        col.addView(tv(
            if (mode == "img") "Kirim gambar tangkapan layar ke AI"
            else "Baca teks layar (OCR), lalu kirim teksnya ke AI", 14f, GRAY))

        col.addView(section("PENGAMBILAN"))
        col.addView(chips(
            listOf("full" to "Layar penuh", "fixed" to "Area tetap", "manual" to "Pilih manual"), cap
        ) { cap = it; fillSettings(col) })
        col.addView(tv(when (cap) {
            "full" -> "Tiap scan langsung mengirim seluruh layar"
            "fixed" -> "Tiap scan mengambil area yang sudah disimpan"
            else -> "Tiap scan, Anda memilih area dulu"
        }, 14f, GRAY))
        if (cap == "fixed") col.addView(outlineButton("Atur ulang area tetap") {
            closeSettings()
            if (projection == null) toast("Tekan 🔎 sekali dulu untuk mengaktifkan rekam layar")
            selectArea { saveArea(it); toast("Area tetap disimpan") }
        })

        col.addView(toggleRow(
            "Kumpulkan dulu",
            "Ambil beberapa layar, lalu kirim sekaligus. Semua layar digabung jadi 1 gambar. Kirim lewat tombol 📤.",
            batch
        ) { batch = it; queue.clear() })

        col.addView(section("MODEL"))
        col.addView(toggleRow(
            "Multi model",
            "Mati: 1 AI (tercepat). Nyala: 2–4 AI sekaligus untuk membandingkan jawaban.",
            multi
        ) {
            multi = it
            models = if (!it) models.take(1) else (models + "google" + "chatgpt").distinct().take(maxOf(2, models.size))
            fillSettings(col)
        })

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CARD, dp(16))
        }
        for ((k, m) in MODELS) {
            val on = models.contains(k)
            val row = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(14), dp(16), dp(14))
            }
            row.addView(tv("${m.emoji}  ${m.name}", 17f), LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(tv(if (on) "✔" else "○", 18f, if (on) BLUE else GRAY, true))
            row.setOnClickListener {
                if (!multi) models = listOf(k)
                else {
                    val s = models.toMutableList()
                    if (on) { if (s.size > 1) s.remove(k) }
                    else if (s.size < 4) s.add(k) else toast("Maksimal 4 AI")
                    models = s
                }
                fillSettings(col)
            }
            list.addView(row)
        }
        col.addView(list, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        col.addView(outlineButton("Atur ulang tautan percakapan") {
            closePopup(); queue.clear(); pending = null
            toast("Percakapan dan antrean direset")
        })
    }

    private fun section(t: String) = tv(t, 13f, GRAY, true).apply { setPadding(0, dp(22), 0, dp(6)) }

    private fun outlineButton(t: String, onClick: () -> Unit) =
        tv(t, 16f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = rounded(Color.TRANSPARENT, dp(28), dp(1), GRAY)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) }
            setOnClickListener { onClick() }
        }

    private fun toggleRow(title: String, sub: String, value: Boolean, onChange: (Boolean) -> Unit): View {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(12))
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(tv(title, 17f))
        texts.addView(tv(sub, 14f, GRAY))
        row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(12) })
        row.addView(Switch(this).apply {
            isChecked = value
            setOnCheckedChangeListener { _, c -> onChange(c) }
        })
        return row
    }

    private fun chips(opts: List<Pair<String, String>>, cur: String, pick: (String) -> Unit): View {
        val l = LinearLayout(this).apply { setPadding(0, dp(10), 0, dp(6)) }
        opts.forEach { (k, label) ->
            val sel = k == cur
            val c = tv(label, 14f, if (sel) BLUE else Color.WHITE, true).apply {
                setPadding(dp(14), dp(10), dp(14), dp(10))
                background = rounded(Color.TRANSPARENT, dp(20), dp(1), if (sel) BLUE else LINE)
                setOnClickListener { pick(k) }
            }
            l.addView(c, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) })
        }
        return l
    }
}
