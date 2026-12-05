package com.billiardanalyzer.v2.detection

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import android.graphics.RectF
import android.util.Log
import kotlin.math.max
import kotlin.math.min

/**
 * Detects table boundaries, cushions and approximate pocket positions
 * from a screen capture frame. Uses simplified green-dominant region detection.
 */
class TableDetectionEngine {

    companion object {
        private const val TAG = "TableDetectionEngine"
    }

    private var lastTable: Table? = null

    fun detectTable(bitmap: Bitmap): Table? {
        if (bitmap.isRecycled || bitmap.width < 100 || bitmap.height < 100) return lastTable

        val width = bitmap.width
        val height = bitmap.height

        // Find dominant green region (typical billiard cloth)
        var minX = width
        var minY = height
        var maxX = 0
        var maxY = 0
        var greenPixels = 0

        val step = max(2, min(width, height) / 80)

        for (y in 0 until height step step) {
            for (x in 0 until width step step) {
                val pixel = bitmap.getPixel(x, y)
                if (isTableGreen(pixel)) {
                    greenPixels++
                    minX = min(minX, x)
                    minY = min(minY, y)
                    maxX = max(maxX, x)
                    maxY = max(maxY, y)
                }
            }
        }

        if (greenPixels < 50) {
            Log.d(TAG, "Not enough green pixels detected")
            return lastTable
        }

        // Expand a bit and clamp
        val margin = step * 2
        val bounds = RectF(
            (minX - margin).coerceAtLeast(0).toFloat(),
            (minY - margin).coerceAtLeast(0).toFloat(),
            (maxX + margin).coerceAtMost(width - 1).toFloat(),
            (maxY + margin).coerceAtMost(height - 1).toFloat()
        )

        // Approximate 6 pockets for a standard table (corners + sides)
        val pockets = listOf(
            PointF(bounds.left, bounds.top),                          // top-left
            PointF(bounds.centerX(), bounds.top),                     // top-middle
            PointF(bounds.right, bounds.top),                         // top-right
            PointF(bounds.left, bounds.bottom),                       // bottom-left
            PointF(bounds.centerX(), bounds.bottom),                  // bottom-middle
            PointF(bounds.right, bounds.bottom)                       // bottom-right
        )

        val table = Table(
            bounds = bounds,
            pockets = pockets,
            cushionInsets = (bounds.width() * 0.025f).coerceIn(12f, 40f)
        )

        lastTable = table
        Log.d(TAG, "Table detected: $bounds, greenPixels=$greenPixels")
        return table
    }

    private fun isTableGreen(pixel: Int): Boolean {
        val r = Color.red(pixel)
        val g = Color.green(pixel)
        val b = Color.blue(pixel)
        // Typical cloth greens: G dominant, moderate brightness
        return g > r + 15 && g > b + 15 && g in 40..200 && r < 160 && b < 160
    }

    fun getLastTable(): Table? = lastTable

    fun reset() {
        lastTable = null
    }
}
