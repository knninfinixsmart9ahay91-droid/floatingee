package com.nyx.floatingai

import android.animation.Animator
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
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
    private lateinit var prefs: Prefs
    private lateinit var content: LinearLayout
    private val anims = mutableListOf<Animator>()

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        actionBar?.hide()
        window.statusBarColor = Color.parseColor("#0F1117")
        window.navigationBarColor = Color.parseColor("#0F1117")
        ui = Ui(this)
        prefs = Prefs(this)

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(32))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(content)
        }
        val root = FrameLayout(this)
        root.addView(AuraView(this), FrameLayout.LayoutParams(-1, -1))
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        root.setOnApplyWindowInsetsListener { _, ins ->
            content.setPadding(
                ui.dp(18), ins.systemWindowInsetTop + ui.dp(12),
                ui.dp(18), ins.systemWindowInsetBottom + ui.dp(32)
            )
            ins
        }
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        render(true)
    }

    override fun onPause() {
        super.onPause()
        anims.forEach { it.cancel() }
        anims.clear()
    }

    private fun space(h: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, ui.dp(h))
    }

    private fun press(v: View) {
        v.setOnTouchListener { x, e ->
            if (e.action == MotionEvent.ACTION_DOWN) x.animate().scaleX(0.94f).scaleY(0.94f).setDuration(80).start()
            if (e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL)
                x.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
            false
        }
    }

    private fun render(animated: Boolean) {
        anims.forEach { it.cancel() }
        anims.clear()
        content.removeAllViews()

        val overlayOk = Settings.canDrawOverlays(this)
        val a11yOk = ScreenshotService.instance != null
        val running = BubbleService.running

        var delay = 0L
        fun add(v: View, lp: LinearLayout.LayoutParams = LinearLayout.LayoutParams(-1, -2)) {
            content.addView(v, lp)
            if (animated) { v.popIn(delay); delay += 60 }
        }
        fun lpTop(top: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(top) }

        // ---- bar atas ----
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val mini = IconView(this, Ic.SPARK).colors("#7C5CFF", "#3D8BFF")
        top.addView(mini, LinearLayout.LayoutParams(ui.dp(34), ui.dp(34)))
        top.addView(
            ui.tv("Floating WebS", 18f, Color.WHITE, true).apply { setPadding(ui.dp(10), 0, 0, 0) },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        top.addView(statusPill(running))
        add(top)

        // ---- tombol daya ----
        val power = PowerView(this).apply {
            on = running
            setOnClickListener { onMainButton() }
        }
        press(power)
        anims.add(ObjectAnimator.ofFloat(power, "translationY", -ui.dp(4).toFloat(), ui.dp(4).toFloat()).apply {
            duration = 2200
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        })
        add(power, LinearLayout.LayoutParams(ui.dp(240), ui.dp(240)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = ui.dp(8)
        })

        add(ui.tv(if (running) "Sedang aktif" else "Siap digunakan", 24f, Color.WHITE, true)
            .apply { gravity = Gravity.CENTER })
        add(
            ui.tv(
                when {
                    !overlayOk -> "Izinkan tampil di atas aplikasi lain dulu."
                    running -> "Bubble melayang di layar. Tap bubble untuk membuka menu."
                    else -> "Tap tombol daya untuk memunculkan bubble."
                }, 14f, Ui.GRAY
            ).apply { gravity = Gravity.CENTER },
            lpTop(4)
        )

        // ---- izin ----
        val perms = ui.card()
        perms.addView(permRow("Tampil di atas aplikasi lain", "Agar bubble bisa melayang", overlayOk, "Izinkan") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        perms.addView(
            View(this).apply { setBackgroundColor(Ui.LINE) },
            LinearLayout.LayoutParams(-1, ui.dp(1)).apply { topMargin = ui.dp(12); bottomMargin = ui.dp(12) }
        )
        perms.addView(permRow("Izin screenshot", "Aktifkan 'Floating WebS' di Aksesibilitas", a11yOk, "Buka") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        add(perms, lpTop(24))

        // ---- pengaturan cepat ----
        val qs = ui.card()
        qs.addView(ui.section("PENGATURAN CEPAT", 0))
        qs.addView(ui.tv("Kirim sebagai", 13f, Ui.GRAY).apply { setPadding(0, ui.dp(6), 0, ui.dp(6)) })
        qs.addView(ui.segmented(listOf("img" to "Gambar", "txt" to "Teks"), prefs.mode) {
            prefs.mode = it; render(false)
        })
        qs.addView(ui.tv("Area scan", 13f, Ui.GRAY).apply { setPadding(0, ui.dp(14), 0, ui.dp(6)) })
        qs.addView(ui.segmented(
            listOf("full" to "Penuh", "fixed" to "Area tetap", "manual" to "Manual"), prefs.cap
        ) { prefs.cap = it; render(false) })
        qs.addView(ui.toggleRow("Kirim otomatis", "Langsung kirim ke AI setelah scan", prefs.auto) {
            prefs.auto = it
        })
        add(qs, lpTop(14))

        // ---- riwayat ----
        val history = HistoryList(
            this, ui, HistoryStore(this),
            onOpen = { openEntry(it) },
            limit = 5
        )
        history.refresh()
        add(history.view, lpTop(22))

        add(
            ui.tv(
                "Tombol mata di menu bubble menyembunyikan bubble. Tap di tempat yang sama untuk memunculkannya lagi. " +
                    "Riwayat lengkap ada di menu bubble.",
                12f, Color.parseColor("#6E7488")
            ).apply { gravity = Gravity.CENTER },
            lpTop(22)
        )
    }

    private fun statusPill(running: Boolean): View {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6))
            background = ui.rounded(Color.parseColor(if (running) "#16372B" else "#242736"), ui.dp(16))
        }
        row.addView(
            View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor(if (running) "#2FD58B" else "#6E7488"))
                }
            },
            LinearLayout.LayoutParams(ui.dp(8), ui.dp(8)).apply { rightMargin = ui.dp(7) }
        )
        row.addView(ui.tv(if (running) "AKTIF" else "MATI", 12f,
            Color.parseColor(if (running) "#2FD58B" else "#9AA0B5"), true))
        return row
    }

    private fun permRow(title: String, sub: String, ok: Boolean, btn: String, onClick: () -> Unit): View {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val icon = IconView(this, if (ok) Ic.CHECK else Ic.ALERT)
            .flat(if (ok) "#16372B" else "#3A2C12")
        icon.tint = Color.parseColor(if (ok) "#2FD58B" else "#F5A524")
        row.addView(icon, LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)).apply { rightMargin = ui.dp(12) })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(ui.tv(title, 15f, Color.WHITE, true))
        col.addView(ui.tv(sub, 12f, Ui.GRAY))
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        if (!ok) {
            row.addView(ui.tv(btn, 13f, Ui.BLUE, true).apply {
                setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8))
                background = ui.rounded(Color.TRANSPARENT, ui.dp(16), ui.dp(1), Ui.BLUE)
                setOnClickListener { onClick() }
            })
        }
        return row
    }

    private fun startBubble(i: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i) else startService(i)
    }

    private fun onMainButton() {
        if (BubbleService.running) {
            stopService(Intent(this, BubbleService::class.java))
            content.postDelayed({ render(false) }, 350)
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
}
