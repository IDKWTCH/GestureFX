package com.gesturefx.app.camera

import android.content.Context
import android.graphics.SurfaceTexture
import android.util.Log
import android.util.Size
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Manages CameraX lifecycle binding:
 * - Preview outputs zero-copy directly into the GL thread's [SurfaceTexture] (GL_TEXTURE_EXTERNAL_OES).
 * - ImageAnalysis outputs downscaled frames (STRATEGY_KEEP_ONLY_LATEST) to the decoupled ML worker.
 */
class CameraController(
    context: Context,
    private val onCameraConfigured: (width: Int, height: Int, rotationDeg: Int, isFront: Boolean) -> Unit,
    private val onAnalysisFrame: (ImageProxy, isFront: Boolean) -> Unit,
    private val onError: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "GestureFX-CamAnalysis")
    }

    private var cameraProvider: ProcessCameraProvider? = null
    private var activeSurfaceTexture: SurfaceTexture? = null
    private var previewOutputSurface: Surface? = null
    private var isFrontCamera: Boolean = true
    private var lifecycleOwner: LifecycleOwner? = null

    fun bind(
        owner: LifecycleOwner,
        surfaceTexture: SurfaceTexture,
        frontCamera: Boolean
    ) {
        lifecycleOwner = owner
        activeSurfaceTexture = surfaceTexture
        isFrontCamera = frontCamera

        val future = ProcessCameraProvider.getInstance(appContext)
        future.addListener({
            try {
                cameraProvider = future.get()
                rebindInternal()
            } catch (t: Throwable) {
                Log.e(TAG, "CameraProvider unavailable", t)
                onError("Camera error: ${t.message}")
            }
        }, ContextCompat.getMainExecutor(appContext))
    }

    fun switchCamera(frontCamera: Boolean) {
        isFrontCamera = frontCamera
        rebindInternal()
    }

    fun unbind() {
        cameraProvider?.unbindAll()
        previewOutputSurface?.release()
        previewOutputSurface = null
    }

    fun release() {
        unbind()
        analysisExecutor.shutdown()
    }

    private fun rebindInternal() {
        val provider = cameraProvider ?: return
        val owner = lifecycleOwner ?: return
        val st = activeSurfaceTexture ?: return

        val previewSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(1280, 720),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                )
            )
            .build()

        val preview = Preview.Builder()
            .setResolutionSelector(previewSelector)
            .build()

        preview.setSurfaceProvider { request ->
            val res = request.resolution
            st.setDefaultBufferSize(res.width, res.height)
            previewOutputSurface?.release()
            val surface = Surface(st)
            previewOutputSurface = surface

            request.setTransformationInfoListener(ContextCompat.getMainExecutor(appContext)) { info ->
                onCameraConfigured(res.width, res.height, info.rotationDegrees, isFrontCamera)
            }
            onCameraConfigured(res.width, res.height, if (isFrontCamera) 270 else 90, isFrontCamera)

            request.provideSurface(surface, ContextCompat.getMainExecutor(appContext)) { result ->
                Log.d(TAG, "Preview surface closed: code=${result.resultCode}")
                if (result.surface === surface) {
                    surface.release()
                    if (previewOutputSurface === surface) {
                        previewOutputSurface = null
                    }
                }
            }
        }

        val analysisSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(320, 240),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                )
            )
            .build()

        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(analysisSelector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build()

        val frontSnapshot = isFrontCamera
        analysis.setAnalyzer(analysisExecutor) { imageProxy ->
            onAnalysisFrame(imageProxy, frontSnapshot)
        }

        val selector = if (isFrontCamera) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }

        try {
            provider.unbindAll()
            provider.bindToLifecycle(owner, selector, preview, analysis)
            Log.i(TAG, "CameraX bound (front=$isFrontCamera)")
        } catch (t: Throwable) {
            Log.e(TAG, "bindToLifecycle failed", t)
            onError("Failed to start camera: ${t.message}")
        }
    }

    companion object {
        private const val TAG = "GestureFX.Camera"
    }
}
