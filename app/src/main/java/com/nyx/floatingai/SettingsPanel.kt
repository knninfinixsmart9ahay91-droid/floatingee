package com.nyx.floatingai

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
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

    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(top) }

    private fun label(t: String) = ui.tv(t, 13f, Ui.GRAY).apply { setPadding(0, ui.dp(14), 0, ui.dp(6)) }

    private fun hint(t: String) =
        ui.tv(t, 12f, Color.parseColor("#6E7488")).apply { setPadding(0, ui.dp(6), 0, 0) }

    private fun pill(t: String, onClick: () -> Unit) =
        ui.tv(t, 13f, Ui.BLUE, true).apply {
            setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8))
            background = ui.rounded(Color.TRANSPARENT, ui.dp(16), ui.dp(1), Ui.BLUE)
            setOnClickListener { onClick() }
        }

    fun build(): ScrollView {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(20))
        }
        val scroll = ScrollView(ctx).apply {
            background = ui.panelBg()
            isVerticalScrollBarEnabled = false
            clipToOutline = true
            addView(col)
        }
        fill(col)
        return scroll
    }

    private fun fill(col: LinearLayout) {
        col.removeAllViews()

        // ---- header ----
        val head = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(
            IconView(ctx, Ic.SPARK).colors("#7C5CFF", "#3D8BFF"),
            LinearLayout.LayoutParams(ui.dp(34), ui.dp(34))
        )
        val titles = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ui.dp(10), 0, 0, 0)
        }
        titles.addView(ui.tv("Floating WebS", 18f, Color.WHITE, true))
        titles.addView(ui.tv("Pengaturan", 13f, Ui.GRAY))
        head.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(
            IconView(ctx, Ic.CLOSE).flat("#2E1F27").also {
                it.tint = Color.parseColor("#FF8A8F")
                it.setOnClickListener { onClose() }
            },
            LinearLayout.LayoutParams(ui.dp(32), ui.dp(32))
        )
        col.addView(head)

        // ---- izin screenshot ----
        if (ScreenshotService.instance == null) {
            val warn = ui.card()
            val row = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(
                IconView(ctx, Ic.ALERT).flat("#3A2C12").also { it.tint = Color.parseColor("#F5A524") },
                LinearLayout.LayoutParams(ui.dp(30), ui.dp(30)).apply { rightMargin = ui.dp(12) }
            )
            val t = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            t.addView(ui.tv("Izin screenshot belum aktif", 15f, Color.WHITE, true))
            t.addView(ui.tv("Aktifkan 'Floating WebS' di Aksesibilitas", 12f, Ui.GRAY))
            row.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(pill("Buka") {
                ctx.startActivity(
                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            })
            warn.addView(row)
            col.addView(warn, lp(14))
        }

        // ---- kartu scan ----
        val scan = ui.card()
        scan.addView(ui.section("SCAN", 0))
        scan.addView(label("Kirim sebagai"))
        scan.addView(ui.segmented(listOf("img" to "Gambar", "txt" to "Teks"), prefs.mode) {
            prefs.mode = it; fill(col)
        })
        scan.addView(hint(
            if (prefs.mode == "img") "Kirim screenshot ke AI"
            else "Baca teks layar (OCR), lalu kirim teksnya ke AI"
        ))

        scan.addView(label("Area scan"))
        scan.addView(ui.segmented(
            listOf("full" to "Penuh", "fixed" to "Area tetap", "manual" to "Manual"), prefs.cap
        ) { prefs.cap = it; fill(col) })
        scan.addView(hint(when (prefs.cap) {
            "full" -> "Tiap scan mengirim seluruh layar"
            "fixed" -> "Tiap scan mengambil area yang sudah disimpan"
            else -> "Tiap scan, kamu memilih area dulu"
        }))
        if (prefs.cap == "fixed") scan.addView(ui.outlineButton("Atur ulang area tetap", Ui.BLUE) { onResetArea() })

        scan.addView(ui.toggleRow("Kirim otomatis", "Langsung kirim ke AI setelah scan", prefs.auto) {
            prefs.auto = it
        })
        scan.addView(ui.toggleRow(
            "Kumpulkan dulu",
            "Ambil beberapa layar, digabung jadi 1 gambar, lalu kirim lewat tombol kirim di menu bubble.",
            prefs.batch
        ) { prefs.batch = it; onBatchChange() })
        col.addView(scan, lp(14))

        // ---- kartu model ----
        val mc = ui.card()
        mc.addView(ui.section("MODEL AI", 0))
        mc.addView(ui.toggleRow(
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
            background = ui.rounded(Color.parseColor("#12141B"), ui.dp(16), ui.dp(1), Ui.LINE)
        }
        var first = true
        for ((k, m) in AI_MODELS) {
            val on = prefs.models.contains(k)
            if (!first) {
                list.addView(View(ctx).apply { setBackgroundColor(Ui.LINE) }, LinearLayout.LayoutParams(-1, ui.dp(1)))
            }
            first = false
            val row = LinearLayout(ctx).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(ui.dp(12), ui.dp(10), ui.dp(14), ui.dp(10))
            }
            row.addView(ModelLogo(ctx, k), LinearLayout.LayoutParams(ui.dp(34), ui.dp(34)).apply { rightMargin = ui.dp(12) })
            row.addView(ui.tv(m.name, 16f), LinearLayout.LayoutParams(0, -2, 1f))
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
        mc.addView(list, lp(10))
        col.addView(mc, lp(14))

        // ---- reset ----
        col.addView(ui.outlineButton("Atur ulang chat", Color.parseColor("#FF8A8F")) { onReset() })
    }
}
