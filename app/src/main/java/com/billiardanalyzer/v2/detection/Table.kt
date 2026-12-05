package com.billiardanalyzer.v2.detection

import android.graphics.PointF
import android.graphics.RectF

/**
 * Represents the billiard table geometry.
 */
data class Table(
    val bounds: RectF,
    val pockets: List<PointF>,
    val cushionInsets: Float = 20f // approximate cushion width in pixels
) {
    val playingArea: RectF
        get() = RectF(
            bounds.left + cushionInsets,
            bounds.top + cushionInsets,
            bounds.right - cushionInsets,
            bounds.bottom - cushionInsets
        )

    fun isInsidePlayingArea(point: PointF): Boolean {
        return playingArea.contains(point.x, point.y)
    }

    fun closestPocket(point: PointF): PointF? {
        return pockets.minByOrNull {
            val dx = it.x - point.x
            val dy = it.y - point.y
            dx * dx + dy * dy
        }
    }
}
