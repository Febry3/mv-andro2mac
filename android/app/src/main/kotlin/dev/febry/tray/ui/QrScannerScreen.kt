package dev.febry.tray.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * In-app QR scanner backed by CameraX and ZXing. It has no Google Play
 * Services dependency, so pairing works on phones without GMS.
 */
@Composable
fun QrScannerScreen(
    onScanned: (String) -> Unit,
    onCancel: () -> Unit,
    onUnavailable: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnScanned by rememberUpdatedState(onScanned)
    val currentOnUnavailable by rememberUpdatedState(onUnavailable)

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    DisposableEffect(lifecycleOwner, previewView) {
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val analysisExecutor = Executors.newSingleThreadExecutor()
        val disposed = AtomicBoolean(false)
        var provider: ProcessCameraProvider? = null
        val future = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            if (disposed.get()) return@Runnable
            try {
                val cameraProvider = future.get()
                provider = cameraProvider
                val preview = Preview.Builder().build().apply {
                    setSurfaceProvider(previewView.surfaceProvider)
                }
                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(1280, 720),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                        ),
                    )
                    .build()
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                val analyzer = QrCodeAnalyzer { raw ->
                    mainExecutor.execute {
                        if (!disposed.get()) currentOnScanned(raw)
                    }
                }
                analysis.setAnalyzer(analysisExecutor, analyzer)
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis,
                )
            } catch (_: Exception) {
                if (!disposed.get()) {
                    mainExecutor.execute { currentOnUnavailable() }
                }
            }
        }
        future.addListener(listener, mainExecutor)
        onDispose {
            disposed.set(true)
            try {
                provider?.unbindAll()
            } catch (_: Exception) {
            }
            analysisExecutor.shutdown()
        }
    }

    BackHandler(onBack = onCancel)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize(),
        )

        Canvas(Modifier.fillMaxSize()) {
            val cutoutSide = minOf(size.width - 64.dp.toPx(), 280.dp.toPx())
            val cutoutLeft = (size.width - cutoutSide) / 2f
            val cutoutTop = size.height * 0.42f - cutoutSide / 2f
            val corner = CornerRadius(28.dp.toPx(), 28.dp.toPx())
            val cutout = Rect(cutoutLeft, cutoutTop, cutoutLeft + cutoutSide, cutoutTop + cutoutSide)

            val scrim = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(0f, 0f, size.width, size.height))
                addRoundRect(RoundRect(cutout, corner))
            }
            drawPath(scrim, Color.Black.copy(alpha = 0.55f))
            drawRoundRect(
                color = Color.White,
                topLeft = cutout.topLeft,
                size = cutout.size,
                cornerRadius = corner,
                style = Stroke(width = 2.dp.toPx()),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .safeDrawingPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                TrayMark()
                Text(
                    text = "Tray",
                    color = TrayPalette.Paper,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 44.dp),
                )
            }
            CircleIconButton(onClick = onCancel, contentDescription = "Close scanner")
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(horizontal = 28.dp, vertical = 32.dp),
            shape = RoundedCornerShape(24.dp),
            color = TrayPalette.Ink.copy(alpha = 0.78f),
        ) {
            Text(
                text = "Scan the QR code in Tray on your Mac.",
                color = TrayPalette.Paper,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            )
        }
    }
}

internal class QrCodeAnalyzer(
    private val onResult: (String) -> Unit,
) : ImageAnalysis.Analyzer {
    @Volatile
    private var delivered = false
    private var lastAnalyzedMs = 0L

    override fun analyze(image: ImageProxy) {
        try {
            if (delivered) return
            val now = SystemClock.elapsedRealtime()
            if (now - lastAnalyzedMs < FRAME_INTERVAL_MS) return
            lastAnalyzedMs = now
            val width = image.width
            val height = image.height
            if (width <= 0 || height <= 0) return
            val plane = image.planes.firstOrNull() ?: return
            val data = extractLuminance(
                plane.buffer,
                plane.rowStride,
                plane.pixelStride,
                width,
                height,
            ) ?: return
            val raw = QrDecoder.decodeLuminance(data, width, height) ?: return
            if (!delivered) {
                delivered = true
                onResult(raw)
            }
        } catch (_: Exception) {
            // A single unreadable frame is expected while the camera focuses.
        } finally {
            image.close()
        }
    }

    private companion object {
        const val FRAME_INTERVAL_MS = 120L
    }
}

/** Pure ZXing QR decoding over an 8-bit luminance plane. */
internal object QrDecoder {
    private val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true,
                DecodeHintType.CHARACTER_SET to "UTF-8",
            ),
        )
    }

    @Synchronized
    fun decodeLuminance(data: ByteArray, width: Int, height: Int): String? {
        if (width <= 0 || height <= 0 || data.size < width * height) return null
        val source = PlanarYUVLuminanceSource(data, width, height, 0, 0, width, height, false)
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        return try {
            reader.decodeWithState(bitmap).text
        } catch (_: NotFoundException) {
            null
        } finally {
            reader.reset()
        }
    }
}

/** Copies the Y plane of a YUV image into a tightly packed luminance array. */
internal fun extractLuminance(
    buffer: ByteBuffer,
    rowStride: Int,
    pixelStride: Int,
    width: Int,
    height: Int,
): ByteArray? {
    if (width <= 0 || height <= 0 || rowStride <= 0 || pixelStride <= 0) return null
    val required = rowStride * (height - 1) + pixelStride * (width - 1) + 1
    if (buffer.remaining() < required) return null
    val out = ByteArray(width * height)
    if (pixelStride == 1 && rowStride == width) {
        buffer.position(0)
        buffer.get(out, 0, out.size)
        return out
    }
    for (y in 0 until height) {
        val rowStart = y * rowStride
        for (x in 0 until width) {
            out[y * width + x] = buffer.get(rowStart + x * pixelStride)
        }
    }
    return out
}
