package com.billiardanalyzer.v2.detection

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import android.graphics.RectF
import android.util.Log
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Ball Detection Engine.
 * Performs simplified color + circularity based detection on screen frames.
 * Designed to be replaced/extended with OpenCV for production accuracy.
 */
class BallDetectionEngine {

    companion object {
        private const val TAG = "BallDetectionEngine"
        private const val MIN_RADIUS = 8f
        private const val MAX_RADIUS = 45f
        private const val MIN_CONFIDENCE = 0.35f
        private const val MERGE_DISTANCE_FACTOR = 1.6f
    }

    private var nextId = 1
    private val trackedBalls = mutableListOf<Ball>()

    /**
     * Detect balls from a bitmap frame.
     * Returns list of detected/tracked balls with confidence.
     */
    fun detectBalls(bitmap: Bitmap, tableBounds: RectF? = null): List<Ball> {
        if (bitmap.isRecycled || bitmap.width < 50 || bitmap.height < 50) {
            return emptyList()
        }

        val candidates = mutableListOf<BallCandidate>()
        val width = bitmap.width
        val height = bitmap.height

        // Sample grid for performance (every N pixels)
        val step = maxOf(2, minOf(width, height) / 120)

        // Simple multi-pass color clustering for circular bright/colored regions
        for (y in 0 until height step step) {
            for (x in 0 until width step step) {
                val pixel = bitmap.getPixel(x, y)
                val r = Color.red(pixel)
                val g = Color.green(pixel)
                val b = Color.blue(pixel)

                val colorType = classifyColor(r, g, b)
                if (colorType == BallColor.UNKNOWN) continue

                // Check local circularity / brightness peak
                val localScore = scoreLocalRegion(bitmap, x, y, step)
                if (localScore < 0.3f) continue

                candidates.add(
                    BallCandidate(
                        x = x.toFloat(),
                        y = y.toFloat(),
                        colorType = colorType,
                        score = localScore
                    )
                )
            }
        }

        // Cluster nearby candidates into balls
        val clusters = clusterCandidates(candidates, step * 3f)

        val detected = clusters.mapNotNull { cluster ->
            val centerX = cluster.map { it.x }.average().toFloat()
            val centerY = cluster.map { it.y }.average().toFloat()
            val avgScore = cluster.map { it.score }.average().toFloat()
            val color = cluster.groupBy { it.colorType }.maxByOrNull { it.value.size }?.key
                ?: BallColor.UNKNOWN

            // Estimate radius by sampling outward
            val radius = estimateRadius(bitmap, centerX.toInt(), centerY.toInt(), color)

            if (radius < MIN_RADIUS || radius > MAX_RADIUS) return@mapNotNull null
            if (avgScore < MIN_CONFIDENCE) return@mapNotNull null

            // Optional table bounds filter
            if (tableBounds != null && !tableBounds.contains(centerX, centerY)) {
                return@mapNotNull null
            }

            Ball(
                id = 0, // assigned later by tracker
                center = PointF(centerX, centerY),
                radius = radius,
                colorType = color,
                confidence = avgScore.coerceIn(0f, 1f)
            )
        }

        // Track across frames to avoid double detection and assign stable IDs
        return updateTracking(detected)
    }

    private data class BallCandidate(
        val x: Float,
        val y: Float,
        val colorType: BallColor,
        val score: Float
    )

    private fun classifyColor(r: Int, g: Int, b: Int): BallColor {
        val brightness = (r + g + b) / 3f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val saturation = if (max == 0) 0f else (max - min).toFloat() / max

        // White / cue ball: high brightness, low saturation
        if (brightness > 200 && saturation < 0.25f) return BallColor.WHITE

        // Black / 8-ball
        if (brightness < 55 && saturation < 0.3f) return BallColor.BLACK

        // Colored balls
        if (saturation > 0.25f && brightness in 40f..220f) {
            // Rough solid vs stripe heuristic: higher brightness variance later
            return if (brightness > 130) BallColor.STRIPE else BallColor.SOLID
        }

        return BallColor.UNKNOWN
    }

    private fun scoreLocalRegion(bitmap: Bitmap, cx: Int, cy: Int, step: Int): Float {
        var sum = 0f
        var count = 0
        val radius = step * 2
        for (dy in -radius..radius step step) {
            for (dx in -radius..radius step step) {
                val x = cx + dx
                val y = cy + dy
                if (x < 0 || y < 0 || x >= bitmap.width || y >= bitmap.height) continue
                val p = bitmap.getPixel(x, y)
                val br = (Color.red(p) + Color.green(p) + Color.blue(p)) / 3f
                // Prefer local peaks
                sum += br
                count++
            }
        }
        if (count == 0) return 0f
        val avg = sum / count
        val centerBr = (Color.red(bitmap.getPixel(cx, cy)) +
                Color.green(bitmap.getPixel(cx, cy)) +
                Color.blue(bitmap.getPixel(cx, cy))) / 3f
        return ((centerBr - avg * 0.6f) / 255f).coerceIn(0f, 1f)
    }

    private fun clusterCandidates(
        candidates: List<BallCandidate>,
        maxDist: Float
    ): List<List<BallCandidate>> {
        val clusters = mutableListOf<MutableList<BallCandidate>>()
        val used = BooleanArray(candidates.size)

        for (i in candidates.indices) {
            if (used[i]) continue
            val cluster = mutableListOf(candidates[i])
            used[i] = true
            for (j in i + 1 until candidates.size) {
                if (used[j]) continue
                val dx = candidates[i].x - candidates[j].x
                val dy = candidates[i].y - candidates[j].y
                if (sqrt(dx * dx + dy * dy) < maxDist) {
                    cluster.add(candidates[j])
                    used[j] = true
                }
            }
            if (cluster.size >= 2) { // require some support
                clusters.add(cluster)
            }
        }
        return clusters
    }

    private fun estimateRadius(bitmap: Bitmap, cx: Int, cy: Int, color: BallColor): Float {
        // Simple radial search for edge drop
        var radius = MIN_RADIUS
        val maxR = MAX_RADIUS.toInt()
        for (r in MIN_RADIUS.toInt()..maxR) {
            var edgeHits = 0
            val samples = 8
            for (i in 0 until samples) {
                val angle = (i * 2 * Math.PI / samples)
                val x = (cx + r * kotlin.math.cos(angle)).toInt()
                val y = (cy + r * kotlin.math.sin(angle)).toInt()
                if (x < 0 || y < 0 || x >= bitmap.width || y >= bitmap.height) {
                    edgeHits++
                    continue
                }
                val p = bitmap.getPixel(x, y)
                val classified = classifyColor(Color.red(p), Color.green(p), Color.blue(p))
                if (classified == BallColor.UNKNOWN || classified != color) {
                    edgeHits++
                }
            }
            if (edgeHits >= samples * 0.6) {
                radius = r.toFloat()
                break
            }
            radius = r.toFloat()
        }
        return radius
    }

    private fun updateTracking(detected: List<Ball>): List<Ball> {
        val result = mutableListOf<Ball>()
        val matchedIds = mutableSetOf<Int>()

        for (det in detected) {
            var bestMatch: Ball? = null
            var bestDist = Float.MAX_VALUE

            for (tracked in trackedBalls) {
                if (tracked.id in matchedIds) continue
                val dist = det.distanceTo(tracked)
                val threshold = tracked.radius * MERGE_DISTANCE_FACTOR
                if (dist < threshold && dist < bestDist) {
                    bestDist = dist
                    bestMatch = tracked
                }
            }

            if (bestMatch != null) {
                // Update existing
                val updated = bestMatch.copy(
                    center = det.center,
                    radius = det.radius,
                    colorType = det.colorType,
                    confidence = det.confidence,
                    isMoving = bestDist > 3f,
                    lastPosition = PointF(bestMatch.center.x, bestMatch.center.y)
                )
                matchedIds.add(bestMatch.id)
                result.add(updated)
            } else {
                // New ball
                val newBall = det.copy(id = nextId++)
                result.add(newBall)
            }
        }

        // Keep recently seen balls briefly (simple)
        trackedBalls.clear()
        trackedBalls.addAll(result)

        // Prefer white ball first in list for trajectory convenience
        return result.sortedByDescending { it.colorType == BallColor.WHITE }
    }

    fun reset() {
        trackedBalls.clear()
        nextId = 1
    }

    fun getTrackedCount(): Int = trackedBalls.size
}
