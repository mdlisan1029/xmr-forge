package com.xmrforge

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View

/** Clean vector line icons drawn programmatically — no emoji, no image assets. */
enum class LineIcon { PICKAXE, WALLET, CHECK, CROSS, PLAY, STOP, WARNING, DOT }

class LineIconDrawable(
    private val icon: LineIcon,
    var color: Int,
    private val sizePx: Int
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    override fun getIntrinsicWidth(): Int = sizePx
    override fun getIntrinsicHeight(): Int = sizePx
    override fun setAlpha(alpha: Int) { paint.alpha = alpha; fillPaint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter; fillPaint.colorFilter = colorFilter
    }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun draw(canvas: Canvas) {
        val b = bounds
        val s = minOf(b.width(), b.height()) / 24f
        canvas.save()
        canvas.translate(b.left + (b.width() - 24f * s) / 2f, b.top + (b.height() - 24f * s) / 2f)
        canvas.scale(s, s)
        paint.color = color
        fillPaint.color = color
        paint.strokeWidth = 1.9f

        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            canvas.drawLine(x1, y1, x2, y2, paint)
        fun path(block: Path.() -> Unit) {
            val p = Path(); p.block(); canvas.drawPath(p, paint)
        }

        when (icon) {
            LineIcon.PICKAXE -> {
                // Curved double-pointed head
                path {
                    moveTo(2.5f, 11f)
                    quadTo(4f, 4.5f, 11f, 2.8f)
                    quadTo(18f, 4.5f, 21.5f, 10f)
                }
                path {
                    moveTo(2.5f, 11f)
                    quadTo(7f, 7.5f, 12f, 7f)
                    quadTo(17f, 7.5f, 21.5f, 10f)
                }
                // Handle
                paint.strokeWidth = 2.4f
                line(8.5f, 21.5f, 14.5f, 8.5f)
            }
            LineIcon.WALLET -> {
                canvas.drawRoundRect(RectF(2.5f, 6f, 21.5f, 19f), 2.5f, 2.5f, paint)
                line(2.5f, 10f, 21.5f, 10f)
                // Card slot with clasp dot
                canvas.drawRoundRect(RectF(14.5f, 12.5f, 21.5f, 16.5f), 1.8f, 1.8f, paint)
                canvas.drawCircle(17.2f, 14.5f, 1.1f, fillPaint)
            }
            LineIcon.CHECK -> path {
                moveTo(4f, 12.5f); lineTo(9.5f, 18f); lineTo(20f, 6f)
            }
            LineIcon.CROSS -> {
                line(5.5f, 5.5f, 18.5f, 18.5f)
                line(18.5f, 5.5f, 5.5f, 18.5f)
            }
            LineIcon.PLAY -> path {
                moveTo(7f, 4.5f); lineTo(19.5f, 12f); lineTo(7f, 19.5f); close()
            }
            LineIcon.STOP -> canvas.drawRoundRect(RectF(6f, 6f, 18f, 18f), 2f, 2f, paint)
            LineIcon.WARNING -> {
                path {
                    moveTo(12f, 3.5f); lineTo(21.5f, 20f); lineTo(2.5f, 20f); close()
                }
                line(12f, 9.5f, 12f, 14.5f)
                canvas.drawCircle(12f, 17.3f, 1.15f, fillPaint)
            }
            LineIcon.DOT -> canvas.drawCircle(12f, 12f, 6f, fillPaint)
        }
        canvas.restore()
    }
}

/** Fixed-size view hosting a [LineIconDrawable]. */
class LineIconView(context: Context, icon: LineIcon, color: Int, sizePx: Int) : View(context) {
    val drawable = LineIconDrawable(icon, color, sizePx)
    init {
        layoutParams = android.widget.LinearLayout.LayoutParams(sizePx, sizePx)
    }
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(drawable.intrinsicWidth, drawable.intrinsicHeight)
    }
    override fun onDraw(canvas: Canvas) {
        drawable.setBounds(0, 0, width, height)
        drawable.draw(canvas)
    }
    fun setIconColor(color: Int) {
        drawable.color = color
        invalidate()
    }
}
