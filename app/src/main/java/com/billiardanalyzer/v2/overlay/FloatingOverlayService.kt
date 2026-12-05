package com.billiardanalyzer.v2.overlay

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.view.*
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.TextView
import com.billiardanalyzer.v2.R
import com.billiardanalyzer.v2.controller.AnalysisController
import com.billiardanalyzer.v2.detection.Ball
import com.billiardanalyzer.v2.detection.BallColor
import com.billiardanalyzer.v2.detection.Table
import com.billiardanalyzer.v2.trajectory.TrajectoryCalculator
import com.google.android.material.button.MaterialButton

/**
 * Floating overlay service that draws detected balls and trajectory lines
 * on top of other apps, plus a control panel.
 */
class FloatingOverlayService : Service() {

    companion object {
        private const val TAG = "FloatingOverlayService"
        const val ACTION_SHOW = "com.billiardanalyzer.v2.SHOW_OVERLAY"
        const val ACTION_HIDE = "com.billiardanalyzer.v2.HIDE_OVERLAY"

        @Volatile
        var isShowing = false
            private set
    }

    private lateinit var windowManager: WindowManager
    private var overlayView: OverlayView? = null
    private var panelView: View? = null
    private var panelParams: WindowManager.LayoutParams? = null

    private var showLines = true
    private var panelAlpha = 0.85f

    // UI refs
    private var tvStatus: TextView? = null
    private var tvBalls: TextView? = null
    private var tvQuality: TextView? = null
    private var btnToggleAnalysis: MaterialButton? = null
    private var btnToggleLines: MaterialButton? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        Log.d(TAG, "Overlay service created")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SHOW -> showOverlay()
            ACTION_HIDE -> hideOverlay()
        }
        return START_STICKY
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showOverlay() {
        if (isShowing) return

        // Full-screen transparent overlay for drawing
        overlayView = OverlayView(this)
        val overlayParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        windowManager.addView(overlayView, overlayParams)

        // Floating control panel
        panelView = LayoutInflater.from(this).inflate(R.layout.layout_floating_panel, null)
        panelParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 200
        }

        setupPanelControls(panelView!!)
        windowManager.addView(panelView, panelParams)

        // Drag the panel
        panelView?.findViewById<View>(R.id.header)?.setOnTouchListener(object : View.OnTouchListener {
            private var initialX = 0
            private var initialY = 0
            private var initialTouchX = 0f
            private var initialTouchY = 0f

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = panelParams!!.x
                        initialY = panelParams!!.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        panelParams!!.x = initialX + (event.rawX - initialTouchX).toInt()
                        panelParams!!.y = initialY + (event.rawY - initialTouchY).toInt()
                        windowManager.updateViewLayout(panelView, panelParams)
                        return true
                    }
                }
                return false
            }
        })

        isShowing = true
        AnalysisController.registerOverlay(this)
        Log.d(TAG, "Overlay shown")
    }

    private fun setupPanelControls(view: View) {
        tvStatus = view.findViewById(R.id.tvStatus)
        tvBalls = view.findViewById(R.id.tvBalls)
        tvQuality = view.findViewById(R.id.tvQuality)
        btnToggleAnalysis = view.findViewById(R.id.btnToggleAnalysis)
        btnToggleLines = view.findViewById(R.id.btnToggleLines)

        btnToggleAnalysis?.setOnClickListener {
            if (AnalysisController.isAnalyzing) {
                AnalysisController.stopAnalysis()
                btnToggleAnalysis?.text = "Iniciar"
                tvStatus?.text = "Estado: Detenido"
            } else {
                AnalysisController.startAnalysis()
                btnToggleAnalysis?.text = "Detener"
                tvStatus?.text = "Estado: Analizando"
            }
        }

        btnToggleLines?.setOnClickListener {
            showLines = !showLines
            overlayView?.showLines = showLines
            overlayView?.invalidate()
            btnToggleLines?.text = if (showLines) "Ocultar" else "Líneas"
        }

        view.findViewById<ImageButton>(R.id.btnClosePanel)?.setOnClickListener {
            hideOverlay()
        }

        view.findViewById<SeekBar>(R.id.seekTransparency)?.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    panelAlpha = 1f - (progress / 100f)
                    panelView?.alpha = panelAlpha
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            }
        )
    }

    fun updateVisualization(
        balls: List<Ball>,
        table: Table?,
        trajectories: TrajectoryCalculator.TrajectoryResult?,
        quality: Float
    ) {
        overlayView?.updateData(balls, table, trajectories)
        overlayView?.postInvalidate()

        // Update panel stats on main thread
        val handler = android.os.Handler(mainLooper)
        handler.post {
            tvBalls?.text = "Bolas: ${balls.size}"
            tvQuality?.text = "Calidad: ${(quality * 100).toInt()}%"
            if (AnalysisController.isAnalyzing) {
                tvStatus?.text = "Estado: Analizando"
                btnToggleAnalysis?.text = "Detener"
            }
        }
    }

    private fun hideOverlay() {
        try {
            overlayView?.let { windowManager.removeView(it) }
            panelView?.let { windowManager.removeView(it) }
        } catch (e: Exception) {
            Log.e(TAG, "Error removing views", e)
        }
        overlayView = null
        panelView = null
        isShowing = false
        AnalysisController.unregisterOverlay()
        stopSelf()
        Log.d(TAG, "Overlay hidden")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        hideOverlay()
        super.onDestroy()
    }

    /**
     * Custom view that draws balls and trajectory lines.
     */
    private class OverlayView(context: Context) : View(context) {

        var showLines: Boolean = true
        private var balls: List<Ball> = emptyList()
        private var table: Table? = null
        private var trajectories: TrajectoryCalculator.TrajectoryResult? = null

        private val ballPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            alpha = 60
        }
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
            strokeCap = Paint.Cap.ROUND
        }
        private val altLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            strokeCap = Paint.Cap.ROUND
            pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 22f
            setShadowLayer(2f, 1f, 1f, Color.BLACK)
        }
        private val tablePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.argb(120, 0, 200, 80)
        }

        fun updateData(
            balls: List<Ball>,
            table: Table?,
            trajectories: TrajectoryCalculator.TrajectoryResult?
        ) {
            this.balls = balls
            this.table = table
            this.trajectories = trajectories
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            // Draw table bounds
            table?.let {
                canvas.drawRect(it.bounds, tablePaint)
                canvas.drawRect(it.playingArea, tablePaint)
                // Pockets
                val pocketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(180, 0, 0, 0)
                    style = Paint.Style.FILL
                }
                it.pockets.forEach { p ->
                    canvas.drawCircle(p.x, p.y, 14f, pocketPaint)
                }
            }

            // Draw balls
            balls.forEach { ball ->
                val color = when (ball.colorType) {
                    BallColor.WHITE -> Color.WHITE
                    BallColor.BLACK -> Color.GRAY
                    BallColor.SOLID -> Color.rgb(255, 80, 80)
                    BallColor.STRIPE -> Color.rgb(80, 160, 255)
                    else -> Color.YELLOW
                }
                ballPaint.color = color
                fillPaint.color = color
                canvas.drawCircle(ball.center.x, ball.center.y, ball.radius, fillPaint)
                canvas.drawCircle(ball.center.x, ball.center.y, ball.radius, ballPaint)

                // Confidence text
                val confText = "${(ball.confidence * 100).toInt()}%"
                canvas.drawText(
                    confText,
                    ball.center.x - 18f,
                    ball.center.y - ball.radius - 8f,
                    textPaint
                )
            }

            // Draw trajectories
            if (showLines) {
                trajectories?.let { result ->
                    // Alternatives first (under primary)
                    result.alternativePaths.forEach { path ->
                        path.forEach { seg ->
                            altLinePaint.color = Color.argb(160, 255, 171, 0)
                            canvas.drawLine(
                                seg.start.x, seg.start.y,
                                seg.end.x, seg.end.y,
                                altLinePaint
                            )
                        }
                    }
                    // Primary
                    result.primaryPath.forEach { seg ->
                        linePaint.color = if (seg.isReflection)
                            Color.argb(220, 0, 230, 118)
                        else
                            Color.argb(255, 0, 230, 118)
                        canvas.drawLine(
                            seg.start.x, seg.start.y,
                            seg.end.x, seg.end.y,
                            linePaint
                        )
                    }
                }
            }
        }
    }
}
