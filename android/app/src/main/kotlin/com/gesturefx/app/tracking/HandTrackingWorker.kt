package com.gesturefx.app.tracking

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageProxy
import com.gesturefx.app.math.GestureMetrics
import com.gesturefx.app.math.HandLandmarksFilter
import com.gesturefx.app.math.TemporalMajorityVoter
import com.gesturefx.app.model.GestureEvent
import com.gesturefx.app.model.HandTrackingState
import com.gesturefx.app.model.LandmarkPoint
import com.gesturefx.app.model.TrackedHand
import com.gesturefx.app.model.TrackingStatus
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.gesturerecognizer.GestureRecognizer
import com.google.mediapipe.tasks.vision.gesturerecognizer.GestureRecognizerResult
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Decoupled background ML worker running MediaPipe Tasks every 2nd frame
 * on a downscaled buffer so the 60fps OpenGL ES render thread is NEVER blocked.
 *
 * Prefers `gesture_recognizer.task` (returns both 21 3D landmarks and gesture labels
 * in one inference pass), falls back to `hand_landmarker.task` if present, and degrades
 * gracefully to [TrackingStatus.MODEL_MISSING] if no model binary has been downloaded yet.
 */
class HandTrackingWorker(
    context: Context,
    private val handStateRef: AtomicReference<HandTrackingState>,
    private val onStatusChange: (TrackingStatus) -> Unit,
    private val onGestureEvent: (GestureEvent) -> Unit
) {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "GestureFX-ML").apply { priority = Thread.NORM_PRIORITY }
    }

    private var gestureRecognizer: GestureRecognizer? = null
    private var handLandmarker: HandLandmarker? = null

    private val released = AtomicBoolean(false)
    private var frameCounter = 0
    private var mlFrameCount = 0
    private var lastMlFpsMs = SystemClock.elapsedRealtime()
    private var currentMlFps = 0f

    // Adaptive cadence: every 2nd frame normally; drops to every 3rd if inference lags.
    private var frameStride = 2
    private var lastInferStartMs = 0L

    private val landmarkFilters = Array(2) { HandLandmarksFilter(minCutoff = 1.5, beta = 0.14) }
    private val dualPinchVoter = TemporalMajorityVoter(
        windowSize = 5,
        minVotes = 3,
        cooldownMs = 650L,
        neutralValue = false
    )
    private val gestureVoter = TemporalMajorityVoter(
        windowSize = 6,
        minVotes = 4,
        cooldownMs = 950L,
        neutralValue = "None"
    )

    private var currentMirror = true
    @Volatile
    private var recommendedStride = 2

    fun setRecommendedStride(stride: Int) {
        recommendedStride = stride.coerceIn(2, 4)
        frameStride = maxOf(frameStride, recommendedStride)
    }

    fun start() {
        executor.execute {
            if (released.get()) return@execute
            onStatusChange(TrackingStatus.INITIALIZING)
            initializeModels()
        }
    }

    fun setMirrorFrontCamera(mirror: Boolean) {
        currentMirror = mirror
    }

    /**
     * Processes a pre-converted upright downscaled [Bitmap] (shared safely with other ML workers).
     */
    fun processBitmap(bitmap: Bitmap, isFrontCamera: Boolean) {
        currentMirror = isFrontCamera
        val hasModel = (gestureRecognizer != null || handLandmarker != null)
        if (released.get() || !hasModel) return

        frameCounter++
        if (frameCounter % frameStride != 0) return

        val startMs = SystemClock.elapsedRealtime()
        try {
            val mpImage = BitmapImageBuilder(bitmap).build()
            lastInferStartMs = startMs

            gestureRecognizer?.let { gr ->
                gr.recognizeAsync(mpImage, startMs)
            } ?: handLandmarker?.let { hl ->
                hl.detectAsync(mpImage, startMs)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Bitmap inference skipped: ${t.message}")
        }
    }

    /**
     * Called by CameraX ImageAnalysis (STRATEGY_KEEP_ONLY_LATEST).
     * Always closes [imageProxy] cleanly even when skipping frames.
     */
    fun processFrame(imageProxy: ImageProxy, isFrontCamera: Boolean) {
        currentMirror = isFrontCamera
        val hasModel = (gestureRecognizer != null || handLandmarker != null)
        if (released.get() || !hasModel) {
            imageProxy.close()
            return
        }

        frameCounter++
        if (frameCounter % frameStride != 0) {
            imageProxy.close()
            return
        }

        val startMs = SystemClock.elapsedRealtime()
        try {
            val bitmap = imageProxyToDownscaledBitmap(imageProxy, isFrontCamera)
            val mpImage = BitmapImageBuilder(bitmap).build()
            lastInferStartMs = startMs

            gestureRecognizer?.let { gr ->
                gr.recognizeAsync(mpImage, startMs)
            } ?: handLandmarker?.let { hl ->
                hl.detectAsync(mpImage, startMs)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Frame inference skipped: ${t.message}")
        } finally {
            imageProxy.close()
        }
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        executor.execute {
            try {
                gestureRecognizer?.close()
                handLandmarker?.close()
            } catch (t: Throwable) {
                Log.w(TAG, "Error closing MediaPipe", t)
            } finally {
                gestureRecognizer = null
                handLandmarker = null
            }
        }
        executor.shutdown()
    }

    private fun initializeModels() {
        val gestureAsset = resolveAssetOrFile(GESTURE_MODEL_NAME)
        if (gestureAsset != null) {
            if (tryInitGestureRecognizer(gestureAsset, Delegate.GPU) ||
                tryInitGestureRecognizer(gestureAsset, Delegate.CPU)
            ) {
                onStatusChange(TrackingStatus.ACTIVE)
                return
            }
        }

        val handAsset = resolveAssetOrFile(HAND_MODEL_NAME)
        if (handAsset != null) {
            if (tryInitHandLandmarker(handAsset, Delegate.GPU) ||
                tryInitHandLandmarker(handAsset, Delegate.CPU)
            ) {
                onStatusChange(TrackingStatus.ACTIVE)
                return
            }
        }

        Log.w(TAG, "No MediaPipe .task model found in assets/models/ or filesDir/models/")
        onStatusChange(TrackingStatus.MODEL_MISSING)
    }

    private fun resolveAssetOrFile(fileName: String): Pair<Boolean, String>? {
        val assetPath = "models/$fileName"
        val inAssets = runCatching {
            appContext.assets.open(assetPath).use { true }
        }.getOrDefault(false)
        if (inAssets) return true to assetPath

        val diskFile = File(appContext.filesDir, "models/$fileName")
        if (diskFile.exists() && diskFile.length() > 100_000L) {
            return false to diskFile.absolutePath
        }
        return null
    }

    private fun buildBaseOptions(source: Pair<Boolean, String>, delegate: Delegate): BaseOptions {
        val (isAsset, path) = source
        return BaseOptions.builder()
            .setDelegate(delegate)
            .apply {
                if (isAsset) {
                    setModelAssetPath(path)
                } else {
                    val file = File(path)
                    val buffer = file.inputStream().channel.use { ch ->
                        ch.map(java.nio.channels.FileChannel.MapMode.READ_ONLY, 0, ch.size())
                    }
                    setModelAssetBuffer(buffer)
                }
            }
            .build()
    }

    private fun tryInitGestureRecognizer(source: Pair<Boolean, String>, delegate: Delegate): Boolean {
        return try {
            val base = buildBaseOptions(source, delegate)
            val options = GestureRecognizer.GestureRecognizerOptions.builder()
                .setBaseOptions(base)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(2)
                .setMinHandDetectionConfidence(0.42f)
                .setMinHandPresenceConfidence(0.42f)
                .setMinTrackingConfidence(0.40f)
                .setResultListener { result, _ -> handleGestureResult(result) }
                .setErrorListener { err -> Log.e(TAG, "GestureRecognizer error", err) }
                .build()
            gestureRecognizer = GestureRecognizer.createFromOptions(appContext, options)
            Log.i(TAG, "GestureRecognizer initialized with delegate=$delegate")
            true
        } catch (t: Throwable) {
            Log.w(TAG, "GestureRecognizer init failed ($delegate): ${t.message}")
            false
        }
    }

    private fun tryInitHandLandmarker(source: Pair<Boolean, String>, delegate: Delegate): Boolean {
        return try {
            val base = buildBaseOptions(source, delegate)
            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(base)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(2)
                .setMinHandDetectionConfidence(0.42f)
                .setMinHandPresenceConfidence(0.42f)
                .setMinTrackingConfidence(0.40f)
                .setResultListener { result, _ -> handleHandResult(result) }
                .setErrorListener { err -> Log.e(TAG, "HandLandmarker error", err) }
                .build()
            handLandmarker = HandLandmarker.createFromOptions(appContext, options)
            Log.i(TAG, "HandLandmarker initialized with delegate=$delegate")
            true
        } catch (t: Throwable) {
            Log.w(TAG, "HandLandmarker init failed ($delegate): ${t.message}")
            false
        }
    }

    private fun handleGestureResult(result: GestureRecognizerResult) {
        if (released.get()) return
        val nowMs = SystemClock.elapsedRealtime()
        adaptCadence(nowMs)

        val handList = result.landmarks()
        val handednessList = result.handednesses()
        val gestureList = result.gestures()

        val rawHands = handList.mapIndexed { i, lmList ->
            val points = lmList.map { LandmarkPoint(it.x(), it.y(), it.z()) }
            val label = handednessList.getOrNull(i)?.firstOrNull()?.categoryName() ?: "Hand$i"
            val gesture = gestureList.getOrNull(i)?.firstOrNull()?.let { cat ->
                if (cat.score() >= 0.55f) cat.categoryName() else "None"
            } ?: "None"
            Triple(points, label, gesture)
        }
        publishTrackingState(rawHands, nowMs)
    }

    private fun handleHandResult(result: HandLandmarkerResult) {
        if (released.get()) return
        val nowMs = SystemClock.elapsedRealtime()
        adaptCadence(nowMs)

        val handList = result.landmarks()
        val handednessList = result.handednesses()
        val rawHands = handList.mapIndexed { i, lmList ->
            val points = lmList.map { LandmarkPoint(it.x(), it.y(), it.z()) }
            val label = handednessList.getOrNull(i)?.firstOrNull()?.categoryName() ?: "Hand$i"
            Triple(points, label, "None")
        }
        publishTrackingState(rawHands, nowMs)
    }

    private fun publishTrackingState(
        rawHands: List<Triple<List<LandmarkPoint>, String, String>>,
        nowMs: Long
    ) {
        val nowSec = nowMs / 1000.0
        if (rawHands.isEmpty()) {
            landmarkFilters.forEach { it.reset() }
            dualPinchVoter.reset()
            gestureVoter.reset()
            handStateRef.set(
                HandTrackingState(
                    mlFps = currentMlFps,
                    timestampMs = nowMs
                )
            )
            return
        }

        val trackedHands = rawHands.take(2).mapIndexed { idx, (rawPoints, label, gesture) ->
            val smoothed = landmarkFilters[idx].filterAll(rawPoints, nowSec)
            val palm = GestureMetrics.palmScale(smoothed)
            val pinchRatio = GestureMetrics.normalizedPinchRatio(smoothed)
            val pinching = pinchRatio <= GestureMetrics.DEFAULT_PINCH_RATIO_THRESHOLD
            val fingers = GestureMetrics.countExtendedFingers(smoothed)
            TrackedHand(
                landmarks = smoothed,
                handedness = label,
                palmScale = palm,
                pinchRatio = pinchRatio,
                isPinching = pinching,
                gestureLabel = gesture,
                extendedFingerCount = fingers
            )
        }

        if (trackedHands.size < 2) {
            landmarkFilters[1].reset()
        }

        val dualPinch = GestureMetrics.isDualPinching(trackedHands)
        if (dualPinchVoter.pushAndTrigger(dualPinch, nowMs) == true) {
            onGestureEvent(GestureEvent.DualPinchCycleShader)
        }

        // Single-hand discrete gesture remote controls (smoothed with majority vote + cooldown debounce).
        val bestGesture = trackedHands
            .map { it.gestureLabel }
            .firstOrNull { it != "None" && it != "Unknown" } ?: "None"
        val firedGesture = gestureVoter.pushAndTrigger(bestGesture, nowMs)
        when (firedGesture) {
            "Victory" -> onGestureEvent(GestureEvent.ShutterToggleRecord)
            "Open_Palm" -> if (trackedHands.size == 1) {
                onGestureEvent(GestureEvent.OpenPalmSmartAction)
            }
            "Thumb_Up" -> onGestureEvent(GestureEvent.ThumbUpClearActive)
            "Thumb_Down" -> onGestureEvent(GestureEvent.ThumbDownUndo)
            "Pointing_Up" -> onGestureEvent(GestureEvent.PointingUpCycleBgShader)
            "ILoveYou" -> onGestureEvent(GestureEvent.ILoveYouCycleMode)
        }

        val portalBounds = GestureMetrics.computeTwoHandPortal(trackedHands)
        handStateRef.set(
            HandTrackingState(
                hands = trackedHands,
                portalBounds = portalBounds,
                portalAlpha = if (portalBounds != null) 1f else 0f,
                isDualPinching = dualPinch,
                dominantGesture = bestGesture,
                mlFps = currentMlFps,
                timestampMs = nowMs
            )
        )
    }

    private fun adaptCadence(nowMs: Long) {
        mlFrameCount++
        val elapsed = nowMs - lastMlFpsMs
        if (elapsed >= 500L) {
            currentMlFps = mlFrameCount * 1000f / elapsed.toFloat()
            mlFrameCount = 0
            lastMlFpsMs = nowMs
        }
        val inferMs = nowMs - lastInferStartMs
        // Thermal throttle guard: step down to every 3rd frame if ML inference exceeds 36ms or governor lowers tier.
        frameStride = maxOf(recommendedStride, if (inferMs > 36L) 3 else 2)
    }

    private fun imageProxyToDownscaledBitmap(imageProxy: ImageProxy, mirrorX: Boolean): Bitmap {
        val raw = imageProxy.toBitmap()
        val maxDim = 320f
        val scale = (maxDim / maxOf(raw.width, raw.height)).coerceAtMost(1f)
        val matrix = Matrix().apply {
            postScale(scale, scale)
            val rot = imageProxy.imageInfo.rotationDegrees.toFloat()
            if (rot != 0f) {
                postRotate(rot)
            }
            if (mirrorX) {
                postScale(-1f, 1f)
            }
        }
        val transformed = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        if (transformed !== raw) {
            raw.recycle()
        }
        return transformed
    }

    companion object {
        private const val TAG = "GestureFX.ML"
        private const val GESTURE_MODEL_NAME = "gesture_recognizer.task"
        private const val HAND_MODEL_NAME = "hand_landmarker.task"
    }
}
