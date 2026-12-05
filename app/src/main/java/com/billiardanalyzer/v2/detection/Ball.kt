package com.billiardanalyzer.v2.detection

import android.graphics.PointF
import android.graphics.RectF

/**
 * Represents a detected billiard ball.
 */
data class Ball(
    val id: Int,
    val center: PointF,
    val radius: Float,
    val colorType: BallColor,
    val confidence: Float,
    val boundingBox: RectF = RectF(
        center.x - radius,
        center.y - radius,
        center.x + radius,
        center.y + radius
    ),
    var isMoving: Boolean = false,
    var lastPosition: PointF = PointF(center.x, center.y)
) {
    fun distanceTo(other: Ball): Float {
        val dx = center.x - other.center.x
        val dy = center.y - other.center.y
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    fun updatePosition(newCenter: PointF, newRadius: Float = radius) {
        lastPosition.set(center.x, center.y)
        center.set(newCenter.x, newCenter.y)
        // radius is val, so we recreate if needed in engine
    }
}

enum class BallColor {
    WHITE,      // Cue ball
    SOLID,      // Solid colors (1-7)
    STRIPE,     // Striped (9-15)
    BLACK,      // 8-ball
    UNKNOWN
}
