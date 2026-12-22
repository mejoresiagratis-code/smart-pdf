package com.mejoresiagratis.smartpdf.sign

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.annotation.FontRes
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import com.mejoresiagratis.smartpdf.R

/** Firma escrita con el teclado: el texto con letra manuscrita, sobre fondo transparente y sin márgenes. */
object TypedSignature {
    enum class Style(@FontRes val font: Int) { NOTE(R.font.caveat), ELEGANT(R.font.great_vibes) }

    const val MAX_CHARS = 40
    private const val TEXT_PX = 220f
    private const val MAX_WIDTH_PX = 1600f
    private const val PAD_PX = 8

    fun render(ctx: Context, text: String, style: Style, color: Int): Bitmap? {
        val clean = text.trim().take(MAX_CHARS)
        if (clean.isEmpty()) return null
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            typeface = ResourcesCompat.getFont(ctx, style.font)
            textSize = TEXT_PX
        }
        val b = Rect()
        paint.getTextBounds(clean, 0, clean.length, b)
        if (b.width() > MAX_WIDTH_PX) {
            paint.textSize = TEXT_PX * MAX_WIDTH_PX / b.width()
            paint.getTextBounds(clean, 0, clean.length, b)
        }
        if (b.isEmpty) return null
        val bmp = createBitmap(b.width() + 2 * PAD_PX, b.height() + 2 * PAD_PX)
        Canvas(bmp).drawText(clean, (PAD_PX - b.left).toFloat(), (PAD_PX - b.top).toFloat(), paint)
        return bmp
    }
}
