package com.nyx.floatingai

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

class SettingsPanel(
    private val ctx: Context,
    private val ui: Ui,
    private val prefs: Prefs,
    private val onClose: () -> Unit,
    private val onBatchChange: () -> Unit,
    private val onResetArea: () -> Unit,
    private val onReset: () -> Unit
) {

    fun build(): ScrollView {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(20), ui.dp(18), ui.dp(20), ui.dp(18))
        }
        val scroll = ScrollView(ctx).apply {
            background = ui.rounded(Ui.BG, ui.dp(24)); addView(col)
        }
        fill(col)
        return scroll
    }

    private fun fill(col: LinearLayout) {
        col.removeAllViews()
        val head = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(ui.tv("Tanya AI", 22f, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(
            IconView(ctx, Ic.CLOSE).flat("#2E1F27").also {
                it.tint = 0xFFFF8A8F.toInt()
                it.setOnClickListener { onClose() }
            },
            LinearLayout.LayoutParams(ui.dp(32), ui.dp(32))
        )
        col.addView(head)
        col.addView(ui.tv("Tanya AI tentang isi layar", 14f, Ui.GRAY))

        if (ScreenshotService.instance == null) {
            col.addView(ui.outlineButton("Aktifkan izin screenshot") {
                ctx.startActivity(
                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            })
        }

        col.addView(ui.toggleRow("Kirim Otomatis", "Kirim ke AI otomatis setelah Anda scan", prefs.auto) {
            prefs.auto = it
        })

        col.addView(ui.chips(listOf("img" to "Gambar", "txt" to "Teks"), prefs.mode) {
            prefs.mode = it; fill(col)
        })
        col.addView(ui.tv(
            if (prefs.mode == "img") "Kirim screenshot ke AI"
            else "Baca teks layar (OCR), lalu kirim teksnya ke AI", 14f, Ui.GRAY))

        col.addView(ui.section("PENGAMBILAN"))
        col.addView(ui.chips(
            listOf("full" to "Layar penuh", "fixed" to "Area tetap", "manual" to "Pilih manual"), prefs.cap
        ) { prefs.cap = it; fill(col) })
        col.addView(ui.tv(when (prefs.cap) {
            "full" -> "Tiap scan langsung mengirim seluruh layar"
            "fixed" -> "Tiap scan mengambil area yang sudah disimpan"
            else -> "Tiap scan, Anda memilih area dulu"
        }, 14f, Ui.GRAY))
        if (prefs.cap == "fixed") col.addView(ui.outlineButton("Atur ulang area tetap") { onResetArea() })

        col.addView(ui.toggleRow(
            "Kumpulkan dulu",
            "Ambil beberapa layar, lalu kirim sekaligus. Semua layar digabung jadi 1 gambar. Kirim lewat tombol kirim di menu bubble.",
            prefs.batch
        ) { prefs.batch = it; onBatchChange() })

        col.addView(ui.section("MODEL"))
        col.addView(ui.toggleRow(
            "Multi model",
            "Mati: 1 AI (tercepat). Nyala: 2–4 AI sekaligus untuk membandingkan jawaban.",
            prefs.multi
        ) {
            prefs.multi = it
            val cur = prefs.models
            prefs.models = if (!it) cur.take(1)
            else (cur + "google" + "chatgpt").distinct().take(maxOf(2, cur.size))
            fill(col)
        })

        val list = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ui.rounded(Ui.CARD, ui.dp(16))
        }
        for ((k, m) in AI_MODELS) {
            val on = prefs.models.contains(k)
            val row = LinearLayout(ctx).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14))
            }
            row.addView(ModelLogo(ctx, k), LinearLayout.LayoutParams(ui.dp(34), ui.dp(34)).apply { rightMargin = ui.dp(12) })
            row.addView(ui.tv(m.name, 17f), LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(View(ctx).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    if (on) setColor(Ui.BLUE) else { setColor(0); setStroke(ui.dp(2), Ui.LINE) }
                }
            }, LinearLayout.LayoutParams(ui.dp(20), ui.dp(20)))
            row.setOnClickListener {
                if (!prefs.multi) prefs.models = listOf(k)
                else {
                    val s = prefs.models.toMutableList()
                    if (on) { if (s.size > 1) s.remove(k) }
                    else if (s.size < 4) s.add(k)
                    else Toast.makeText(ctx, "Maksimal 4 AI", Toast.LENGTH_SHORT).show()
                    prefs.models = s
                }
                fill(col)
            }
            list.addView(row)
        }
        col.addView(list, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(8) })

        col.addView(ui.outlineButton("Atur ulang tautan percakapan") { onReset() })
    }
}
