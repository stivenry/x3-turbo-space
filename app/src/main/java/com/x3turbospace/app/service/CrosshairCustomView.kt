package com.x3turbospace.app.service

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import com.x3turbospace.app.core.optimizer.CrosshairConfig
import com.x3turbospace.app.core.optimizer.CrosshairShape

class CrosshairCustomView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    @Volatile
    private var config = CrosshairConfig()

    fun updateConfig(newConfig: CrosshairConfig) {
        this.config = newConfig
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!config.enabled) return

        val density = resources.displayMetrics.density
        val centerX = (width / 2f) + (config.offsetX * density)
        val centerY = (height / 2f) + (config.offsetY * density)
        val size = config.sizeDp * density
        val stroke = config.strokeWidthDp * density

        paint.color = config.colorInt
        paint.strokeWidth = stroke
        paint.alpha = (config.alpha * 255).toInt().coerceIn(0, 255)

        fillPaint.color = config.colorInt
        fillPaint.alpha = (config.alpha * 255).toInt().coerceIn(0, 255)

        when (config.shape) {
            CrosshairShape.CROSS -> {
                val half = size / 2f
                val gap = stroke * 1.2f
                // Horizontal
                canvas.drawLine(centerX - half, centerY, centerX - gap, centerY, paint)
                canvas.drawLine(centerX + gap, centerY, centerX + half, centerY, paint)
                // Vertical
                canvas.drawLine(centerX, centerY - half, centerX, centerY - gap, paint)
                canvas.drawLine(centerX, centerY + gap, centerX, centerY + half, paint)
            }
            CrosshairShape.DOT -> {
                canvas.drawCircle(centerX, centerY, (size / 4f).coerceAtLeast(stroke), fillPaint)
            }
            CrosshairShape.CIRCLE_DOT -> {
                val radius = size / 2.2f
                canvas.drawCircle(centerX, centerY, radius, paint)
                canvas.drawCircle(centerX, centerY, (stroke * 0.9f), fillPaint)
            }
            CrosshairShape.T_RETICLE -> {
                val half = size / 2f
                val gap = stroke * 1.2f
                // Top
                canvas.drawLine(centerX, centerY - half, centerX, centerY - gap, paint)
                // Left & Right
                canvas.drawLine(centerX - half, centerY, centerX - gap, centerY, paint)
                canvas.drawLine(centerX + gap, centerY, centerX + half, centerY, paint)
                // Bottom
                canvas.drawLine(centerX, centerY + gap, centerX, centerY + half, paint)
                // Center Dot
                canvas.drawCircle(centerX, centerY, stroke * 0.8f, fillPaint)
            }
        }
    }
}
