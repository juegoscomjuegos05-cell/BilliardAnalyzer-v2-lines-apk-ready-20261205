package com.billiardanalyzer.v2.ui

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.billiardanalyzer.v2.R
import com.billiardanalyzer.v2.capture.ScreenCaptureService
import com.billiardanalyzer.v2.controller.AnalysisController
import com.billiardanalyzer.v2.overlay.FloatingOverlayService
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var ballsText: TextView
    private lateinit var confidenceText: TextView
    private lateinit var qualityProgress: android.widget.ProgressBar
    private lateinit var btnStartStop: MaterialButton
    private lateinit var btnOverlay: MaterialButton

    private var isCaptureRunning = false

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            startCaptureService(result.resultCode, result.data!!)
        } else {
            Toast.makeText(this, R.string.permission_capture, Toast.LENGTH_LONG).show()
            updateUI()
        }
    }

    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Settings.canDrawOverlays(this)) {
            startOverlayService()
        } else {
            Toast.makeText(this, R.string.permission_overlay, Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.statusText)
        ballsText = findViewById(R.id.ballsText)
        confidenceText = findViewById(R.id.confidenceText)
        qualityProgress = findViewById(R.id.qualityProgress)
        btnStartStop = findViewById(R.id.btnStartStop)
        btnOverlay = findViewById(R.id.btnOverlay)

        btnStartStop.setOnClickListener {
            if (isCaptureRunning) {
                stopEverything()
            } else {
                requestCapturePermission()
            }
        }

        btnOverlay.setOnClickListener {
            if (FloatingOverlayService.isShowing) {
                stopOverlayService()
            } else {
                requestOverlayPermission()
            }
        }

        updateUI()
    }

    private fun requestCapturePermission() {
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(mpm.createScreenCaptureIntent())
    }

    private fun startCaptureService(resultCode: Int, data: Intent) {
        val intent = Intent(this, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_START
            putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
        isCaptureRunning = true
        AnalysisController.startAnalysis()
        updateUI()
        Toast.makeText(this, "Captura iniciada", Toast.LENGTH_SHORT).show()
    }

    private fun requestOverlayPermission() {
        if (Settings.canDrawOverlays(this)) {
            startOverlayService()
        } else {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            overlayPermissionLauncher.launch(intent)
        }
    }

    private fun startOverlayService() {
        val intent = Intent(this, FloatingOverlayService::class.java).apply {
            action = FloatingOverlayService.ACTION_SHOW
        }
        startService(intent)
        btnOverlay.text = "Ocultar Panel Flotante"
        Toast.makeText(this, "Panel flotante activado", Toast.LENGTH_SHORT).show()
    }

    private fun stopOverlayService() {
        val intent = Intent(this, FloatingOverlayService::class.java).apply {
            action = FloatingOverlayService.ACTION_HIDE
        }
        startService(intent)
        btnOverlay.text = "Activar Panel Flotante"
    }

    private fun stopEverything() {
        // Stop capture
        val stopCapture = Intent(this, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_STOP
        }
        startService(stopCapture)
        isCaptureRunning = false
        AnalysisController.stopAnalysis()
        updateUI()
        Toast.makeText(this, "Análisis detenido", Toast.LENGTH_SHORT).show()
    }

    private fun updateUI() {
        if (isCaptureRunning || ScreenCaptureService.isRunning) {
            statusText.text = getString(R.string.status_analyzing)
            btnStartStop.text = getString(R.string.stop_analysis)
        } else {
            statusText.text = getString(R.string.status_idle)
            btnStartStop.text = getString(R.string.start_analysis)
        }
        ballsText.text = getString(R.string.balls_detected, AnalysisController.lastBallCount)
        confidenceText.text = getString(
            R.string.confidence,
            AnalysisController.lastQuality * 100
        )
        qualityProgress.progress = (AnalysisController.lastQuality * 100).toInt()
    }

    override fun onResume() {
        super.onResume()
        isCaptureRunning = ScreenCaptureService.isRunning
        updateUI()
        if (FloatingOverlayService.isShowing) {
            btnOverlay.text = "Ocultar Panel Flotante"
        } else {
            btnOverlay.text = "Activar Panel Flotante"
        }
    }

    override fun onDestroy() {
        // Do not stop services automatically; user controls lifetime
        super.onDestroy()
    }
}
