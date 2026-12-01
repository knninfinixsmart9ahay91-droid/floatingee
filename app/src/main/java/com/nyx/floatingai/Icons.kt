package com.nyx.floatingai

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

enum class Ic { SCAN, GEAR, SEND, HIDE, CLOSE, MAX, MIN, SPARK, HISTORY, REFRESH, CHECK, ALERT }

/** Ikon bulat yang digambar sendiri (tanpa emoji, tanpa file gambar). */
class IconView(ctx: Context, private var ic: Ic) : View(ctx) {

    var tint: Int = Color.WHITE
    private var bgTop = Color.parseColor("#2E3242")
    private var bgBottom = Color.parseColor("#1A1C26")
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var flat = false
    private var glowColor = 0

    /** Cahaya lembut di sekeliling tombol (hitam = bayangan). Lingkaran dikecilkan agar halo muat. */
    fun glow(hex: String): IconView {
        glowColor = Color.parseColor(hex)
        invalidate()
        return this
    }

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

        val rad = if (glowColor != 0) d * 0.40f else d / 2 - 1f
        if (glowColor != 0) {
            p.style = Paint.Style.FILL
            p.shader = RadialGradient(
                w / 2, h / 2, d / 2,
                Color.argb(120, Color.red(glowColor), Color.green(glowColor), Color.blue(glowColor)),
                Color.argb(0, Color.red(glowColor), Color.green(glowColor), Color.blue(glowColor)),
                Shader.TileMode.CLAMP
            )
            c.drawCircle(w / 2, h / 2, d / 2, p)
            p.shader = null
        }

        // latar bulat gradasi + garis tepi tipis
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, 0f, w, h, bgTop, bgBottom, Shader.TileMode.CLAMP)
        c.drawCircle(w / 2, h / 2, rad, p)
        p.shader = null
        if (!flat) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = maxOf(1f, d * 0.025f)
            p.color = Color.argb(80, 255, 255, 255)
            c.drawCircle(w / 2, h / 2, rad, p)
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
            Ic.CHECK -> {
                val path = Path()
                path.moveTo(-u * 0.85f, 0f)
                path.lineTo(-u * 0.2f, u * 0.65f)
                path.lineTo(u * 0.9f, -u * 0.65f)
                c.drawPath(path, p)
            }
            Ic.ALERT -> {
                c.drawLine(0f, -u * 0.8f, 0f, u * 0.15f, p)
                p.style = Paint.Style.FILL
                c.drawCircle(0f, u * 0.7f, u * 0.14f, p)
            }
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

private fun drawStar(c: Canvas, p: Paint, r: Float, cx: Float, cy: Float) {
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

/**
 * Logo model AI yang digambar sendiri (versi sederhana, bukan emoji dan bukan file gambar).
 * ring = true menampilkan cincin putih (model aktif), active = false meredupkan logo.
 */
class ModelLogo(ctx: Context, private val key: String) : View(ctx) {

    var active = true
        set(v) { field = v; invalidate() }
    var ring = false
        set(v) { field = v; invalidate() }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = ctx.resources.displayMetrics.density

    private fun col(hex: String) {
        p.shader = null
        p.color = Color.parseColor(hex)
        p.alpha = if (active) 255 else 130
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = minOf(w, h) / 2f
        val br = if (ring) r - 3.5f * d else r - 1f

        p.style = Paint.Style.FILL
        col(when (key) {
            "google" -> "#FFFFFF"
            "chatgpt" -> "#10A37F"
            "gemini" -> "#1E2130"
            "claude" -> "#D97757"
            "grok" -> "#0B0B0D"
            else -> "#3A3F52"
        })
        c.drawCircle(w / 2, h / 2, br, p)

        c.save()
        c.translate(w / 2, h / 2)
        val u = br * 0.55f
        p.strokeCap = Paint.Cap.BUTT
        p.strokeJoin = Paint.Join.ROUND

        when (key) {
            "google" -> {
                val sw = u * 0.38f
                val rect = RectF(-u + sw / 2, -u + sw / 2, u - sw / 2, u - sw / 2)
                p.style = Paint.Style.STROKE
                p.strokeWidth = sw
                col("#EA4335"); c.drawArc(rect, 215f, 115f, false, p)
                col("#FBBC05"); c.drawArc(rect, 135f, 80f, false, p)
                col("#34A853"); c.drawArc(rect, 45f, 90f, false, p)
                col("#4285F4"); c.drawArc(rect, 0f, 45f, false, p)
                p.style = Paint.Style.FILL
                c.drawRect(0f, -sw / 2, u, sw / 2, p)
            }
            "chatgpt" -> {
                col("#FFFFFF")
                p.style = Paint.Style.STROKE
                p.strokeWidth = u * 0.2f
                val rr = RectF(-u, -u * 0.42f, u, u * 0.42f)
                for (a in listOf(0f, 60f, 120f)) {
                    c.save(); c.rotate(a)
                    c.drawRoundRect(rr, u * 0.42f, u * 0.42f, p)
                    c.restore()
                }
            }
            "gemini" -> {
                p.style = Paint.Style.FILL
                p.shader = LinearGradient(-u, -u, u, u, Color.parseColor("#4F8BFF"),
                    Color.parseColor("#C58BFF"), Shader.TileMode.CLAMP)
                p.alpha = if (active) 255 else 130
                drawStar(c, p, u * 1.3f, 0f, 0f)
                p.shader = null
            }
            "claude" -> {
                col("#FFF3E8")
                p.style = Paint.Style.STROKE
                p.strokeWidth = u * 0.22f
                p.strokeCap = Paint.Cap.ROUND
                for (i in 0 until 12) {
                    val a = Math.toRadians(i * 30.0)
                    val len = if (i % 2 == 0) u * 1.15f else u * 0.85f
                    c.drawLine(
                        (cos(a) * u * 0.15f).toFloat(), (sin(a) * u * 0.15f).toFloat(),
                        (cos(a) * len).toFloat(), (sin(a) * len).toFloat(), p
                    )
                }
            }
            "grok" -> {
                col("#FFFFFF")
                p.style = Paint.Style.STROKE
                p.strokeWidth = u * 0.24f
                p.strokeCap = Paint.Cap.ROUND
                c.drawCircle(0f, 0f, u * 0.62f, p)
                c.drawLine(-u, u, u, -u, p)
            }
            else -> {
                col("#FFFFFF")
                p.style = Paint.Style.STROKE
                p.strokeWidth = u * 0.16f
                c.drawCircle(0f, 0f, u, p)
                c.rotate(45f)
                p.style = Paint.Style.FILL
                val up = Path()
                up.moveTo(0f, -u * 0.7f); up.lineTo(u * 0.22f, 0f); up.lineTo(-u * 0.22f, 0f); up.close()
                c.drawPath(up, p)
                col("#FFFFFF"); p.alpha = if (active) 140 else 70
                val down = Path()
                down.moveTo(0f, u * 0.7f); down.lineTo(u * 0.22f, 0f); down.lineTo(-u * 0.22f, 0f); down.close()
                c.drawPath(down, p)
            }
        }
        c.restore()

        if (ring) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2f * d
            col("#FFFFFF")
            p.alpha = 235
            c.drawCircle(w / 2, h / 2, r - 1.5f * d, p)
        }
    }
}
