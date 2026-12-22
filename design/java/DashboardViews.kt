package lucky.design.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.max
import lucky.design.util.resolveThemedColor

private fun Context.dp(value: Float): Float = value * resources.displayMetrics.density

class TrafficChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var upload: List<Long> = emptyList()
    private var download: List<Long> = emptyList()
    private var peakText: String = ""

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.GRAY
        alpha = 70
        strokeWidth = 1f
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(6f, 6f), 0f)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.GRAY
        textSize = 11f * context.resources.displayMetrics.scaledDensity
    }
    private val upLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF34C759.toInt()
        strokeWidth = context.dp(1.6f)
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val downLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF0A84FF.toInt()
        strokeWidth = context.dp(1.6f)
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val upFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF34C759.toInt()
        alpha = 46
        style = Paint.Style.FILL
    }
    private val downFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF0A84FF.toInt()
        alpha = 40
        style = Paint.Style.FILL
    }

    fun setData(upload: List<Long>, download: List<Long>, peakText: String) {
        this.upload = upload
        this.download = download
        this.peakText = peakText
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        val topPad = context.dp(18f)
        val chartH = h - topPad

        for (fraction in floatArrayOf(0f, 0.5f, 1f)) {
            val y = topPad + chartH * fraction
            canvas.drawLine(0f, y, w, y, gridPaint)
        }
        if (peakText.isNotEmpty()) {
            canvas.drawText(peakText, 0f, context.dp(12f), textPaint)
        }

        val peak = max(upload.maxOrNull() ?: 0L, download.maxOrNull() ?: 0L)
        if (peak <= 0L) return

        drawSeries(canvas, download, peak, topPad, chartH, downFillPaint, downLinePaint)
        drawSeries(canvas, upload, peak, topPad, chartH, upFillPaint, upLinePaint)
    }

    private fun drawSeries(
        canvas: Canvas,
        data: List<Long>,
        peak: Long,
        topPad: Float,
        chartH: Float,
        fillPaint: Paint,
        linePaint: Paint
    ) {
        if (data.size < 2) return
        val w = width.toFloat()
        val stepX = w / (data.size - 1)
        val line = Path()
        data.forEachIndexed { index, value ->
            val x = index * stepX
            val y = topPad + chartH * (1f - value.toFloat() / peak.toFloat())
            if (index == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
        val fill = Path(line).apply {
            lineTo(w, topPad + chartH)
            lineTo(0f, topPad + chartH)
            close()
        }
        canvas.drawPath(fill, fillPaint)
        canvas.drawPath(line, linePaint)
    }
}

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
