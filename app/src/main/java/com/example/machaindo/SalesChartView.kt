package com.example.machaindo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import com.example.machaindo.data.model.DailySales
import java.text.NumberFormat
import java.util.Locale

class SalesChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val labelFormat = NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID")).apply {
        maximumFractionDigits = 0
    }
    private var sales: List<DailySales> = emptyList()
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.matcha_border)
        strokeWidth = dp(1f)
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.text_secondary)
        textSize = sp(10f)
        textAlign = Paint.Align.CENTER
    }

    fun setData(points: List<DailySales>) {
        sales = points
        contentDescription = points.joinToString(separator = "; ") {
            "${it.tanggal}: ${labelFormat.format(it.totalPendapatan)} rupiah"
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (sales.isEmpty()) return

        val left = dp(4f)
        val right = width - dp(4f)
        val top = dp(10f)
        val bottom = height - dp(26f)
        if (right <= left || bottom <= top) return

        for (line in 0..3) {
            val y = top + (bottom - top) * line / 3f
            canvas.drawLine(left, y, right, y, gridPaint)
        }

        val maximum = maxOf(1.0, sales.maxOfOrNull { it.totalPendapatan } ?: 0.0)
        val slotWidth = (right - left) / sales.size
        val barWidth = minOf(dp(24f), slotWidth * 0.52f)
        sales.forEachIndexed { index, point ->
            val centerX = left + slotWidth * (index + 0.5f)
            val barHeight = ((bottom - top) * (point.totalPendapatan / maximum) * 0.88).toFloat()
            if (barHeight > 0f) {
                barPaint.color = if (index == sales.lastIndex) {
                    context.getColor(R.color.matcha_orange)
                } else {
                    context.getColor(R.color.green_dark)
                }
                val bar = RectF(
                    centerX - barWidth / 2f,
                    bottom - barHeight,
                    centerX + barWidth / 2f,
                    bottom
                )
                canvas.drawRoundRect(bar, dp(5f), dp(5f), barPaint)
            }
            val dayLabel = point.tanggal.takeLast(2)
            canvas.drawText(dayLabel, centerX, height - dp(7f), labelPaint)
        }
    }

    private fun dp(value: Float): Float = value * density

    private fun sp(value: Float): Float = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP,
        value,
        resources.displayMetrics
    )
}
