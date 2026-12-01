package com.nyx.floatingai

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var ui: Ui
    private lateinit var content: LinearLayout

    private val bgColor = Color.parseColor("#0F1117")

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        actionBar?.hide()
        window.statusBarColor = bgColor
        window.navigationBarColor = bgColor
        ui = Ui(this)

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(ui.dp(20), ui.dp(32), ui.dp(20), ui.dp(32))
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(bgColor)
            isFillViewport = true
            addView(content)
        }
        scroll.setOnApplyWindowInsetsListener { _, ins ->
            content.setPadding(
                ui.dp(20), ins.systemWindowInsetTop + ui.dp(32),
                ui.dp(20), ins.systemWindowInsetBottom + ui.dp(32)
            )
            ins
        }
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun space(h: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, ui.dp(h))
    }

    private fun render() {
        content.removeAllViews()
        val overlayOk = Settings.canDrawOverlays(this)
        val a11yOk = ScreenshotService.instance != null
        val running = BubbleService.running

        content.addView(space(24))
        content.addView(
            IconView(this, Ic.SPARK).colors("#7C5CFF", "#3D8BFF"),
            LinearLayout.LayoutParams(ui.dp(92), ui.dp(92))
        )
        content.addView(space(18))
        content.addView(ui.tv("Tanya AI", 30f, Color.WHITE, true).apply { gravity = Gravity.CENTER })
        content.addView(space(4))
        content.addView(ui.tv("Scan layar, langsung tanya AI.", 15f, Ui.GRAY).apply { gravity = Gravity.CENTER })
        content.addView(space(28))

        content.addView(
            card("Tampil di atas aplikasi lain", "Agar bubble bisa melayang", overlayOk, "Izinkan") {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            },
            LinearLayout.LayoutParams(-1, -2)
        )
        content.addView(space(12))
        content.addView(
            card("Izin screenshot", "Aktifkan 'Tanya AI' di Aksesibilitas", a11yOk, "Buka") {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            },
            LinearLayout.LayoutParams(-1, -2)
        )
        content.addView(space(24))

        val ready = overlayOk
        val c1 = if (running) "#E5484D" else if (ready) "#7C5CFF" else "#3A3F52"
        val c2 = if (running) "#B02A30" else if (ready) "#3D8BFF" else "#2C303F"
        val label = if (running) "Hentikan" else if (ready) "Mulai" else "Izinkan dulu"
        val btn = ui.tv(label, 17f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor(c1), Color.parseColor(c2))
            ).apply { cornerRadius = ui.dp(28).toFloat() }
            setOnClickListener { onMainButton() }
        }
        content.addView(btn, LinearLayout.LayoutParams(-1, ui.dp(56)))

        content.addView(space(24))
        content.addView(
            ui.tv(
                "Tap bubble untuk membuka menu. Tombol scan mengambil screenshot dan mengirimnya ke AI. " +
                    "Tombol mata menyembunyikan bubble; tap di tempat yang sama untuk memunculkannya lagi.",
                13f, Ui.GRAY
            ).apply { gravity = Gravity.CENTER }
        )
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
        val i = Intent(this, BubbleService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i) else startService(i)
        if (ScreenshotService.instance == null) {
            Toast.makeText(this, "Bubble aktif. Aktifkan izin screenshot di Aksesibilitas", Toast.LENGTH_LONG).show()
        }
        moveTaskToBack(true)
    }

    private fun card(title: String, sub: String, done: Boolean, btn: String, onClick: () -> Unit): View {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14))
            background = ui.rounded(Ui.CARD, ui.dp(20), ui.dp(1), Color.parseColor("#33384A"))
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
