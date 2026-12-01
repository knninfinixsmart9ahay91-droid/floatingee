package com.nyx.floatingai

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View

/** Layar pilih area: latar digelapkan, area terpilih terang dengan sudut biru dan label ukuran. */
class AreaSelectView(
    ctx: Context,
    private val onDone: (RectF) -> Unit,
    private val onCancel: () -> Unit
) : View(ctx) {

    private val d = ctx.resources.displayMetrics.density
    private val dim = Paint().apply { color = Color.argb(160, 8, 10, 16) }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.5f * d; color = Color.argb(200, 255, 255, 255)
    }
    private val corner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 4f * d; color = Color.parseColor("#4C8DFF")
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(235, 30, 33, 45) }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = 14f * d; textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val path = Path()
    private val brackets = Path()
    private var sx = 0f
    private var sy = 0f
    private var rect: RectF? = null

    private fun pillText(c: Canvas, text: String, cx: Float, cy: Float) {
        val w = txt.measureText(text) + 28f * d
        val h = 32f * d
        c.drawRoundRect(RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), h / 2, h / 2, pill)
        c.drawText(text, cx, cy - (txt.descent() + txt.ascent()) / 2f, txt)
    }

    override fun onDraw(c: Canvas) {
        val sel = rect
        path.reset()
        path.fillType = Path.FillType.EVEN_ODD
        path.addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
        if (sel != null) path.addRoundRect(sel, 10f * d, 10f * d, Path.Direction.CW)
        c.drawPath(path, dim)

        if (sel == null) {
            pillText(c, "Seret untuk memilih area", width / 2f, height * 0.42f)
            return
        }
        c.drawRoundRect(sel, 10f * d, 10f * d, edge)

        val l = minOf(22f * d, sel.width() / 2f, sel.height() / 2f)
        brackets.reset()
        for (sxn in listOf(1f, -1f)) for (syn in listOf(1f, -1f)) {
            val x = if (sxn > 0) sel.left else sel.right
            val y = if (syn > 0) sel.top else sel.bottom
            brackets.moveTo(x, y + syn * l)
            brackets.lineTo(x, y)
            brackets.lineTo(x + sxn * l, y)
        }
        c.drawPath(brackets, corner)

        val label = "${sel.width().toInt()} × ${sel.height().toInt()}"
        val cy = if (sel.top > 48f * d) sel.top - 26f * d else sel.bottom + 26f * d
        val cx = sel.centerX().coerceIn(60f * d, maxOf(60f * d, width - 60f * d))
        pillText(c, label, cx, cy)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.action) {
            MotionEvent.ACTION_DOWN -> { sx = e.x; sy = e.y; rect = RectF(sx, sy, sx, sy); invalidate() }
            MotionEvent.ACTION_MOVE -> {
                rect = RectF(minOf(sx, e.x), minOf(sy, e.y), maxOf(sx, e.x), maxOf(sy, e.y))
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                val sel = rect
                if (sel != null && sel.width() > 30f * d && sel.height() > 30f * d) {
                    onDone(RectF(sel.left / width, sel.top / height, sel.right / width, sel.bottom / height))
                } else onCancel()
            }
            MotionEvent.ACTION_CANCEL -> onCancel()
        }
        return true
    }
}
