package com.wiggle.layers

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ClockFontStyle(val label: String) {
    ROUNDED("Мягкий"),
    SERIF("Классика"),
    CONDENSED("Высокий"),
    MONO("Техно")
}

enum class ClockVisualMode(val label: String) {
    GLASS("Стекло"),
    OUTLINE("Контур")
}

object GlassClockRenderer {

    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dateFormat = SimpleDateFormat("EEE, d MMM", Locale.getDefault())

    fun renderClockBitmap(
        width: Int = 900,
        height: Int = 460,
        fontStyle: ClockFontStyle = ClockFontStyle.ROUNDED,
        visualMode: ClockVisualMode = ClockVisualMode.GLASS,
        scale: Float = 1.0f
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val now = Date()
        val timeText = timeFormat.format(now)
        val dateText = dateFormat.format(now).uppercase(Locale.getDefault())

        val typeface = when (fontStyle) {
            ClockFontStyle.ROUNDED -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            ClockFontStyle.SERIF -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
            ClockFontStyle.CONDENSED -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
            ClockFontStyle.MONO -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        val cx = width * 0.5f
        val timeSize = 230f * scale.coerceIn(0.6f, 1.4f)
        val timeY = height * 0.58f

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = timeSize
            textAlign = Paint.Align.CENTER
            color = Color.parseColor("#33000000")
        }

        val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = timeSize
            textAlign = Paint.Align.CENTER
        }

        if (visualMode == ClockVisualMode.GLASS) {
            // Soft drop shadow + translucent glass gradient fill + crisp specular rim
            canvas.drawText(timeText, cx, timeY + 8f, shadowPaint)

            timePaint.style = Paint.Style.FILL
            timePaint.shader = LinearGradient(
                0f, timeY - timeSize * 0.8f,
                0f, timeY + 12f,
                intArrayOf(
                    Color.parseColor("#D9FFFFFF"),
                    Color.parseColor("#8CDEE8FF"),
                    Color.parseColor("#59B8CCFF")
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawText(timeText, cx, timeY, timePaint)

            val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.typeface = typeface
                textSize = timeSize
                textAlign = Paint.Align.CENTER
                style = Paint.Style.STROKE
                strokeWidth = 3.5f
                color = Color.parseColor("#99FFFFFF")
            }
            canvas.drawText(timeText, cx, timeY, rimPaint)
        } else {
            // Crisp hollow outline mode (toggled when user taps the clock)
            canvas.drawText(timeText, cx, timeY + 6f, shadowPaint)
            timePaint.style = Paint.Style.STROKE
            timePaint.strokeWidth = 6.5f
            timePaint.color = Color.parseColor("#E6FFFFFF")
            canvas.drawText(timeText, cx, timeY, timePaint)
        }

        val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = Typeface.create(typeface, Typeface.NORMAL)
            textSize = 36f * scale.coerceIn(0.7f, 1.3f)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.12f
            color = Color.parseColor("#CCFFFFFF")
        }
        canvas.drawText(dateText, cx, timeY + 66f * scale, datePaint)

        return bitmap
    }
}
