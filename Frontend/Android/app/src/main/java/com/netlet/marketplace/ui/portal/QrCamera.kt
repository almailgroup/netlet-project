package com.netlet.marketplace.ui.portal

import android.util.Size
import android.view.ViewGroup
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.netlet.marketplace.core.QrDecoder
import java.util.concurrent.Executors

/**
 * What reads a QR through the camera: the phone's own, or a stand-in a screen
 * test hands over, since no camera runs on the JVM. It reports every code it
 * reads (`onText`) and, if the camera cannot be opened at all, says so once
 * (`onUnavailable`).
 */
val LocalQrCamera = staticCompositionLocalOf<@Composable (Modifier, (String) -> Unit, () -> Unit) -> Unit> {
    { modifier, onText, onUnavailable -> CameraQrReader(modifier, onText, onUnavailable) }
}

/**
 * The back camera's picture with a QR read out of each frame — the iPhone's
 * `HandoverScanSheet` (VisionKit's reader), done here by CameraX and ZXing
 * (`QrDecoder`), so it needs nothing of Google Play's. Frames are read off the
 * main thread, only the newest is kept while one is being read, and a code is
 * reported on the main thread only when it differs from the last one, so a
 * code held in view is not reported thirty times a second.
 */
@Composable
fun CameraQrReader(modifier: Modifier, onText: (String) -> Unit, onUnavailable: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val report by rememberUpdatedState(onText)
    val unavailable by rememberUpdatedState(onUnavailable)
    val preview = remember {
        PreviewView(context).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            scaleType = PreviewView.ScaleType.FILL_CENTER
            // A TextureView, which scrolls with the board rather than punching a hole through it.
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    AndroidView(factory = { preview }, modifier = modifier)

    DisposableEffect(lifecycle) {
        val reading = Executors.newSingleThreadExecutor()
        val main = ContextCompat.getMainExecutor(context)
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        var last: String? = null
        // Put away before the camera was ready: it must not open afterwards behind the board.
        var gone = false
        future.addListener({
            if (gone) return@addListener
            try {
                val cameras = future.get()
                provider = cameras
                val picture = Preview.Builder().build().also { it.surfaceProvider = preview.surfaceProvider }
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setResolutionStrategy(ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                            .build(),
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(reading) { image ->
                    try {
                        val plane = image.planes[0]
                        val buffer = plane.buffer.apply { rewind() }
                        val bytes = ByteArray(buffer.remaining()).also { buffer.get(it) }
                        val text = QrDecoder.decode(bytes, image.width, image.height, plane.rowStride)
                        if (text != null && text != last) {
                            last = text
                            main.execute { report(text) }
                        }
                    } finally {
                        image.close()
                    }
                }
                cameras.unbindAll()
                cameras.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, picture, analysis)
            } catch (failed: Exception) {
                unavailable()
            }
        }, main)
        onDispose {
            gone = true
            provider?.unbindAll()
            reading.shutdown()
        }
    }
}
