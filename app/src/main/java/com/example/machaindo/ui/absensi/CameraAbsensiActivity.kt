package com.example.machaindo.ui.absensi

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.machaindo.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class CameraAbsensiActivity : AppCompatActivity() {

    private lateinit var viewFinder: PreviewView
    private lateinit var btnCapture: Button
    private lateinit var tvDetectionResult: TextView
    private lateinit var overlayView: OverlayView

    private var imageCapture: ImageCapture? = null
    private lateinit var cameraExecutor: ExecutorService
    private var useFront = true

    private lateinit var baristaClassifier: BaristaClassifier
    private var lastAnalyzedTimestamp = 0L
    private var currentDetectedBarista = "Belum terdeteksi"
    private var currentConfidence = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_camera_absensi)

        useFront = intent.getBooleanExtra("use_front", true)

        viewFinder = findViewById(R.id.viewFinder)
        btnCapture = findViewById(R.id.btnCapture)
        tvDetectionResult = findViewById(R.id.tvDetectionResult)
        overlayView = findViewById(R.id.overlayView)

        cameraExecutor = Executors.newSingleThreadExecutor()
        baristaClassifier = BaristaClassifier(this)

        if (allPermissionsGranted()) {
            startCamera()
        } else {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 10)
        }

        btnCapture.setOnClickListener { takePhoto() }
    }

    private fun allPermissionsGranted() = ContextCompat.checkSelfPermission(
        this, Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider: ProcessCameraProvider = cameraProviderFuture.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(viewFinder.surfaceProvider)
            }

            imageCapture = ImageCapture.Builder().build()

            val imageAnalysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()

            imageAnalysis.setAnalyzer(cameraExecutor) { imageProxy ->
                processImageProxy(imageProxy)
            }

            val cameraSelector = if (useFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    this, cameraSelector, preview, imageCapture, imageAnalysis
                )
            } catch (exc: Exception) {
                Toast.makeText(this, "Gagal memulai kamera: ${exc.message}", Toast.LENGTH_SHORT).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    @OptIn(ExperimentalGetImage::class)
    private fun processImageProxy(imageProxy: androidx.camera.core.ImageProxy) {
        val currentTimestamp = System.currentTimeMillis()
        // Throttle setiap 300ms agar performa optimal
        if (currentTimestamp - lastAnalyzedTimestamp >= 300) {
            val bitmap = imageProxy.toBitmap()
            if (bitmap != null) {
                val recognition = baristaClassifier.classify(bitmap)
                if (recognition != null) {
                    currentDetectedBarista = recognition.label
                    currentConfidence = recognition.confidence
                    val confPercent = (recognition.confidence * 100).toInt()
                    val displayText = "Barista: ${recognition.label} ($confPercent%)"

                    runOnUiThread {
                        tvDetectionResult.text = displayText
                        overlayView.detectedLabel = displayText
                    }
                }
            }
            lastAnalyzedTimestamp = currentTimestamp
        }
        imageProxy.close()
    }

    private fun takePhoto() {
        val imageCapture = imageCapture ?: return

        val photoFile = File(
            externalMediaDirs.firstOrNull() ?: filesDir,
            SimpleDateFormat("yyyy-MM-dd-HH-mm-ss-SSS", Locale.US).format(System.currentTimeMillis()) + ".jpg"
        )

        val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()

        imageCapture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onError(exc: ImageCaptureException) {
                    Toast.makeText(baseContext, "Gagal ambil foto: ${exc.message}", Toast.LENGTH_SHORT).show()
                }

                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    val confPercent = (currentConfidence * 100).toInt()
                    AlertDialog.Builder(this@CameraAbsensiActivity)
                        .setTitle("Konfirmasi Absensi Barista")
                        .setMessage("Barista Terdeteksi: $currentDetectedBarista ($confPercent%).\n\nApakah Anda ingin melanjutkan absensi dengan foto ini?")
                        .setNegativeButton("🔄 Ambil Ulang", null)
                        .setPositiveButton("✔ Ya, Absen Sekarang") { _, _ ->
                            Toast.makeText(baseContext, "Absensi diverifikasi untuk $currentDetectedBarista!", Toast.LENGTH_SHORT).show()
                            val resultIntent = Intent().apply {
                                putExtra("photo_path", photoFile.absolutePath)
                                putExtra("barista_name", currentDetectedBarista)
                            }
                            setResult(RESULT_OK, resultIntent)
                            finish()
                        }
                        .show()
                }
            }
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        baristaClassifier.close()
        cameraExecutor.shutdown()
    }
}
