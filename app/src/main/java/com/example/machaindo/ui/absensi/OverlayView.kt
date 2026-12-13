package com.example.machaindo.ui.absensi

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

class OverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val boxPaint = Paint().apply {
        color = Color.parseColor("#4CAF50")
        style = Paint.Style.STROKE
        strokeWidth = 8f
        isAntiAlias = true
    }

    private val textPaint = Paint().apply {
        color = Color.WHITE
        textSize = 44f
        isAntiAlias = true
        setShadowLayer(4f, 2f, 2f, Color.BLACK)
    }

    private val backgroundPaint = Paint().apply {
        color = Color.parseColor("#B3000000")
        style = Paint.Style.FILL
    }

    private val boxRect = RectF()
    var detectedLabel: String = "Mendeteksi Barista..."
        set(value) {
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val width = width.toFloat()
        val height = height.toFloat()

        // Bounding box di bagian tengah layar untuk posisi wajah barista
        val boxWidth = width * 0.7f
        val boxHeight = height * 0.5f
        val left = (width - boxWidth) / 2f
        val top = (height - boxHeight) / 2f - 40f
        val right = left + boxWidth
        val bottom = top + boxHeight

        boxRect.set(left, top, right, bottom)

        // Gambar kotak bounding box
        canvas.drawRoundRect(boxRect, 32f, 32f, boxPaint)

        // Gambar latar belakang teks label di atas bounding box
        val textWidth = textPaint.measureText(detectedLabel)
        val textBgRect = RectF(
            left + (boxWidth - textWidth - 40f) / 2f,
            top - 90f,
            left + (boxWidth + textWidth + 40f) / 2f,
            top - 10f
        )
        canvas.drawRoundRect(textBgRect, 16f, 16f, backgroundPaint)

        // Gambar teks label
        canvas.drawText(
            detectedLabel,
            textBgRect.left + 20f,
            textBgRect.bottom - 20f,
            textPaint
        )
    }
}
