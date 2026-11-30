package com.anant.a36procamera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import kotlin.math.max
import kotlin.math.min

object AutoLightingProcessor {

    fun enhanceLighting(source: Bitmap): Bitmap {
        val avgLuma = estimateAverageLuminance(source)
        val brightnessBoost = when {
            avgLuma < 70f -> 22f
            avgLuma < 110f -> 10f
            avgLuma > 200f -> -10f
            else -> 4f
        }
        val contrastScale = if (avgLuma < 85f) 1.12f else 1.08f
        val saturationScale = 1.10f

        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        val cm = ColorMatrix()
        cm.setSaturation(saturationScale)

        val translate = (-0.5f * contrastScale + 0.5f) * 255f + brightnessBoost
        val toneMatrix = ColorMatrix(
            floatArrayOf(
                contrastScale, 0f, 0f, 0f, translate,
                0f, contrastScale, 0f, 0f, translate,
                0f, 0f, contrastScale, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(toneMatrix)
        paint.colorFilter = ColorMatrixColorFilter(cm)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return output
    }

    private fun estimateAverageLuminance(bitmap: Bitmap): Float {
        val stepX = max(1, bitmap.width / 40)
        val stepY = max(1, bitmap.height / 40)
        var sum = 0.0
        var count = 0
        for (y in 0 until bitmap.height step stepY) {
            for (x in 0 until bitmap.width step stepX) {
                val pixel = bitmap.getPixel(x, y)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                sum += 0.299 * r + 0.587 * g + 0.114 * b
                count++
            }
        }
        return if (count == 0) 128f else min(255f, (sum / count).toFloat())
    }
}
