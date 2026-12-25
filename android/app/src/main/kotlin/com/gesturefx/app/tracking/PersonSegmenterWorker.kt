package com.gesturefx.app.tracking

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import com.gesturefx.app.model.PersonMaskFrame
import com.gesturefx.app.model.SegmenterStatus
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.imagesegmenter.ImageSegmenter
import com.google.mediapipe.tasks.vision.imagesegmenter.ImageSegmenterResult
import java.io.File
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Decoupled MediaPipe Image Segmenter worker producing compact temporally-smoothed R8 person masks
 * for Clean-Plate Invisibility, Predator Refractive Cloak, and Freeze-Frame Clone Trails.
 *
 * Lazily runs inference only when [enabled] is true so Phase 0/1 modes stay zero-overhead.
 */
class PersonSegmenterWorker(
    context: Context,
    private val maskStateRef: AtomicReference<PersonMaskFrame?>,
    private val onStatusChange: (SegmenterStatus) -> Unit
) {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "GestureFX-Seg")
    }

    private var segmenter: ImageSegmenter? = null
    private val released = AtomicBoolean(false)
    private val initRequested = AtomicBoolean(false)
    @Volatile
    var enabled: Boolean = false

    private var frameCounter = 0
    private var frameStride = 2
    private var lastInferStartMs = 0L
    private var prevSmoothedMask: ByteArray? = null

    fun ensureInitialized() {
        if (released.get() || !initRequested.compareAndSet(false, true)) return
        executor.execute {
            if (released.get()) return@execute
            onStatusChange(SegmenterStatus.INITIALIZING)
            initializeModel()
        }
    }

    fun processBitmap(uprightBitmap: Bitmap) {
        if (!enabled || released.get()) return
        if (segmenter == null) {
            ensureInitialized()
            return
        }

        frameCounter++
        if (frameCounter % frameStride != 0) return

        val nowMs = SystemClock.elapsedRealtime()
        lastInferStartMs = nowMs
        try {
            val mpImage = BitmapImageBuilder(uprightBitmap).build()
            segmenter?.segmentAsync(mpImage, nowMs)
        } catch (t: Throwable) {
            Log.w(TAG, "Segmentation skipped: ${t.message}")
        }
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        executor.execute {
            runCatching { segmenter?.close() }
            segmenter = null
            prevSmoothedMask = null
            maskStateRef.set(null)
        }
        executor.shutdown()
    }

    private fun initializeModel() {
        val source = resolveAssetOrFile(SEGMENTER_MODEL_NAME)
        if (source == null) {
            Log.w(TAG, "No $SEGMENTER_MODEL_NAME found in assets/models/ or filesDir/models/")
            onStatusChange(SegmenterStatus.MODEL_MISSING)
            return
        }

        if (tryInit(source, Delegate.GPU) || tryInit(source, Delegate.CPU)) {
            onStatusChange(SegmenterStatus.ACTIVE)
        } else {
            onStatusChange(SegmenterStatus.ERROR)
        }
    }

    private fun resolveAssetOrFile(fileName: String): Pair<Boolean, String>? {
        val assetPath = "models/$fileName"
        val inAssets = runCatching {
            appContext.assets.open(assetPath).use { true }
        }.getOrDefault(false)
        if (inAssets) return true to assetPath

        val diskFile = File(appContext.filesDir, "models/$fileName")
        if (diskFile.exists() && diskFile.length() > 50_000L) {
            return false to diskFile.absolutePath
        }
        return null
    }

    private fun tryInit(source: Pair<Boolean, String>, delegate: Delegate): Boolean {
        return try {
            val (isAsset, path) = source
            val baseOptions = BaseOptions.builder()
                .setDelegate(delegate)
                .apply {
                    if (isAsset) {
                        setModelAssetPath(path)
                    } else {
                        val file = File(path)
                        val mapped = file.inputStream().channel.use { ch ->
                            ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size())
                        }
                        setModelAssetBuffer(mapped)
                    }
                }
                .build()

            val options = ImageSegmenter.ImageSegmenterOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setOutputConfidenceMasks(true)
                .setOutputCategoryMask(false)
                .setResultListener { result, _ -> handleResult(result) }
                .setErrorListener { err -> Log.e(TAG, "ImageSegmenter error", err) }
                .build()

            segmenter = ImageSegmenter.createFromOptions(appContext, options)
            Log.i(TAG, "ImageSegmenter initialized with delegate=$delegate")
            true
        } catch (t: Throwable) {
            Log.w(TAG, "ImageSegmenter init failed ($delegate): ${t.message}")
            false
        }
    }

    private fun handleResult(result: ImageSegmenterResult) {
        if (released.get()) return
        val nowMs = SystemClock.elapsedRealtime()
        val inferMs = nowMs - lastInferStartMs
        frameStride = if (inferMs > 30L) 3 else 2

        val masksOpt = result.confidenceMasks()
        if (!masksOpt.isPresent) return
        val masks = masksOpt.get()
        if (masks.isEmpty()) return

        // Support both 1-mask (selfie_segmenter) and 2+-mask (multiclass) models.
        val personImage = if (masks.size >= 2) masks[1] else masks[0]
        val w = personImage.width
        val h = personImage.height
        if (w <= 0 || h <= 0) return

        val byteBuf = ByteBufferExtractor.extract(personImage)
        byteBuf.order(ByteOrder.nativeOrder())
        val floatBuf = byteBuf.asFloatBuffer()
        val count = (w * h).coerceAtMost(floatBuf.remaining())
        val floats = FloatArray(count)
        floatBuf.rewind()
        floatBuf.get(floats, 0, count)

        val smoothedBytes = MaskConversion.floatMaskToBytes(floats, prevSmoothedMask, temporalAlpha = 0.65f)
        prevSmoothedMask = smoothedBytes
        maskStateRef.set(PersonMaskFrame(smoothedBytes, w, h, nowMs))
    }

    companion object {
        private const val TAG = "GestureFX.Seg"
        private const val SEGMENTER_MODEL_NAME = "selfie_segmenter.tflite"
    }
}
