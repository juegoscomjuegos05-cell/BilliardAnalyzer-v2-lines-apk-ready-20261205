package com.billiardanalyzer.v2.controller

import android.graphics.Bitmap
import android.util.Log
import com.billiardanalyzer.v2.detection.BallDetectionEngine
import com.billiardanalyzer.v2.detection.TableDetectionEngine
import com.billiardanalyzer.v2.overlay.FloatingOverlayService
import com.billiardanalyzer.v2.trajectory.TrajectoryCalculator
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Central coordinator for the analysis pipeline.
 * Receives frames from ScreenCaptureService, runs detection engines,
 * computes trajectories and pushes results to the overlay.
 */
object AnalysisController {

    private const val TAG = "AnalysisController"

    private val ballEngine = BallDetectionEngine()
    private val tableEngine = TableDetectionEngine()
    private val trajectoryCalculator = TrajectoryCalculator()

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val analyzing = AtomicBoolean(false)

    @Volatile
    var isAnalyzing: Boolean = false
        private set

    private var overlay: FloatingOverlayService? = null

    // Stats
    @Volatile
    var lastBallCount: Int = 0
        private set
    @Volatile
    var lastQuality: Float = 0f
        private set

    fun registerOverlay(service: FloatingOverlayService) {
        overlay = service
    }

    fun unregisterOverlay() {
        overlay = null
    }

    fun startAnalysis() {
        if (analyzing.getAndSet(true)) return
        isAnalyzing = true
        ballEngine.reset()
        tableEngine.reset()
        Log.d(TAG, "Analysis started")
    }

    fun stopAnalysis() {
        analyzing.set(false)
        isAnalyzing = false
        Log.d(TAG, "Analysis stopped")
    }

    /**
     * Called by ScreenCaptureService on each new frame.
     */
    fun onNewFrame(bitmap: Bitmap) {
        if (!analyzing.get()) {
            // Still recycle if not analyzing to avoid leaks
            if (!bitmap.isRecycled) {
                // caller owns the bitmap usually; we just process
            }
            return
        }

        scope.launch {
            try {
                processFrame(bitmap)
            } catch (e: Exception) {
                Log.e(TAG, "Frame processing error", e)
            }
        }
    }

    private fun processFrame(bitmap: Bitmap) {
        // Detect table first (can be cached)
        val table = tableEngine.detectTable(bitmap)

        // Detect balls
        val balls = ballEngine.detectBalls(bitmap, table?.bounds)

        // Compute trajectories
        val trajectories = if (balls.isNotEmpty() && table != null) {
            trajectoryCalculator.calculate(balls, table)
        } else null

        // Quality heuristic
        val quality = when {
            balls.isEmpty() -> 0.1f
            table == null -> 0.3f
            balls.any { it.colorType == com.billiardanalyzer.v2.detection.BallColor.WHITE } ->
                (0.5f + balls.map { it.confidence }.average().toFloat() * 0.5f).coerceIn(0f, 1f)
            else -> balls.map { it.confidence }.average().toFloat() * 0.7f
        }

        lastBallCount = balls.size
        lastQuality = quality

        // Push to overlay
        overlay?.updateVisualization(balls, table, trajectories, quality)

        Log.d(TAG, "Frame processed: balls=${balls.size}, quality=$quality")
    }

    fun reset() {
        stopAnalysis()
        ballEngine.reset()
        tableEngine.reset()
        lastBallCount = 0
        lastQuality = 0f
    }
}
