package lucky.design.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import lucky.design.util.resolveThemedColor

private fun Context.dp(value: Float): Float = value * resources.displayMetrics.density

class DistributionBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var segments: List<Pair<Float, Int>> = emptyList()

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    fun setSegments(segments: List<Pair<Float, Int>>) {
        this.segments = segments
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val radius = h / 2f

        val clip = Path().apply {
            addRoundRect(RectF(0f, 0f, w, h), radius, radius, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clip)

        paint.color = Color.GRAY
        paint.alpha = 40
        canvas.drawRect(0f, 0f, w, h, paint)

        var x = 0f
        for ((fraction, color) in segments) {
            if (fraction <= 0f) continue
            val segW = w * fraction.coerceAtMost(1f)
            paint.color = color
            paint.alpha = 255
            canvas.drawRect(x, 0f, x + segW, h, paint)
            x += segW
            if (x >= w) break
        }
        canvas.restore()
    }
}

class RingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var fraction: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.resolveThemedColor(com.google.android.material.R.attr.colorSecondary)
        alpha = 36
        style = Paint.Style.STROKE
        strokeWidth = context.dp(9f)
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.resolveThemedColor(com.google.android.material.R.attr.colorSecondary)
        style = Paint.Style.STROKE
        strokeWidth = context.dp(9f)
        strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val stroke = context.dp(9f)
        val size = minOf(width, height).toFloat()
        if (size <= stroke) return
        val inset = stroke / 2f + context.dp(2f)
        val rect = RectF(
            (width - size) / 2f + inset,
            (height - size) / 2f + inset,
            (width + size) / 2f - inset,
            (height + size) / 2f - inset
        )
        canvas.drawArc(rect, 0f, 360f, false, trackPaint)
        if (fraction > 0f) {
            canvas.drawArc(rect, -90f, 360f * fraction, false, arcPaint)
        }
    }
}
