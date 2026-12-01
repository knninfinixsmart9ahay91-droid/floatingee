package com.nyx.floatingai

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

class Ui(private val ctx: Context) {

    companion object {
        val BLUE = Color.parseColor("#4C8DFF")
        val BG = Color.parseColor("#12141B")
        val CARD = Color.parseColor("#1A1D28")
        val LINE = Color.parseColor("#2A2F42")
        val GRAY = Color.parseColor("#9AA0B5")
    }

    fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), ctx.resources.displayMetrics).toInt()

    fun rounded(color: Int, r: Int, stroke: Int = 0, strokeColor: Int = 0) =
        GradientDrawable().apply {
            setColor(color); cornerRadius = r.toFloat()
            if (stroke > 0) setStroke(stroke, strokeColor)
        }

    fun grad(c1: String, c2: String, r: Int) =
        GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Color.parseColor(c1), Color.parseColor(c2))
        ).apply { cornerRadius = r.toFloat() }

    /** Latar panel melayang: gelap, sudut besar, garis tepi tipis. */
    fun panelBg() =
        GradientDrawable().apply {
            setColor(BG); cornerRadius = dp(28).toFloat(); setStroke(dp(1), LINE)
        }

    fun tv(text: String, textSp: Float = 16f, color: Int = Color.WHITE, bold: Boolean = false) =
        TextView(ctx).apply {
            this.text = text; textSize = textSp; setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    fun section(t: String, top: Int = 22) =
        tv(t, 12f, GRAY, true).apply {
            letterSpacing = 0.1f
            setPadding(0, dp(top), 0, dp(6))
        }

    fun card(): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CARD, dp(20), dp(1), LINE)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

    fun outlineButton(t: String, accent: Int = Color.WHITE, onClick: () -> Unit) =
        tv(t, 15f, accent, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(13), dp(16), dp(13))
            background = rounded(
                Color.TRANSPARENT, dp(24), dp(1),
                Color.argb(110, Color.red(accent), Color.green(accent), Color.blue(accent))
            )
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }
            setOnClickListener { onClick() }
        }

    fun toggleRow(title: String, sub: String, value: Boolean, onChange: (Boolean) -> Unit): View {
        val row = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(4))
        }
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(tv(title, 16f))
        texts.addView(tv(sub, 12f, GRAY))
        row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(12) })
        row.addView(ToggleView(ctx, value, onChange), LinearLayout.LayoutParams(dp(46), dp(28)))
        return row
    }

    /** Pilihan segmen: yang aktif berlatar gradasi. */
    fun segmented(opts: List<Pair<String, String>>, cur: String, pick: (String) -> Unit): View {
        val box = LinearLayout(ctx).apply {
            background = rounded(Color.parseColor("#0F1117"), dp(16), dp(1), LINE)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        opts.forEach { (k, label) ->
            val sel = k == cur
            val t = tv(label, 14f, if (sel) Color.WHITE else GRAY, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, dp(10))
                if (sel) background = grad("#7C5CFF", "#3D8BFF", dp(12))
                setOnClickListener { pick(k) }
            }
            box.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
        }
        return box
    }

    fun chips(opts: List<Pair<String, String>>, cur: String, pick: (String) -> Unit): View =
        segmented(opts, cur, pick)
}
