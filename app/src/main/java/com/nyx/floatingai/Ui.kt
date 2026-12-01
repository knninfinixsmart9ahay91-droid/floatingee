package com.nyx.floatingai

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

class Ui(private val ctx: Context) {

    companion object {
        val BLUE = Color.parseColor("#4C8DFF")
        val BG = Color.parseColor("#202124")
        val CARD = Color.parseColor("#2A2B2F")
        val LINE = Color.parseColor("#55585F")
        val GRAY = Color.parseColor("#A8ABB2")
    }

    fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), ctx.resources.displayMetrics).toInt()

    fun rounded(color: Int, r: Int, stroke: Int = 0, strokeColor: Int = 0) =
        GradientDrawable().apply {
            setColor(color); cornerRadius = r.toFloat()
            if (stroke > 0) setStroke(stroke, strokeColor)
        }

    fun tv(text: String, textSp: Float = 16f, color: Int = Color.WHITE, bold: Boolean = false) =
        TextView(ctx).apply {
            this.text = text; textSize = textSp; setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    fun section(t: String) = tv(t, 13f, GRAY, true).apply { setPadding(0, dp(22), 0, dp(6)) }

    fun outlineButton(t: String, onClick: () -> Unit) =
        tv(t, 16f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = rounded(Color.TRANSPARENT, dp(28), dp(1), GRAY)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) }
            setOnClickListener { onClick() }
        }

    fun toggleRow(title: String, sub: String, value: Boolean, onChange: (Boolean) -> Unit): View {
        val row = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(12))
        }
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(tv(title, 17f))
        texts.addView(tv(sub, 14f, GRAY))
        row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(12) })
        row.addView(Switch(ctx).apply {
            isChecked = value
            setOnCheckedChangeListener { _, c -> onChange(c) }
        })
        return row
    }

    fun chips(opts: List<Pair<String, String>>, cur: String, pick: (String) -> Unit): View {
        val l = LinearLayout(ctx).apply { setPadding(0, dp(10), 0, dp(6)) }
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
