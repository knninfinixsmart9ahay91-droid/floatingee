package com.nyx.floatingai

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.TextView
import kotlin.math.cos
import kotlin.math.sin

/** Muncul pelan dari bawah (dipakai berurutan di layar start). */
fun View.popIn(delayMs: Long) {
    alpha = 0f
    translationY = 48f
    animate().alpha(1f).translationY(0f)
        .setStartDelay(delayMs).setDuration(450)
        .setInterpolator(DecelerateInterpolator()).start()
}

private fun loop(ms: Long, onFrame: (Float) -> Unit): ValueAnimator =
    ValueAnimator.ofFloat(0f, 1f).apply {
        duration = ms
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { onFrame(it.animatedValue as Float) }
    }

/** Latar gelap dengan cahaya ungu/biru yang bergerak pelan. */
class AuraView(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var t = 0f
    private val anim = loop(16000) { t = it; invalidate() }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    private fun blob(c: Canvas, cx: Float, cy: Float, r: Float, rr: Int, g: Int, b: Int, a: Int) {
        p.shader = RadialGradient(cx, cy, r, Color.argb(a, rr, g, b), Color.argb(0, rr, g, b), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, p)
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(Color.parseColor("#0F1117"))
        val w = width.toFloat()
        val h = height.toFloat()
        val a = t * 2.0 * Math.PI
        blob(c, w * (0.2f + 0.15f * sin(a).toFloat()), h * (0.12f + 0.06f * cos(a).toFloat()), w * 0.85f, 124, 92, 255, 120)
        blob(c, w * (0.85f + 0.1f * cos(a).toFloat()), h * (0.5f + 0.08f * sin(a).toFloat()), w * 0.9f, 61, 139, 255, 95)
        blob(c, w * (0.3f + 0.12f * sin(a + 2.0).toFloat()), h * (0.95f + 0.05f * cos(a + 1.0).toFloat()), w * 0.8f, 200, 80, 255, 70)
    }
}

/** Cincin cahaya yang melebar di belakang logo. */
class PulseView(ctx: Context) : View(ctx) {
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private var t = 0f
    private val anim = loop(2800) { t = it; invalidate() }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val maxR = minOf(width, height) / 2f
        glow.shader = RadialGradient(cx, cy, maxR * 0.7f, Color.argb(120, 110, 120, 255),
            Color.argb(0, 110, 120, 255), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, maxR * 0.7f, glow)
        ring.strokeWidth = 2.5f * resources.displayMetrics.density
        for (i in 0 until 3) {
            val f = (t + i / 3f) % 1f
            ring.color = Color.argb(((1f - f) * 110).toInt(), 140, 150, 255)
            c.drawCircle(cx, cy, maxR * (0.32f + 0.68f * f), ring)
        }
    }
}

/** Tombol dengan kilau yang berjalan melintang. */
class ShimmerText(ctx: Context, private val radius: Float) : TextView(ctx) {
    var shimmer = true
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private var t = 0f
    private val anim = loop(2400) { t = it; invalidate() }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        if (!shimmer) return
        val w = width.toFloat()
        val h = height.toFloat()
        val x = -w * 0.4f + w * 1.8f * t
        p.shader = LinearGradient(
            x, 0f, x + w * 0.35f, h * 0.3f,
            intArrayOf(0x00FFFFFF, 0x55FFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP
        )
        c.save()
        path.reset()
        path.addRoundRect(RectF(0f, 0f, w, h), radius, radius, Path.Direction.CW)
        c.clipPath(path)
        c.drawRect(0f, 0f, w, h, p)
        c.restore()
    }
}
