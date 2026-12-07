package com.example.sakumahasiswa

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

data class ChartSlice(
    val label: String,
    val nilai: Long,
    val warna: Int
)

class DonutChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var slices: List<ChartSlice> = emptyList()
    private var judulTengah = "Total"
    private var nilaiTengah = "Rp0"

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }

    private val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#E5E7EB")
    }

    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6B7280")
        textAlign = Paint.Align.CENTER
    }

    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#111827")
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private val rectF = RectF()

    fun setData(data: List<ChartSlice>, judul: String, nilaiFormat: String) {
        this.slices = data
        this.judulTengah = judul
        this.nilaiTengah = nilaiFormat
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val size = minOf(width, height).toFloat()
        if (size <= 0f) return

        val strokeWidth = size * 0.19f
        arcPaint.strokeWidth = strokeWidth
        emptyPaint.strokeWidth = strokeWidth

        val padding = strokeWidth / 2f + 12f
        val left = (width - size) / 2f + padding
        val top = (height - size) / 2f + padding
        val right = left + size - 2 * padding
        val bottom = top + size - 2 * padding
        rectF.set(left, top, right, bottom)

        val total = slices.sumOf { it.nilai }
        if (total <= 0L) {
            canvas.drawArc(rectF, 0f, 360f, false, emptyPaint)
        } else {
            var startAngle = -90f
            val gapAngle = if (slices.size > 1) 2.2f else 0f

            for (slice in slices) {
                val sweep = (slice.nilai.toFloat() / total.toFloat()) * 360f
                if (sweep > 0f) {
                    arcPaint.color = slice.warna
                    val drawSweep = (sweep - gapAngle).coerceAtLeast(1f)
                    canvas.drawArc(rectF, startAngle, drawSweep, false, arcPaint)
                    startAngle += sweep
                }
            }
        }

        // Teks di tengah lubang donat
        val cx = width / 2f
        val cy = height / 2f
        titlePaint.textSize = size * 0.065f
        valuePaint.textSize = size * 0.082f

        canvas.drawText(judulTengah, cx, cy - size * 0.035f, titlePaint)
        canvas.drawText(nilaiTengah, cx, cy + size * 0.065f, valuePaint)
    }
}