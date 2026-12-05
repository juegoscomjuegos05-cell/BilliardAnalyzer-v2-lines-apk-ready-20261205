package com.billiardanalyzer.v2.trajectory

import android.graphics.PointF
import android.graphics.RectF
import com.billiardanalyzer.v2.detection.Ball
import com.billiardanalyzer.v2.detection.BallColor
import com.billiardanalyzer.v2.detection.Table
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Calculates geometric trajectories and cushion reflections.
 */
class TrajectoryCalculator {

    data class TrajectorySegment(
        val start: PointF,
        val end: PointF,
        val isPrimary: Boolean = true,
        val isReflection: Boolean = false
    )

    data class TrajectoryResult(
        val primaryPath: List<TrajectorySegment>,
        val alternativePaths: List<List<TrajectorySegment>>,
        val cueBall: Ball?,
        val targetBalls: List<Ball>
    )

    /**
     * Compute trajectories from the cue ball (white) toward possible targets
     * and show cushion reflections.
     */
    fun calculate(
        balls: List<Ball>,
        table: Table?,
        maxReflections: Int = 2,
        aimAngleDegrees: Float? = null // optional user aim override
    ): TrajectoryResult {
        val cue = balls.firstOrNull { it.colorType == BallColor.WHITE }
            ?: balls.firstOrNull()

        if (cue == null || table == null) {
            return TrajectoryResult(emptyList(), emptyList(), cue, emptyList())
        }

        val targets = balls.filter { it.id != cue.id }
        val primary = mutableListOf<TrajectorySegment>()
        val alternatives = mutableListOf<List<TrajectorySegment>>()

        // If an explicit aim angle is given, use that direction
        val direction = if (aimAngleDegrees != null) {
            val rad = Math.toRadians(aimAngleDegrees.toDouble())
            PointF(cos(rad).toFloat(), sin(rad).toFloat())
        } else {
            // Default: aim toward nearest ball or table center
            val nearest = targets.minByOrNull { cue.distanceTo(it) }
            if (nearest != null) {
                normalize(PointF(nearest.center.x - cue.center.x, nearest.center.y - cue.center.y))
            } else {
                PointF(1f, 0f)
            }
        }

        // Primary path with reflections
        primary.addAll(
            computePathWithReflections(
                start = cue.center,
                direction = direction,
                table = table,
                maxBounces = maxReflections,
                isPrimary = true
            )
        )

        // Alternative paths toward other nearby balls
        targets.sortedBy { cue.distanceTo(it) }
            .take(3)
            .forEach { target ->
                val dir = normalize(
                    PointF(target.center.x - cue.center.x, target.center.y - cue.center.y)
                )
                val path = computePathWithReflections(
                    start = cue.center,
                    direction = dir,
                    table = table,
                    maxBounces = 1,
                    isPrimary = false
                )
                if (path.isNotEmpty()) {
                    alternatives.add(path)
                }
            }

        return TrajectoryResult(primary, alternatives, cue, targets)
    }

    private fun computePathWithReflections(
        start: PointF,
        direction: PointF,
        table: Table,
        maxBounces: Int,
        isPrimary: Boolean
    ): List<TrajectorySegment> {
        val segments = mutableListOf<TrajectorySegment>()
        var currentPos = PointF(start.x, start.y)
        var currentDir = PointF(direction.x, direction.y)
        val area = table.playingArea

        for (bounce in 0..maxBounces) {
            val hit = raycastToCushion(currentPos, currentDir, area)
            if (hit == null) break

            segments.add(
                TrajectorySegment(
                    start = PointF(currentPos.x, currentPos.y),
                    end = PointF(hit.point.x, hit.point.y),
                    isPrimary = isPrimary,
                    isReflection = bounce > 0
                )
            )

            // Reflect
            currentDir = reflect(currentDir, hit.normal)
            currentPos = hit.point

            // Small step away from cushion to avoid sticking
            currentPos = PointF(
                currentPos.x + currentDir.x * 1.5f,
                currentPos.y + currentDir.y * 1.5f
            )
        }

        return segments
    }

    private data class RayHit(val point: PointF, val normal: PointF)

    private fun raycastToCushion(origin: PointF, dir: PointF, area: RectF): RayHit? {
        // Normalize direction
        val len = sqrt(dir.x * dir.x + dir.y * dir.y)
        if (len < 1e-5f) return null
        val dx = dir.x / len
        val dy = dir.y / len

        var tMin = Float.MAX_VALUE
        var normal = PointF(0f, 0f)

        // Left
        if (dx < 0) {
            val t = (area.left - origin.x) / dx
            if (t > 0 && t < tMin) {
                val y = origin.y + t * dy
                if (y in area.top..area.bottom) {
                    tMin = t
                    normal = PointF(1f, 0f)
                }
            }
        }
        // Right
        if (dx > 0) {
            val t = (area.right - origin.x) / dx
            if (t > 0 && t < tMin) {
                val y = origin.y + t * dy
                if (y in area.top..area.bottom) {
                    tMin = t
                    normal = PointF(-1f, 0f)
                }
            }
        }
        // Top
        if (dy < 0) {
            val t = (area.top - origin.y) / dy
            if (t > 0 && t < tMin) {
                val x = origin.x + t * dx
                if (x in area.left..area.right) {
                    tMin = t
                    normal = PointF(0f, 1f)
                }
            }
        }
        // Bottom
        if (dy > 0) {
            val t = (area.bottom - origin.y) / dy
            if (t > 0 && t < tMin) {
                val x = origin.x + t * dx
                if (x in area.left..area.right) {
                    tMin = t
                    normal = PointF(0f, -1f)
                }
            }
        }

        if (tMin == Float.MAX_VALUE || tMin > 5000f) return null

        return RayHit(
            point = PointF(origin.x + tMin * dx, origin.y + tMin * dy),
            normal = normal
        )
    }

    private fun reflect(dir: PointF, normal: PointF): PointF {
        // R = I - 2 (I · N) N
        val dot = dir.x * normal.x + dir.y * normal.y
        return PointF(
            dir.x - 2 * dot * normal.x,
            dir.y - 2 * dot * normal.y
        )
    }

    private fun normalize(v: PointF): PointF {
        val len = sqrt(v.x * v.x + v.y * v.y)
        return if (len < 1e-5f) PointF(1f, 0f) else PointF(v.x / len, v.y / len)
    }
}
