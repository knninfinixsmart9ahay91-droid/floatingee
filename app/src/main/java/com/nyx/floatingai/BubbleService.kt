package com.nyx.floatingai

import android.annotation.SuppressLint
import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.*
import android.os.*
import android.provider.Settings
import android.util.Base64
import android.view.*
import android.view.animation.OvershootInterpolator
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
        const val ACTION_OPEN = "com.nyx.floatingai.OPEN"
        const val EXTRA_ID = "id"

        @Volatile
        var running = false
    }

    private class MenuItem(
        val ic: Ic, val label: String, val top: String, val bottom: String,
        val glow: String, val action: () -> Unit
    )

    private lateinit var wm: WindowManager
    private var bubbleView: View? = null
    private lateinit var bubbleParams: WindowManager.LayoutParams

    private var menuOpen = false
    private val menuViews = mutableListOf<View>()
    private var isHidden = false

    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { Prefs(this) }
    private val ui by lazy { Ui(this) }
    private val store by lazy { HistoryStore(this) }

    private val queue = mutableListOf<Bitmap>()
    private var pending: Bitmap? = null
    private var lastFile: File? = null

    private var settingsView: View? = null
    private var historyView: View? = null
    private var panel: PopupPanel? = null
    private var selectView: View? = null

    // =========================================================
    override fun onCreate() {
        super.onCreate()
        running = true
        startForegroundCompat()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        addBubble()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_OPEN) {
            val id = intent.getLongExtra(EXTRA_ID, -1L)
            main.postDelayed({ store.find(id)?.let { reopen(it) } }, 400)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        running = false
        closeMenu(); closeSettings(); closeHistory(); closeSelect()
        panel?.destroy(); panel = null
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
            val channel = NotificationChannel(channelId, "Floating WebS", NotificationManager.IMPORTANCE_MIN)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val n: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Floating WebS aktif")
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
    // Bubble (bulat kecil dengan logo)
    @SuppressLint("ClickableViewAccessibility")
    private fun addBubble() {
        val view = IconView(this, Ic.SPARK).colors("#7C5CFF", "#3D8BFF").glow("#7C5CFF")
        bubbleView = view

        bubbleParams = WindowManager.LayoutParams(
            dp(46), dp(46),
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

    private var menuRight = true
    private var menuAbove = false

    private fun menuParamsFor(index: Int): WindowManager.LayoutParams {
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        val gap = dp(52)
        val sw = resources.displayMetrics.widthPixels
        if (menuRight) {
            p.gravity = Gravity.TOP or Gravity.END
            p.x = sw - (bubbleParams.x + dp(46)) - dp(1)
        } else {
            p.gravity = Gravity.TOP or Gravity.START
            p.x = bubbleParams.x - dp(1)
        }
        p.y = bubbleParams.y - dp(1) + (if (menuAbove) -gap * (index + 1) else gap * (index + 1))
        return p
    }

    private fun toggleMenu() {
        if (menuOpen) { closeMenu(); return }
        val dm = resources.displayMetrics
        menuAbove = bubbleParams.y > dm.heightPixels / 2
        menuRight = bubbleParams.x + dp(23) > dm.widthPixels / 2

        val items = mutableListOf<MenuItem>()
        items.add(MenuItem(Ic.SCAN, "Scan", "#5B8CFF", "#2F5BD6", "#4C8DFF") { onSearch() })
        items.add(MenuItem(Ic.HISTORY, "Riwayat", "#3A3F58", "#1E2130", "#000000") { openHistory() })
        items.add(MenuItem(Ic.GEAR, "Pengaturan", "#3A3F58", "#1E2130", "#000000") { openSettings() })
        if (queue.isNotEmpty() || pending != null)
            items.add(MenuItem(Ic.SEND, "Kirim", "#34D17F", "#1C8F52", "#2FBF71") { sendPending() })
        items.add(MenuItem(Ic.HIDE, "Sembunyikan", "#3A3F58", "#1E2130", "#000000") { hideBubble() })
        items.add(MenuItem(Ic.CLOSE, "Tutup", "#F0545A", "#B02A30", "#E5484D") { stopSelf() })

        items.forEachIndexed { i, item ->
            val row = menuRow(item)
            wm.addView(row, menuParamsFor(i))
            menuViews.add(row)
            popRow(row, i)
        }
        menuOpen = true
    }

    private fun menuRow(item: MenuItem): LinearLayout {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val btn = IconView(this, item.ic).colors(item.top, item.bottom).glow(item.glow)
        val label = ui.tv(item.label, 12f, Color.WHITE, true).apply {
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = ui.rounded(Color.argb(228, 18, 20, 27), dp(14), dp(1), Color.argb(70, 255, 255, 255))
        }
        if (menuRight) {
            row.addView(label, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(2) })
            row.addView(btn, LinearLayout.LayoutParams(dp(48), dp(48)))
        } else {
            row.addView(btn, LinearLayout.LayoutParams(dp(48), dp(48)))
            row.addView(label, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(2) })
        }
        row.setOnClickListener { closeMenu(); item.action() }
        return row
    }

    /** Muncul satu per satu dengan efek membal dari sisi bubble. */
    private fun popRow(row: View, i: Int) {
        row.alpha = 0f; row.scaleX = 0.6f; row.scaleY = 0.6f
        row.post {
            row.pivotX = if (menuRight) row.width.toFloat() else 0f
            row.pivotY = row.height / 2f
            row.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setStartDelay(i * 35L).setDuration(220)
                .setInterpolator(OvershootInterpolator(1.4f)).start()
        }
    }

    private fun hideBubble() {
        isHidden = true
        bubbleView?.alpha = 0f
    }

    private fun repositionMenuIfOpen() {
        if (!menuOpen) return
        menuViews.forEachIndexed { i, v -> runCatching { wm.updateViewLayout(v, menuParamsFor(i)) } }
    }

    private fun closeMenu() {
        menuViews.forEach { runCatching { wm.removeView(it) } }
        menuViews.clear()
        menuOpen = false
    }

    // =========================================================
    // Alur scan (screenshot via Accessibility)
    private fun needAccessibility() {
        toast("Aktifkan 'Floating WebS' di Aksesibilitas, lalu coba lagi")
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
            prefs.batch -> { queue.add(bmp); toast("Terkumpul ${queue.size} layar. Tekan tombol kirim") }
            prefs.auto -> deliver(bmp)
            else -> { pending = bmp; toast("Scan selesai. Tekan tombol kirim") }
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
                    else {
                        store.addText(t.take(1500))
                        showPopup(t.take(1500) + "\n\nJelaskan / jawab teks di atas.", null)
                    }
                }
                .addOnFailureListener { toast("OCR gagal") }
        } else {
            val f = File(cacheDir, "scan.png")
            toast("Menyiapkan gambar...")
            Thread {
                f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                lastFile = f
                val bytes = AutoSend.toJpegBytes(bmp)
                store.addImage(bytes)
                val b64 = AutoSend.b64(bytes)
                main.post { showPopup(null, b64); toast("Gambar dikirim otomatis ke AI") }
            }.start()
        }
    }

    // =========================================================
    // Popup AI
    private fun showPopup(query: String?, imageB64: String?) {
        val keys = prefs.models
        var p = panel
        if (p == null || !p.sameKeys(keys)) {
            p?.destroy()
            p = PopupPanel(this, wm, ui, prefs, keys, { lastFile }, { closePopup() })
            panel = p
        }
        p.open(query, imageB64)
    }

    /** Hanya menyembunyikan jendela; chat tetap hidup di belakang. */
    private fun closePopup() {
        panel?.hide()
    }

    private fun resetChats() {
        panel?.destroy()
        panel = null
        prefs.clearUrls()
    }

    // =========================================================
    // Pilih area (manual / area tetap)
    private fun selectArea(onDone: (RectF) -> Unit) {
        closeSelect()
        val v = AreaSelectView(
            this,
            onDone = { r -> closeSelect(); onDone(r) },
            onCancel = { closeSelect(); toast("Area dibatalkan") }
        )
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
    // Riwayat
    private fun reopen(e: HistoryStore.Entry) {
        closeHistory(); closeSettings()
        if (e.mode == "txt") {
            showPopup((e.text ?: "") + "\n\nJelaskan / jawab teks di atas.", null)
            return
        }
        val f = store.imageFile(e) ?: run { toast("File riwayat hilang"); return }
        Thread {
            lastFile = f
            val b64 = Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)
            main.post { showPopup(null, b64) }
        }.start()
    }

    private fun openHistory() {
        if (historyView != null) return
        val dm = resources.displayMetrics
        val list = HistoryList(this, ui, store, onOpen = { reopen(it) }, onClose = { closeHistory() })
        list.refresh()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            addView(list.view)
        }
        val scroll = ScrollView(this).apply {
            background = ui.panelBg(); addView(col)
        }
        val p = WindowManager.LayoutParams(
            (dm.widthPixels * 0.92).toInt(), (dm.heightPixels * 0.7).toInt(),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        p.gravity = Gravity.CENTER
        wm.addView(scroll, p)
        historyView = scroll
    }

    private fun closeHistory() {
        historyView?.let { runCatching { wm.removeView(it) } }
        historyView = null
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
                resetChats(); queue.clear(); pending = null
                toast("Chat dan antrean direset")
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
