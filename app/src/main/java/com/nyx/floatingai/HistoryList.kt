package com.nyx.floatingai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Daftar riwayat scan: tap untuk kirim ulang ke AI, ✕ hapus satu, "Hapus semua" untuk reset. */
class HistoryList(
    private val ctx: Context,
    private val ui: Ui,
    private val store: HistoryStore,
    private val onOpen: (HistoryStore.Entry) -> Unit,
    private val onClose: (() -> Unit)? = null,
    private val limit: Int = Int.MAX_VALUE
) {
    val view = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

    private val fmt = SimpleDateFormat("d MMM, HH:mm", Locale("id", "ID"))
    private val main = Handler(Looper.getMainLooper())
    private var confirm = false

    private fun thumb(f: File): Bitmap? = try {
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 6 })
    } catch (e: Exception) {
        null
    }

    fun refresh() {
        view.removeAllViews()
        val all = store.list()
        val items = all.take(limit)

        val head = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(
            ui.tv("Riwayat (${all.size})", 20f, Color.WHITE, true),
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        if (all.isNotEmpty()) {
            val clear = ui.tv(if (confirm) "Yakin hapus?" else "Hapus semua", 13f,
                if (confirm) Color.parseColor("#FF6B70") else Ui.GRAY, true).apply {
                setPadding(ui.dp(12), ui.dp(7), ui.dp(12), ui.dp(7))
                background = ui.rounded(Color.TRANSPARENT, ui.dp(16), ui.dp(1),
                    if (confirm) Color.parseColor("#FF6B70") else Ui.LINE)
            }
            clear.setOnClickListener {
                if (confirm) {
                    store.clear(); confirm = false; refresh()
                } else {
                    confirm = true; refresh()
                    main.postDelayed({ if (confirm) { confirm = false; refresh() } }, 3000)
                }
            }
            head.addView(clear)
        }
        onClose?.let { close ->
            head.addView(
                IconView(ctx, Ic.CLOSE).also { it.setOnClickListener { close() } },
                LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)).apply { leftMargin = ui.dp(10) }
            )
        }
        view.addView(head)

        if (items.isEmpty()) {
            view.addView(
                ui.tv("Belum ada riwayat. Hasil scan akan tersimpan di sini.", 14f, Ui.GRAY)
                    .apply { setPadding(0, ui.dp(18), 0, ui.dp(8)) }
            )
            return
        }

        items.forEach { e ->
            val row = LinearLayout(ctx).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(ui.dp(10), ui.dp(10), ui.dp(8), ui.dp(10))
                background = ui.rounded(Ui.CARD, ui.dp(16))
                setOnClickListener { onOpen(e) }
            }

            val size = ui.dp(52)
            val img = e.file?.let { name -> store.imageFile(e)?.let { thumb(it) } }
            if (e.mode == "img" && img != null) {
                row.addView(
                    ImageView(ctx).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        background = ui.rounded(Color.parseColor("#1A1C26"), ui.dp(10))
                        clipToOutline = true
                        setImageBitmap(img)
                    },
                    LinearLayout.LayoutParams(size, size).apply { rightMargin = ui.dp(12) }
                )
            } else {
                row.addView(
                    ui.tv(if (e.mode == "img") "?" else "Aa", 16f, Ui.BLUE, true).apply {
                        gravity = Gravity.CENTER
                        background = ui.rounded(Color.parseColor("#1A1C26"), ui.dp(10))
                    },
                    LinearLayout.LayoutParams(size, size).apply { rightMargin = ui.dp(12) }
                )
            }

            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            col.addView(ui.tv(if (e.mode == "img") "Gambar" else "Teks", 15f, Color.WHITE, true))
            col.addView(ui.tv(fmt.format(Date(e.id)), 12f, Ui.GRAY))
            if (e.mode == "txt" && !e.text.isNullOrEmpty()) {
                col.addView(ui.tv(e.text.replace("\n", " "), 13f, Color.parseColor("#C9CDD6")).apply {
                    maxLines = 2; ellipsize = TextUtils.TruncateAt.END
                })
            }
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))

            row.addView(
                IconView(ctx, Ic.CLOSE).colors("#3A3F52", "#242736").also {
                    it.setOnClickListener { store.delete(e.id); refresh() }
                },
                LinearLayout.LayoutParams(ui.dp(28), ui.dp(28)).apply { leftMargin = ui.dp(8) }
            )
            view.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(8) })
        }
    }
}
