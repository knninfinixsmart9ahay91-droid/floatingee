package com.nyx.floatingai

import android.animation.Animator
import android.animation.ObjectAnimator
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var ui: Ui
    private lateinit var content: LinearLayout
    private val anims = mutableListOf<Animator>()

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        actionBar?.hide()
        window.statusBarColor = Color.parseColor("#0F1117")
        window.navigationBarColor = Color.parseColor("#0F1117")
        ui = Ui(this)

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(ui.dp(20), ui.dp(24), ui.dp(20), ui.dp(32))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }
        val root = FrameLayout(this)
        root.addView(AuraView(this), FrameLayout.LayoutParams(-1, -1))
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        root.setOnApplyWindowInsetsListener { _, ins ->
            content.setPadding(
                ui.dp(20), ins.systemWindowInsetTop + ui.dp(16),
                ui.dp(20), ins.systemWindowInsetBottom + ui.dp(32)
            )
            ins
        }
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onPause() {
        super.onPause()
        anims.forEach { it.cancel() }
        anims.clear()
    }

    private fun space(h: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, ui.dp(h))
    }

    private fun render() {
        anims.forEach { it.cancel() }
        anims.clear()
        content.removeAllViews()

        val overlayOk = Settings.canDrawOverlays(this)
        val a11yOk = ScreenshotService.instance != null
        val running = BubbleService.running

        var delay = 0L
        fun add(v: View, lp: LinearLayout.LayoutParams = LinearLayout.LayoutParams(-1, -2)) {
            content.addView(v, lp)
            v.popIn(delay)
            delay += 70
        }

        // ---- logo dengan cincin cahaya ----
        val logoBox = FrameLayout(this)
        logoBox.addView(PulseView(this), FrameLayout.LayoutParams(-1, -1))
        val logo = IconView(this, Ic.SPARK).colors("#7C5CFF", "#3D8BFF")
        logoBox.addView(logo, FrameLayout.LayoutParams(ui.dp(92), ui.dp(92), Gravity.CENTER))
        anims.add(ObjectAnimator.ofFloat(logo, "translationY", -ui.dp(6).toFloat(), ui.dp(6).toFloat()).apply {
            duration = 1800
            repeatMode = android.animation.ValueAnimator.REVERSE
            repeatCount = android.animation.ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        })
        add(logoBox, LinearLayout.LayoutParams(ui.dp(230), ui.dp(210)))

        add(ui.tv("Tanya AI", 32f, Color.WHITE, true).apply { gravity = Gravity.CENTER })
        add(ui.tv("Scan layar, langsung tanya AI.", 15f, Ui.GRAY).apply { gravity = Gravity.CENTER })
        content.addView(space(24))

        add(card("Tampil di atas aplikasi lain", "Agar bubble bisa melayang", overlayOk, "Izinkan") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        content.addView(space(12))
        add(card("Izin screenshot", "Aktifkan 'Tanya AI' di Aksesibilitas", a11yOk, "Buka") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        content.addView(space(24))

        // ---- tombol utama ----
        val c1 = if (running) "#E5484D" else if (overlayOk) "#7C5CFF" else "#3A3F52"
        val c2 = if (running) "#B02A30" else if (overlayOk) "#3D8BFF" else "#2C303F"
        val label = if (running) "Hentikan" else if (overlayOk) "Mulai" else "Izinkan dulu"
        val btn = ShimmerText(this, ui.dp(28).toFloat()).apply {
            text = label
            textSize = 17f
            setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            shimmer = overlayOk
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor(c1), Color.parseColor(c2))
            ).apply { cornerRadius = ui.dp(28).toFloat() }
            setOnClickListener { onMainButton() }
            setOnTouchListener { v, e ->
                if (e.action == MotionEvent.ACTION_DOWN) v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(80).start()
                if (e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL)
                    v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                false
            }
        }
        add(btn, LinearLayout.LayoutParams(-1, ui.dp(56)))
        content.addView(space(28))

        // ---- riwayat ----
        val history = HistoryList(
            this, ui, HistoryStore(this),
            onOpen = { openEntry(it) },
            limit = 5
        )
        history.refresh()
        add(history.view)

        content.addView(space(20))
        add(
            ui.tv(
                "Tap bubble untuk membuka menu. Tombol scan mengambil screenshot dan mengirimnya ke AI. " +
                    "Tombol mata menyembunyikan bubble; tap di tempat yang sama untuk memunculkannya lagi. " +
                    "Riwayat lengkap ada di menu bubble.",
                13f, Ui.GRAY
            ).apply { gravity = Gravity.CENTER }
        )
    }

    private fun startBubble(i: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i) else startService(i)
    }

    private fun onMainButton() {
        if (BubbleService.running) {
            stopService(Intent(this, BubbleService::class.java))
            content.postDelayed({ render() }, 350)
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Izinkan tampil di atas aplikasi lain dulu", Toast.LENGTH_SHORT).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        startBubble(Intent(this, BubbleService::class.java))
        if (ScreenshotService.instance == null) {
            Toast.makeText(this, "Bubble aktif. Aktifkan izin screenshot di Aksesibilitas", Toast.LENGTH_LONG).show()
        }
        moveTaskToBack(true)
    }

    private fun openEntry(e: HistoryStore.Entry) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Izinkan tampil di atas aplikasi lain dulu", Toast.LENGTH_SHORT).show()
            return
        }
        startBubble(
            Intent(this, BubbleService::class.java)
                .setAction(BubbleService.ACTION_OPEN)
                .putExtra(BubbleService.EXTRA_ID, e.id)
        )
        moveTaskToBack(true)
    }

    private fun card(title: String, sub: String, done: Boolean, btn: String, onClick: () -> Unit): View {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14))
            background = ui.rounded(Color.argb(200, 42, 43, 47), ui.dp(20), ui.dp(1), Color.parseColor("#33384A"))
        }
        val st = ui.tv(if (done) "✓" else "!", 16f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(if (done) "#2FBF71" else "#F5A524"))
            }
        }
        row.addView(st, LinearLayout.LayoutParams(ui.dp(30), ui.dp(30)).apply { rightMargin = ui.dp(14) })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(ui.tv(title, 16f, Color.WHITE, true))
        col.addView(ui.tv(sub, 13f, Ui.GRAY))
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        if (!done) {
            row.addView(ui.tv(btn, 13f, Ui.BLUE, true).apply {
                setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8))
                background = ui.rounded(Color.TRANSPARENT, ui.dp(16), ui.dp(1), Ui.BLUE)
                setOnClickListener { onClick() }
            })
        }
        return row
    }
}
