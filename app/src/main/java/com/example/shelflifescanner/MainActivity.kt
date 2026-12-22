package com.example.shelflifescanner

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private lateinit var cameraExecutor: ExecutorService
    private lateinit var barcodeScanner: BarcodeScanner
    private var cameraProvider: ProcessCameraProvider? = null
    private var previewView: PreviewView? = null
    private var statusText: TextView? = null
    private val isProcessing = AtomicBoolean(false)
    private var isShowingResult = false

    private val cameraPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) showScanner() else showPermissionMessage()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cameraExecutor = Executors.newSingleThreadExecutor()
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        barcodeScanner = BarcodeScanning.getClient(options)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            showScanner()
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun showScanner() {
        isShowingResult = false
        isProcessing.set(false)

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }
        val preview = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
        }
        previewView = preview
        root.addView(preview, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))

        val overlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 24, 28, 24)
            setBackgroundColor(0x99000000.toInt())
        }
        val heading = TextView(this).apply {
            text = "Scan product QR code"
            textSize = 22f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        val helper = TextView(this).apply {
            text = "Hold the QR code steady inside the camera view."
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 12)
        }
        val status = TextView(this).apply {
            text = "Waiting for QR code…"
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        statusText = status
        overlay.addView(heading)
        overlay.addView(helper)
        overlay.addView(status)

        val overlayParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        )
        root.addView(overlay, overlayParams)
        setContentView(root)
        startCamera()
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            if (isFinishing || isShowingResult) return@addListener
            val provider = providerFuture.get()
            cameraProvider = provider

            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView?.surfaceProvider)
            }

            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                if (isShowingResult || !isProcessing.compareAndSet(false, true)) {
                    imageProxy.close()
                    return@setAnalyzer
                }

                val mediaImage = imageProxy.image
                if (mediaImage == null) {
                    imageProxy.close()
                    isProcessing.set(false)
                    return@setAnalyzer
                }

                val inputImage = InputImage.fromMediaImage(
                    mediaImage, imageProxy.imageInfo.rotationDegrees
                )
                barcodeScanner.process(inputImage)
                    .addOnSuccessListener { barcodes ->
                        val raw = barcodes.firstOrNull { it.rawValue != null }?.rawValue
                        if (raw != null && !isShowingResult) {
                            try {
                                val product = parseQrPayload(raw)
                                runOnUiThread { showResult(product) }
                            } catch (e: IllegalArgumentException) {
                                runOnUiThread {
                                    statusText?.text = e.message ?: "Invalid QR code. Try again."
                                }
                            }
                        }
                    }
                    .addOnFailureListener {
                        runOnUiThread {
                            statusText?.text = "Could not read QR code. Please try again."
                        }
                    }
                    .addOnCompleteListener {
                        imageProxy.close()
                        isProcessing.set(false)
                    }
            }

            try {
                provider.unbindAll()
                provider.bindToLifecycle(
                    this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis
                )
            } catch (e: Exception) {
                statusText?.text = "Unable to start camera. Please reopen the app."
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun showResult(product: ShelfLifeResult) {
        if (isShowingResult) return
        isShowingResult = true
        cameraProvider?.unbindAll()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 36, 28, 36)
            setBackgroundColor(Color.WHITE)
        }

        val title = TextView(this).apply {
            text = "Shelf life remaining"
            textSize = 20f
            setTextColor(Color.DKGRAY)
            gravity = Gravity.CENTER
        }
        val percent = TextView(this).apply {
            text = "${product.percent}%"
            textSize = 56f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(
                when {
                    product.percent <= 10 -> Color.rgb(190, 45, 45)
                    product.percent <= 30 -> Color.rgb(205, 125, 0)
                    else -> Color.rgb(35, 135, 75)
                }
            )
            gravity = Gravity.CENTER
            setPadding(0, 16, 0, 28)
        }

        root.addView(title)
        root.addView(percent)
        addDetail(root, "Batch number", product.batchNumber)
        addDetail(root, "Manufacturing date", product.manufacturingDate.toDisplay())
        addDetail(root, "Expiry date", product.expiryDate.toDisplay())
        addDetail(root, "Days remaining", product.daysRemaining.toString())

        val scanAgain = Button(this).apply {
            text = "Scan again"
            isAllCaps = false
            setOnClickListener { showScanner() }
        }
        val close = Button(this).apply {
            text = "Close app"
            isAllCaps = false
            setOnClickListener { finishAndRemoveTask() }
        }
        root.addView(scanAgain, buttonParams())
        root.addView(close, buttonParams())
        setContentView(root)
    }

    private fun addDetail(parent: LinearLayout, label: String, value: String) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 9, 0, 9)
        }
        val left = TextView(this).apply {
            text = label
            textSize = 16f
            setTextColor(Color.DKGRAY)
        }
        val right = TextView(this).apply {
            text = value
            textSize = 16f
            setTextColor(Color.BLACK)
            gravity = Gravity.END
        }
        row.addView(left, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(right, LinearLayout.LayoutParams(0, -2, 1f))
        parent.addView(row, LinearLayout.LayoutParams(-1, -2))
    }

    private fun buttonParams() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = 12 }

    private fun showPermissionMessage() {
        val message = TextView(this).apply {
            text = "Camera permission is required to scan product QR codes."
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
        }
        setContentView(message)
    }

    override fun onDestroy() {
        cameraProvider?.unbindAll()
        if (::barcodeScanner.isInitialized) barcodeScanner.close()
        if (::cameraExecutor.isInitialized) cameraExecutor.shutdown()
        super.onDestroy()
    }
}

private data class ShelfLifeResult(
    val batchNumber: String,
    val manufacturingDate: LocalDate,
    val expiryDate: LocalDate,
    val daysRemaining: Long,
    val percent: Int
)

private fun parseQrPayload(payload: String): ShelfLifeResult {
    val fields = mutableMapOf<String, String>()
    payload.split(Regex("[\\r\\n;,|]+")).forEach { part ->
        val separator = part.indexOf('=').takeIf { it >= 0 } ?: part.indexOf(':')
        if (separator > 0) {
            val key = part.substring(0, separator).trim()
                .replace(Regex("[^A-Za-z]"), "")
                .lowercase(Locale.ROOT)
            val value = part.substring(separator + 1).trim()
            fields[key] = value
        }
    }

    val batch = fields["batchno"] ?: fields["batchnumber"] ?: fields["batch"]
    val mfgText = fields["mfgdate"] ?: fields["manufacturingdate"] ?: fields["manufacturedate"]
    val expText = fields["expirydate"] ?: fields["expdate"] ?: fields["expirationdate"]

    require(!batch.isNullOrBlank()) { "QR code is missing BatchNo." }
    require(!mfgText.isNullOrBlank()) { "QR code is missing MfgDate." }
    require(!expText.isNullOrBlank()) { "QR code is missing ExpiryDate." }

    val mfg = parseDate(mfgText)
    val expiry = parseDate(expText)
    require(expiry.isAfter(mfg)) { "Expiry date must be after manufacturing date." }

    val today = LocalDate.now()
    val totalDays = ChronoUnit.DAYS.between(mfg, expiry)
    val daysRemaining = ChronoUnit.DAYS.between(today, expiry).coerceAtLeast(0)
    val percent = when {
        today.isBefore(mfg) -> 100
        !today.isBefore(expiry) -> 0
        else -> ((daysRemaining.toDouble() / totalDays.toDouble()) * 100.0)
            .roundToInt().coerceIn(0, 100)
    }

    return ShelfLifeResult(batch.trim(), mfg, expiry, daysRemaining, percent)
}

private fun parseDate(value: String): LocalDate {
    val formats = listOf(
        DateTimeFormatter.ofPattern("dd-MM-uuuu"),
        DateTimeFormatter.ofPattern("dd/MM/uuuu"),
        DateTimeFormatter.ISO_LOCAL_DATE
    )
    for (format in formats) {
        try {
            return LocalDate.parse(value.trim(), format)
        } catch (_: DateTimeParseException) {
            // Try the next supported date format.
        }
    }
    throw IllegalArgumentException("Invalid date: $value. Use DD-MM-YYYY.")
}

private fun LocalDate.toDisplay(): String =
    format(DateTimeFormatter.ofPattern("dd-MM-yyyy"))
