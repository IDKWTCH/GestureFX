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
    private val onGestureEvent: (GestureEvent) -> Unit,
    private val onError: (String) -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "GestureFX-ML").apply { priority = Thread.NORM_PRIORITY }
    }
    private val modelLock = Any()

    @Volatile
    private var gestureRecognizer: GestureRecognizer? = null
    @Volatile
    private var handLandmarker: HandLandmarker? = null

    private val released = AtomicBoolean(false)
    private val frameCounter = java.util.concurrent.atomic.AtomicInteger(0)
    private val sentFrameCount = java.util.concurrent.atomic.AtomicLong(0L)
    private val resultCount = java.util.concurrent.atomic.AtomicLong(0L)
    private var mlFrameCount = 0
    private var lastMlFpsMs = SystemClock.elapsedRealtime()
    @Volatile
    private var currentMlFps = 0f
    @Volatile
    private var lastInferMs = 0L
    @Volatile
    private var lastErrorReportedMs = 0L

    @Volatile
    var activeModelName: String = "-"
        private set
    @Volatile
    var activeDelegateName: String = "-"
        private set
    @Volatile
    var lastError: String? = null
        private set

    // Adaptive cadence: every 2nd frame normally; drops to every 3rd/4th if inference lags.
    @Volatile
    private var frameStride = 2
    @Volatile
    private var lastInferStartMs = 0L
    private var lastSentTimestampMs = 0L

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

    @Volatile
    private var currentMirror = true
    @Volatile
    private var recommendedStride = 2

    fun hasActiveModel(): Boolean = gestureRecognizer != null || handLandmarker != null

    fun shouldProcessNextFrame(): Boolean {
        if (released.get() || !hasActiveModel()) return false
        val count = frameCounter.incrementAndGet()
        return count % frameStride == 0
    }

    fun buildDiagnostics(): String {
        val err = lastError?.let { " | err=${it.take(60)}" } ?: ""
        return "$activeModelName/$activeDelegateName · ${currentMlFps.toInt()}Hz · " +
            "sent=${sentFrameCount.get()} res=${resultCount.get()} · ${lastInferMs}ms (s$frameStride)$err"
    }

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
    fun processBitmap(bitmap: Bitmap, isFrontCamera: Boolean, forceRun: Boolean = false) {
        currentMirror = isFrontCamera
        if (released.get() || !hasActiveModel()) return
        if (!forceRun && !shouldProcessNextFrame()) return

        try {
            val safeBitmap = if (bitmap.config == Bitmap.Config.ARGB_8888) {
                bitmap
            } else {
                bitmap.copy(Bitmap.Config.ARGB_8888, false)
                    ?: throw IllegalStateException("Bitmap ARGB_8888 copy failed (config=${bitmap.config})")
            }
            val mpImage = BitmapImageBuilder(safeBitmap).build()
            synchronized(modelLock) {
                if (released.get()) return
                val gr = gestureRecognizer
                val hl = handLandmarker
                if (gr == null && hl == null) return
                val ts = maxOf(SystemClock.elapsedRealtime(), lastSentTimestampMs + 1L)
                lastSentTimestampMs = ts
                lastInferStartMs = ts
                sentFrameCount.incrementAndGet()
                if (gr != null) {
                    gr.recognizeAsync(mpImage, ts)
                } else {
                    hl?.detectAsync(mpImage, ts)
                }
            }
        } catch (t: Throwable) {
            reportRuntimeError("Inference failed: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    /**
     * Called by CameraX ImageAnalysis (STRATEGY_KEEP_ONLY_LATEST).
     * Always closes [imageProxy] cleanly even when skipping frames.
     */
    fun processFrame(imageProxy: ImageProxy, isFrontCamera: Boolean) {
        currentMirror = isFrontCamera
        if (!shouldProcessNextFrame()) {
            imageProxy.close()
            return
        }

        try {
            val bitmap = imageProxyToDownscaledBitmap(imageProxy, isFrontCamera)
            processBitmap(bitmap, isFrontCamera, forceRun = true)
        } catch (t: Throwable) {
            reportRuntimeError("Frame convert failed: ${t.javaClass.simpleName}: ${t.message}")
        } finally {
            imageProxy.close()
        }
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        executor.execute {
            synchronized(modelLock) {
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
        }
        executor.shutdown()
    }

    private fun initializeModels() {
        var initError: String? = null

        val gestureAsset = resolveAssetOrFile(GESTURE_MODEL_NAME)
        if (gestureAsset != null) {
            // Default to CPU first: Mali/Dimensity GPUs can silently succeed init with Delegate.GPU
            // and then drop every frame asynchronously inside ErrorListener in LIVE_STREAM mode.
            val cpuErr = tryInitGestureRecognizer(gestureAsset, Delegate.CPU)
            if (cpuErr == null) {
                activeModelName = "GR"
                activeDelegateName = "CPU"
                lastError = null
                onStatusChange(TrackingStatus.ACTIVE)
                return
            }
            initError = "GR/CPU: $cpuErr"

            val gpuErr = tryInitGestureRecognizer(gestureAsset, Delegate.GPU)
            if (gpuErr == null) {
                activeModelName = "GR"
                activeDelegateName = "GPU"
                lastError = null
                onStatusChange(TrackingStatus.ACTIVE)
                return
            }
            initError += " | GR/GPU: $gpuErr"
        }

        val handAsset = resolveAssetOrFile(HAND_MODEL_NAME)
        if (handAsset != null) {
            val cpuErr = tryInitHandLandmarker(handAsset, Delegate.CPU)
            if (cpuErr == null) {
                activeModelName = "HL"
                activeDelegateName = "CPU"
                lastError = null
                onStatusChange(TrackingStatus.ACTIVE)
                return
            }
            initError = listOfNotNull(initError, "HL/CPU: $cpuErr").joinToString(" | ")

            val gpuErr = tryInitHandLandmarker(handAsset, Delegate.GPU)
            if (gpuErr == null) {
                activeModelName = "HL"
                activeDelegateName = "GPU"
                lastError = null
                onStatusChange(TrackingStatus.ACTIVE)
                return
            }
            initError += " | HL/GPU: $gpuErr"
        }

        if (gestureAsset == null && handAsset == null) {
            val msg = "No MediaPipe .task model found in assets/models/ or filesDir/models/"
            Log.w(TAG, msg)
            lastError = msg
            onStatusChange(TrackingStatus.MODEL_MISSING)
            onError(msg)
        } else {
            val msg = initError ?: "MediaPipe init failed"
            Log.e(TAG, msg)
            lastError = msg
            onStatusChange(TrackingStatus.ERROR)
            onError(msg)
        }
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

    private fun tryInitGestureRecognizer(source: Pair<Boolean, String>, delegate: Delegate): String? {
        return try {
            val base = buildBaseOptions(source, delegate)
            val options = GestureRecognizer.GestureRecognizerOptions.builder()
                .setBaseOptions(base)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(2)
                .setMinHandDetectionConfidence(0.40f)
                .setMinHandPresenceConfidence(0.40f)
                .setMinTrackingConfidence(0.38f)
                .setResultListener { result, _ -> handleGestureResult(result) }
                .setErrorListener { err ->
                    reportRuntimeError("GR/$delegate: ${err.javaClass.simpleName}: ${err.message}")
                }
                .build()
            val created = GestureRecognizer.createFromOptions(appContext, options)
            synchronized(modelLock) {
                gestureRecognizer = created
            }
            Log.i(TAG, "GestureRecognizer initialized with delegate=$delegate")
            null
        } catch (t: Throwable) {
            val msg = "${t.javaClass.simpleName}: ${t.message}"
            Log.w(TAG, "GestureRecognizer init failed ($delegate): $msg", t)
            msg
        }
    }

    private fun tryInitHandLandmarker(source: Pair<Boolean, String>, delegate: Delegate): String? {
        return try {
            val base = buildBaseOptions(source, delegate)
            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(base)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(2)
                .setMinHandDetectionConfidence(0.40f)
                .setMinHandPresenceConfidence(0.40f)
                .setMinTrackingConfidence(0.38f)
                .setResultListener { result, _ -> handleHandResult(result) }
                .setErrorListener { err ->
                    reportRuntimeError("HL/$delegate: ${err.javaClass.simpleName}: ${err.message}")
                }
                .build()
            val created = HandLandmarker.createFromOptions(appContext, options)
            synchronized(modelLock) {
                handLandmarker = created
            }
            Log.i(TAG, "HandLandmarker initialized with delegate=$delegate")
            null
        } catch (t: Throwable) {
            val msg = "${t.javaClass.simpleName}: ${t.message}"
            Log.w(TAG, "HandLandmarker init failed ($delegate): $msg", t)
            msg
        }
    }

    private fun reportRuntimeError(msg: String) {
        Log.e(TAG, msg)
        lastError = msg
        val now = SystemClock.elapsedRealtime()
        if (now - lastErrorReportedMs >= 1500L) {
            lastErrorReportedMs = now
            onError(msg)
        }
    }

    private fun handleGestureResult(result: GestureRecognizerResult) {
        if (released.get()) return
        val nowMs = SystemClock.elapsedRealtime()
        resultCount.incrementAndGet()
        adaptCadence(nowMs)

        val handList = result.landmarks()
        val handednessList = result.handednesses()
        val gestureList = result.gestures()

        val rawHands = handList.mapIndexed { i, lmList ->
            val points = lmList.map { LandmarkPoint(it.x(), it.y(), it.z()) }
            val label = handednessList.getOrNull(i)?.firstOrNull()?.categoryName() ?: "Hand$i"
            val gesture = gestureList.getOrNull(i)?.firstOrNull()?.let { cat ->
                if (cat.score() >= 0.52f) cat.categoryName() else "None"
            } ?: "None"
            Triple(points, label, gesture)
        }
        publishTrackingState(rawHands, nowMs)
    }

    private fun handleHandResult(result: HandLandmarkerResult) {
        if (released.get()) return
        val nowMs = SystemClock.elapsedRealtime()
        resultCount.incrementAndGet()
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
        val inferMs = (nowMs - lastInferStartMs).coerceAtLeast(0L)
        lastInferMs = inferMs
        // Thermal throttle guard: step down stride if CPU inference lags or governor lowers tier.
        frameStride = maxOf(
            recommendedStride,
            when {
                inferMs > 70L -> 4
                inferMs > 42L -> 3
                else -> 2
            }
        )
    }

    private fun imageProxyToDownscaledBitmap(imageProxy: ImageProxy, mirrorX: Boolean): Bitmap {
        val raw = imageProxy.toBitmap()
        val maxDim = 480f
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
