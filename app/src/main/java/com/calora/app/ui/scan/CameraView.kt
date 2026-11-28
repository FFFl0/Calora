package com.calora.app.ui.scan

import android.annotation.SuppressLint
import android.content.Context
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class CameraController {
    internal var capture: ImageCapture? = null
    internal var camera: androidx.camera.core.Camera? = null

    fun setTorch(on: Boolean) { camera?.cameraControl?.enableTorch(on) }
    val hasFlash: Boolean get() = camera?.cameraInfo?.hasFlashUnit() == true

    fun takePhoto(context: Context, onSaved: (File) -> Unit, onError: (String) -> Unit) {
        val cap = capture ?: return onError("Камера ещё не готова")
        val file = newMealPhotoFile(context)
        cap.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) = onSaved(file)
                override fun onError(exception: ImageCaptureException) = onError("Не удалось сделать снимок")
            },
        )
    }
}

fun newMealPhotoFile(context: Context): File =
    File(context.filesDir, "meals").apply { mkdirs() }.let { File(it, "${UUID.randomUUID()}.jpg") }

/**
 * CameraX preview. In barcode mode an ImageAnalysis use case feeds ML Kit and
 * reports the first retail code (EAN/UPC) once; [scanning] re-arms it.
 */
@SuppressLint("UnsafeOptInUsageError")
@Composable
fun CameraPreview(
    modifier: Modifier,
    controller: CameraController,
    barcodeMode: Boolean,
    scanning: Boolean,
    onBarcode: (String) -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val armed = remember { AtomicBoolean(true) }
    LaunchedEffect(scanning) { armed.set(scanning) }

    DisposableEffect(barcodeMode) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val scanner = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(
                Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E,
            ).build()
        )
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                val capture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
                val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                if (barcodeMode) analysis.setAnalyzer(executor) { proxy ->
                    val media = proxy.image
                    if (media == null || !armed.get()) { proxy.close(); return@setAnalyzer }
                    scanner.process(InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees))
                        .addOnSuccessListener { codes ->
                            val code = codes.firstNotNullOfOrNull { it.rawValue?.takeIf { v -> v.length in 8..14 && v.all(Char::isDigit) } }
                            if (code != null && armed.compareAndSet(true, false)) ContextCompat.getMainExecutor(context).execute { onBarcode(code) }
                        }
                        .addOnCompleteListener { proxy.close() }
                }
                provider.unbindAll()
                controller.camera = if (barcodeMode) provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                else provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                controller.capture = if (barcodeMode) null else capture
            } catch (e: Exception) {
                onError("Камера недоступна на этом устройстве")
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            runCatching { providerFuture.get().unbindAll() }
            scanner.close()
        }
    }
    AndroidView({ previewView }, modifier)
}
