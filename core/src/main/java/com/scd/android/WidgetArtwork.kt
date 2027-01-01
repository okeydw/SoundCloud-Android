package com.scd.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb

internal object WidgetArtwork {
    data class Surfaces(val tile: Bitmap, val wide: Bitmap)

    fun crop(source: Bitmap): Bitmap {
        val target = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888)
        cover(Canvas(target), source, 320f, 320f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return target
    }

    fun surfaces(source: Bitmap?, accent: Int): Surfaces = Surfaces(
        surface(source, accent, false), surface(source, accent, true),
    )

    fun compactTint(source: Bitmap?, accent: Int): Bitmap {
        val width = 480
        val height = 160
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val base = if (source != null && !source.isRecycled) {
            val tiny = Bitmap.createScaledBitmap(source, 1, 1, true)
            val px = tiny.getPixel(0, 0)
            tiny.recycle()
            val r = (Color.red(px) * 0.58f + 20f).toInt().coerceIn(0, 255)
            val g = (Color.green(px) * 0.45f + 16f).toInt().coerceIn(0, 255)
            val b = (Color.blue(px) * 0.42f + 14f).toInt().coerceIn(0, 255)
            Color.rgb(r, g, b)
        } else {
            val r = (Color.red(accent) * 0.36f + 22f).toInt().coerceIn(0, 255)
            val g = (Color.green(accent) * 0.32f + 20f).toInt().coerceIn(0, 255)
            val b = (Color.blue(accent) * 0.32f + 24f).toInt().coerceIn(0, 255)
            Color.rgb(r, g, b)
        }
        val mid = Color.rgb(
            (Color.red(base) * 0.62f).toInt(),
            (Color.green(base) * 0.60f).toInt(),
            (Color.blue(base) * 0.60f).toInt(),
        )
        val end = Color.rgb(22, 18, 17)
        paint.shader = LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(base, mid, end),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = RadialGradient(
            width * 0.16f, height * 0.5f, width * 0.55f,
            intArrayOf(alpha(base, 110), Color.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        return out
    }

    fun soundprintBar(genres: List<GenreShare>): Bitmap {
        val w = 1080
        val h = 36
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val gap = 12f
        val usable = w.toFloat() - gap * (genres.size - 1).coerceAtLeast(0)
        val total = genres.sumOf { it.share.toDouble() }.toFloat().coerceAtLeast(0.01f)
        var x = 0f
        genres.forEach { g ->
            val segW = (usable * (g.share / total)).coerceAtLeast(16f)
            paint.color = g.color.toArgb()
            canvas.drawRoundRect(RectF(x, 0f, (x + segW).coerceAtMost(w.toFloat()), h.toFloat()), 12f, 12f, paint)
            x += segW + gap
        }
        return out
    }

    fun soundprintCard(
        genres: List<GenreShare>,
        energy: Float,
        accent: Int,
        title: String,
        energyLabel: String,
        emptyText: String,
    ): Bitmap {
        val w = 640
        val h = 320
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(Color.rgb(28, 29, 38), Color.rgb(16, 17, 23)),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = RadialGradient(
            w * 0.85f, h * 0.12f, w * 0.65f,
            intArrayOf(alpha(accent, 72), Color.TRANSPARENT),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(title, 34f, 56f, titlePaint)

        if (genres.isEmpty()) {
            val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xAAFFFFFF.toInt()
                textSize = 22f
            }
            canvas.drawText(emptyText, 34f, 128f, emptyPaint)
            return out
        }

        val energyText = "$energyLabel ${(energy * 100f).toInt()}%"
        val energyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(energyText, w - 34f, 56f, energyPaint)

        val barTop = 86f
        val barHeight = 24f
        val barGap = 6f
        val usableWidth = (w - 68f) - barGap * (genres.size - 1).coerceAtLeast(0)
        val total = genres.sumOf { it.share.toDouble() }.toFloat().coerceAtLeast(0.01f)
        var x = 34f
        genres.forEach { g ->
            val segW = (usableWidth * (g.share / total)).coerceAtLeast(10f)
            paint.color = g.color.toArgb()
            canvas.drawRoundRect(RectF(x, barTop, x + segW, barTop + barHeight), 8f, 8f, paint)
            x += segW + barGap
        }

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xEBFFFFFF.toInt()
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val pctPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xA6FFFFFF.toInt()
            textSize = 22f
            textAlign = Paint.Align.RIGHT
        }
        var rowY = 166f
        genres.take(3).forEach { g ->
            paint.color = g.color.toArgb()
            canvas.drawCircle(44f, rowY - 8f, 9f, paint)
            canvas.drawText(g.label.take(28), 66f, rowY, labelPaint)
            canvas.drawText("${(g.share * 100f).toInt()}%", w - 34f, rowY, pctPaint)
            rowY += 50f
        }
        return out
    }

    private fun surface(source: Bitmap?, accent: Int, wide: Boolean): Bitmap {
        val width = if (wide) 480 else 320
        val height = if (wide) 240 else 320
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val w = width.toFloat()
        val h = height.toFloat()
        val bounds = RectF(0f, 0f, w, h)
        canvas.drawColor(Color.rgb(17, 19, 28))
        if (source != null && !source.isRecycled) {
            val texture = if (wide) Bitmap.createScaledBitmap(source, 12, 12, true) else source
            paint.alpha = if (wide) 115 else 255
            cover(canvas, texture, w, h, paint)
            if (texture !== source) texture.recycle()
            paint.alpha = 255
        }
        paint.shader = RadialGradient(w * 0.16f, h * 0.12f, w * 0.85f,
            intArrayOf(alpha(accent, if (source == null) 150 else 55), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        canvas.drawRect(bounds, paint)
        paint.shader = LinearGradient(0f, 0f, if (wide) w else 0f, h,
            intArrayOf(0x16101520, 0x70101520, 0xF20A0C14.toInt()),
            floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(bounds, paint)
        if (!wide) {
            paint.shader = LinearGradient(0f, 0f, 0f, h * 0.55f,
                intArrayOf(0x880A0C14.toInt(), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            canvas.drawRect(bounds, paint)
        }
        if (source == null) {
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.4f
            paint.color = alpha(accent, 48)
            repeat(4) { i -> canvas.drawCircle(w * 0.68f, h * 0.32f, 34f + i * 28f, paint) }
            paint.style = Paint.Style.FILL
        }
        paint.shader = LinearGradient(0f, 0f, w, h * 0.55f,
            intArrayOf(0x18FFFFFF, Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        canvas.drawRect(bounds, paint)
        return out
    }

    private fun cover(canvas: Canvas, source: Bitmap, width: Float, height: Float, paint: Paint) {
        val scale = maxOf(width / source.width, height / source.height)
        val left = (width - source.width * scale) / 2f
        val top = (height - source.height * scale) / 2f
        canvas.drawBitmap(source, null, RectF(left, top, left + source.width * scale, top + source.height * scale), paint)
    }

    private fun alpha(color: Int, alpha: Int): Int = (color and 0x00ffffff) or (alpha shl 24)
}
