package com.xmrforge

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/**
 * Lightweight Canvas mining animation: a line-icon pickaxe swings onto a rock
 * with spark particles while mining; a gentle pulse when idle.
 * Runs ~30fps only while mining (10fps idle), pauses when hidden/backgrounded.
 * No assets, minimal CPU for low-end phones.
 */
class MiningAnimationView(context: Context) : View(context) {
    var mining: Boolean = false
        set(value) {
            if (field != value) { field = value; schedule() }
        }
    var active: Boolean = true
        set(value) {
            if (field != value) { field = value; schedule() }
        }

    private val handler = Handler(Looper.getMainLooper())
    private var startMs = System.currentTimeMillis()
    private val tick = object : Runnable {
        override fun run() {
            if (!active || !isShown) return
            invalidate()
            handler.postDelayed(this, if (mining) 33L else 100L)
        }
    }

    private val accent = Color.rgb(255, 102, 0)
    private val rockFill = Color.rgb(33, 38, 45)
    private val rockStroke = Color.rgb(88, 96, 105)
    private val dim = Color.rgb(139, 148, 158)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); schedule() }
    override fun onDetachedFromWindow() { handler.removeCallbacks(tick); super.onDetachedFromWindow() }
    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility); schedule()
    }

    private fun schedule() {
        handler.removeCallbacks(tick)
        if (active && isShown) {
            startMs = System.currentTimeMillis()
            handler.post(tick)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        if (w == 0f || h == 0f) return
        val t = (System.currentTimeMillis() - startMs) / 1000f
        val cx = w / 2f
        val groundY = h * 0.86f
        val u = h / 100f // unit

        // Ground line
        stroke.color = rockStroke; stroke.strokeWidth = 2f * u; stroke.alpha = 120
        canvas.drawLine(cx - 34f * u, groundY, cx + 34f * u, groundY, stroke)
        stroke.alpha = 255

        // Idle pulse ring behind rock (gentle), faster glow while mining
        val pulse = if (mining) (0.5f + 0.5f * sin(t * 6.28f)) else (0.5f + 0.5f * sin(t * 2.2f))
        fill.color = accent
        fill.alpha = (18 + 26 * pulse).toInt()
        canvas.drawCircle(cx, groundY - 14f * u, (20f + 3f * pulse) * u, fill)
        fill.alpha = 255

        // Rock (faceted polygon)
        val rock = Path().apply {
            moveTo(cx - 20f * u, groundY)
            lineTo(cx - 15f * u, groundY - 13f * u)
            lineTo(cx - 5f * u, groundY - 20f * u)
            lineTo(cx + 7f * u, groundY - 21f * u)
            lineTo(cx + 16f * u, groundY - 12f * u)
            lineTo(cx + 20f * u, groundY)
            close()
        }
        fill.color = rockFill
        canvas.drawPath(rock, fill)
        stroke.color = rockStroke; stroke.strokeWidth = 2.2f * u
        canvas.drawPath(rock, stroke)
        // Facet lines + orange ore specks
        stroke.strokeWidth = 1.4f * u
        canvas.drawLine(cx - 5f * u, groundY - 20f * u, cx - 2f * u, groundY - 6f * u, stroke)
        canvas.drawLine(cx + 7f * u, groundY - 21f * u, cx + 3f * u, groundY - 7f * u, stroke)
        fill.color = accent
        canvas.drawCircle(cx - 9f * u, groundY - 8f * u, 1.8f * u, fill)
        canvas.drawCircle(cx + 10f * u, groundY - 6f * u, 1.5f * u, fill)
        canvas.drawCircle(cx + 1f * u, groundY - 13f * u, 1.3f * u, fill)

        // Pickaxe swing: pivot above-right of rock, angle oscillates.
        // Idle: rests raised with a slow sway. Mining: full swing, impact at cycle end.
        val cycle = if (mining) 0.85f else 3.2f
        val phase = (t % cycle) / cycle // 0..1
        val swing = if (mining) {
            // ease: raise slowly, strike fast
            val p = if (phase < 0.7f) phase / 0.7f else 1f - (phase - 0.7f) / 0.3f
            -38f + 46f * (p * p)
        } else {
            -34f + 4f * sin(t * 2.2f)
        }
        val pivotX = cx + 16f * u
        val pivotY = groundY - 34f * u
        canvas.save()
        canvas.translate(pivotX, pivotY)
        canvas.rotate(swing)
        canvas.scale(u, u)
        // Handle (from pivot down-left to head)
        stroke.color = dim; stroke.strokeWidth = 3.2f
        canvas.drawLine(6f, 10f, -13f, -9f, stroke)
        // Head: curved double-pointed blade at handle top
        stroke.color = accent; stroke.strokeWidth = 3f
        val head = Path().apply {
            moveTo(-26f, 2f)
            quadTo(-22f, -12f, -11f, -15f)
            quadTo(0f, -12f, 3f, -3f)
        }
        canvas.drawPath(head, stroke)
        val headInner = Path().apply {
            moveTo(-26f, 2f)
            quadTo(-18f, -5f, -11f, -6f)
            quadTo(-4f, -5f, 3f, -3f)
        }
        canvas.drawPath(headInner, stroke)
        canvas.restore()

        // Sparks on impact (mining only, brief window after strike)
        if (mining && phase in 0.68f..0.95f) {
            val sp = (phase - 0.68f) / 0.27f // 0..1
            val ix = cx - 4f * u; val iy = groundY - 20f * u
            fill.color = accent
            for (i in 0 until 7) {
                val ang = -2.6f + i * 0.42f
                val dist = (6f + 13f * sp) * u
                fill.alpha = (255 * (1f - sp)).toInt()
                canvas.drawCircle(
                    ix + cos(ang) * dist, iy + sin(ang) * dist + 6f * sp * sp * u,
                    (1.9f - 1.1f * sp) * u, fill
                )
            }
            fill.alpha = 255
        }
    }
}
