package com.nyx.floatingai

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

enum class Ic { SCAN, GEAR, SEND, HIDE, CLOSE, MAX, MIN, SPARK, HISTORY, REFRESH }

/** Ikon bulat yang digambar sendiri (tanpa emoji, tanpa file gambar). */
class IconView(ctx: Context, private var ic: Ic) : View(ctx) {

    var tint: Int = Color.WHITE
    private var bgTop = Color.parseColor("#2E3242")
    private var bgBottom = Color.parseColor("#1A1C26")
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var flat = false

    /** Gaya datar: satu warna, tanpa garis tepi. */
    fun flat(bg: String): IconView {
        flat = true
        bgTop = Color.parseColor(bg); bgBottom = bgTop
        invalidate()
        return this
    }

    fun colors(top: String, bottom: String): IconView {
        bgTop = Color.parseColor(top); bgBottom = Color.parseColor(bottom)
        invalidate()
        return this
    }

    fun icon(i: Ic) { ic = i; invalidate() }

    private fun star(c: Canvas, r: Float, cx: Float, cy: Float) {
        val k = r * 0.14f
        val path = Path()
        path.moveTo(cx, cy - r)
        path.quadTo(cx + k, cy - k, cx + r, cy)
        path.quadTo(cx + k, cy + k, cx, cy + r)
        path.quadTo(cx - k, cy + k, cx - r, cy)
        path.quadTo(cx - k, cy - k, cx, cy - r)
        path.close()
        c.drawPath(path, p)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val d = minOf(w, h)

        // latar bulat gradasi + garis tepi tipis
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, 0f, w, h, bgTop, bgBottom, Shader.TileMode.CLAMP)
        c.drawCircle(w / 2, h / 2, d / 2 - 1f, p)
        p.shader = null
        if (!flat) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = maxOf(1f, d * 0.025f)
            p.color = Color.argb(80, 255, 255, 255)
            c.drawCircle(w / 2, h / 2, d / 2 - 1f, p)
        }

        val u = d * (if (ic == Ic.SPARK) 0.30f else 0.24f)
        c.save()
        c.translate(w / 2, h / 2)
        p.color = tint
        p.style = Paint.Style.STROKE
        p.strokeWidth = d * 0.07f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND

        when (ic) {
            Ic.SCAN -> {
                val path = Path()
                for (sx in listOf(-1f, 1f)) for (sy in listOf(-1f, 1f)) {
                    path.moveTo(sx * u, sy * u * 0.4f)
                    path.lineTo(sx * u, sy * u)
                    path.lineTo(sx * u * 0.4f, sy * u)
                }
                c.drawPath(path, p)
                p.style = Paint.Style.FILL
                c.drawCircle(0f, 0f, u * 0.32f, p)
            }
            Ic.GEAR -> {
                c.drawCircle(0f, 0f, u * 0.62f, p)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val cs = cos(a).toFloat()
                    val sn = sin(a).toFloat()
                    c.drawLine(cs * u * 0.92f, sn * u * 0.92f, cs * u * 1.25f, sn * u * 1.25f, p)
                }
                p.style = Paint.Style.FILL
                c.drawCircle(0f, 0f, u * 0.2f, p)
            }
            Ic.SEND -> {
                p.style = Paint.Style.FILL
                val path = Path()
                path.moveTo(-u, -u * 0.95f)
                path.lineTo(u * 1.1f, 0f)
                path.lineTo(-u, u * 0.95f)
                path.lineTo(-u * 0.5f, 0f)
                path.close()
                c.drawPath(path, p)
            }
            Ic.HIDE -> {
                val eye = Path()
                eye.moveTo(-u * 1.15f, 0f)
                eye.quadTo(0f, -u * 1.3f, u * 1.15f, 0f)
                eye.quadTo(0f, u * 1.3f, -u * 1.15f, 0f)
                c.drawPath(eye, p)
                p.style = Paint.Style.FILL
                c.drawCircle(0f, 0f, u * 0.32f, p)
                p.style = Paint.Style.STROKE
                c.drawLine(-u * 0.85f, u * 0.95f, u * 0.85f, -u * 0.95f, p)
            }
            Ic.CLOSE -> {
                c.drawLine(-u * 0.75f, -u * 0.75f, u * 0.75f, u * 0.75f, p)
                c.drawLine(-u * 0.75f, u * 0.75f, u * 0.75f, -u * 0.75f, p)
            }
            Ic.MAX -> c.drawRoundRect(RectF(-u * 0.8f, -u * 0.8f, u * 0.8f, u * 0.8f), u * 0.25f, u * 0.25f, p)
            Ic.MIN -> c.drawLine(-u * 0.8f, 0f, u * 0.8f, 0f, p)
            Ic.HISTORY -> {
                c.drawCircle(0f, 0f, u * 1.15f, p)
                c.drawLine(0f, 0f, 0f, -u * 0.7f, p)
                c.drawLine(0f, 0f, u * 0.55f, u * 0.3f, p)
            }
            Ic.REFRESH -> {
                c.drawArc(RectF(-u, -u, u, u), 30f, 290f, false, p)
                val a = Math.toRadians(320.0)
                val ex = (cos(a) * u).toFloat(); val ey = (sin(a) * u).toFloat()
                val tx = (-sin(a)).toFloat(); val ty = cos(a).toFloat()
                val nx = cos(a).toFloat(); val ny = sin(a).toFloat()
                p.style = Paint.Style.FILL
                val head = Path()
                head.moveTo(ex + tx * u * 0.55f, ey + ty * u * 0.55f)
                head.lineTo(ex + nx * u * 0.45f, ey + ny * u * 0.45f)
                head.lineTo(ex - nx * u * 0.45f, ey - ny * u * 0.45f)
                head.close()
                c.drawPath(head, p)
            }
            Ic.SPARK -> {
                p.style = Paint.Style.FILL
                star(c, u * 1.05f, -u * 0.12f, u * 0.12f)
                star(c, u * 0.45f, u * 0.85f, -u * 0.8f)
            }
        }
        c.restore()
    }
}

/** Lencana kecil untuk memilih model AI (huruf + warna merek). */
class ModelBadge(ctx: Context, private val glyph: String, private val color: Int) : View(ctx) {

    var selected = false
        set(v) { field = v; invalidate() }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    private val density = ctx.resources.displayMetrics.density

    private fun lighten(c: Int): Int = Color.argb(
        255,
        minOf(255, Color.red(c) + 55), minOf(255, Color.green(c) + 55), minOf(255, Color.blue(c) + 55)
    )

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = minOf(w, h) / 2f
        val inner = r - 4f * density
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, 0f, w, h, lighten(color), color, Shader.TileMode.CLAMP)
        p.alpha = if (selected) 255 else 120
        c.drawCircle(w / 2, h / 2, inner, p)
        p.shader = null
        if (selected) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2f * density
            p.color = Color.WHITE
            p.alpha = 235
            c.drawCircle(w / 2, h / 2, r - 1.5f * density, p)
        }
        tp.textSize = inner * 1.05f
        tp.alpha = if (selected) 255 else 190
        c.drawText(glyph, w / 2, h / 2 - (tp.descent() + tp.ascent()) / 2f, tp)
    }
}
