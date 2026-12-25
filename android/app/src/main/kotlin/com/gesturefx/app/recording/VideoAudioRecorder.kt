package com.gesturefx.app.recording

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import android.view.Surface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Hardware H.264 video + AAC audio recorder using MediaCodec + AudioRecord + MediaMuxer.
 * Video frames arrive directly on [inputSurface] from the OpenGL ES 3.0 renderer (zero CPU copies!).
 */
class VideoAudioRecorder(
    private val context: Context,
    private val onSaved: (Uri?, String) -> Unit,
    private val onError: (String) -> Unit
) {
    private val muxerLock = Any()
    private val recording = AtomicBoolean(false)

    private var videoEncoder: MediaCodec? = null
    private var audioEncoder: MediaCodec? = null
    private var audioRecord: AudioRecord? = null
    private var mediaMuxer: MediaMuxer? = null
    private var outputPfd: ParcelFileDescriptor? = null
    private var outputUri: Uri? = null
    private var outputLabel: String = ""

    private var videoTrackIndex = -1
    private var audioTrackIndex = -1
    private var muxerStarted = false
    private var audioEnabled = false
    private var lastVideoPtsUs = -1L
    private var lastAudioPtsUs = -1L
    private var recordStartNs = 0L

    private var videoDrainThread: Thread? = null
    private var audioThread: Thread? = null

    var inputSurface: Surface? = null
        private set

    val isRecording: Boolean get() = recording.get()

    fun start(width: Int, height: Int, withAudio: Boolean): Boolean {
        if (recording.get()) return false

        // H.264 encoders require even dimensions; align to 16 for universal hardware support.
        val encW = ((width + 15) / 16 * 16).coerceAtLeast(320)
        val encH = ((height + 15) / 16 * 16).coerceAtLeast(320)

        return try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            outputLabel = "GestureFX_$timestamp.mp4"
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, outputLabel)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/GestureFX")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore returned null URI")
            outputUri = uri
            val pfd = resolver.openFileDescriptor(uri, "rw")
                ?: throw IllegalStateException("Could not open output FD")
            outputPfd = pfd
            mediaMuxer = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            // 1. Video H.264 hardware encoder
            val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, encW, encH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, estimateBitrate(encW, encH))
                setInteger(MediaFormat.KEY_FRAME_RATE, 60)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            videoEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                inputSurface = createInputSurface()
                start()
            }

            // 2. Optional AAC audio encoder + AudioRecord
            audioEnabled = withAudio && initAudioPipeline()
            videoTrackIndex = -1
            audioTrackIndex = -1
            muxerStarted = false
            lastVideoPtsUs = -1L
            lastAudioPtsUs = -1L
            recordStartNs = System.nanoTime()
            recording.set(true)

            videoDrainThread = Thread({ drainVideoLoop() }, "GestureFX-VidEnc").apply { start() }
            if (audioEnabled) {
                audioThread = Thread({ audioCaptureAndEncodeLoop() }, "GestureFX-AudEnc").apply { start() }
            }

            Log.i(TAG, "Recording started: ${encW}x${encH}, audio=$audioEnabled, file=$outputLabel")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to start recording", t)
            cleanupAfterError()
            onError("Recording start failed: ${t.message}")
            false
        }
    }

    /**
     * Signals the video drain loop to check for available output buffers without stalling the GL thread.
     */
    fun notifyVideoFrameAvailable() {
        // Video drain thread continuously polls dequeueOutputBuffer with a short timeout.
    }

    fun stop() {
        if (!recording.compareAndSet(true, false)) return

        try {
            videoEncoder?.signalEndOfInputStream()
        } catch (t: Throwable) {
            Log.w(TAG, "signalEndOfInputStream warning", t)
        }

        try {
            audioThread?.join(1500)
        } catch (_: InterruptedException) {
        }
        try {
            videoDrainThread?.join(2000)
        } catch (_: InterruptedException) {
        }

        val savedUri = outputUri
        val savedName = outputLabel
        var muxSucceeded = false

        synchronized(muxerLock) {
            try {
                if (muxerStarted) {
                    mediaMuxer?.stop()
                    muxSucceeded = true
                }
            } catch (t: Throwable) {
                Log.w(TAG, "MediaMuxer stop failed (recording may be too short)", t)
            } finally {
                runCatching { mediaMuxer?.release() }
                mediaMuxer = null
            }
        }

        releaseCodecs()
        runCatching { outputPfd?.close() }
        outputPfd = null

        if (savedUri != null) {
            if (muxSucceeded) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val done = ContentValues().apply {
                        put(MediaStore.Video.Media.IS_PENDING, 0)
                    }
                    runCatching { context.contentResolver.update(savedUri, done, null, null) }
                }
                onSaved(savedUri, "Movies/GestureFX/$savedName")
            } else {
                runCatching { context.contentResolver.delete(savedUri, null, null) }
                onError("Recording too short or empty.")
            }
        }
        outputUri = null
    }

    @SuppressLint("MissingPermission")
    private fun initAudioPipeline(): Boolean {
        return try {
            val channelMask = AudioFormat.CHANNEL_IN_MONO
            val minBuf = AudioRecord.getMinBufferSize(
                AUDIO_SAMPLE_RATE,
                channelMask,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) return false

            val recorder = AudioRecord(
                MediaRecorder.AudioSource.CAMCORDER,
                AUDIO_SAMPLE_RATE,
                channelMask,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                return false
            }

            val format = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                AUDIO_SAMPLE_RATE,
                1
            ).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BIT_RATE)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, minBuf * 2)
            }

            val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }

            audioRecord = recorder
            audioEncoder = encoder
            recorder.startRecording()
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Audio pipeline disabled: ${t.message}")
            runCatching { audioRecord?.release() }
            runCatching { audioEncoder?.release() }
            audioRecord = null
            audioEncoder = null
            false
        }
    }

    private fun drainVideoLoop() {
        val codec = videoEncoder ?: return
        val info = MediaCodec.BufferInfo()
        while (true) {
            val idx = try {
                codec.dequeueOutputBuffer(info, 10_000L)
            } catch (t: Throwable) {
                Log.w(TAG, "Video dequeue error", t)
                break
            }

            when {
                idx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!recording.get()) break
                }
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    synchronized(muxerLock) {
                        if (!muxerStarted && mediaMuxer != null) {
                            videoTrackIndex = mediaMuxer!!.addTrack(codec.outputFormat)
                            maybeStartMuxerLocked()
                        }
                    }
                }
                idx >= 0 -> {
                    val buf = codec.getOutputBuffer(idx)
                    if (buf != null && info.size > 0 &&
                        (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                    ) {
                        synchronized(muxerLock) {
                            if (muxerStarted && videoTrackIndex >= 0 && mediaMuxer != null) {
                                // Enforce strictly monotonic PTS.
                                if (info.presentationTimeUs <= lastVideoPtsUs) {
                                    info.presentationTimeUs = lastVideoPtsUs + 1L
                                }
                                lastVideoPtsUs = info.presentationTimeUs
                                buf.position(info.offset)
                                buf.limit(info.offset + info.size)
                                mediaMuxer!!.writeSampleData(videoTrackIndex, buf, info)
                            }
                        }
                    }
                    codec.releaseOutputBuffer(idx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
        }
    }

    private fun audioCaptureAndEncodeLoop() {
        val recorder = audioRecord ?: return
        val codec = audioEncoder ?: return
        val pcmBuffer = ByteArray(4096)
        val info = MediaCodec.BufferInfo()

        while (recording.get()) {
            val read = recorder.read(pcmBuffer, 0, pcmBuffer.size)
            if (read > 0) {
                val inputIdx = codec.dequeueInputBuffer(10_000L)
                if (inputIdx >= 0) {
                    val inputBuf = codec.getInputBuffer(inputIdx)
                    inputBuf?.clear()
                    inputBuf?.put(pcmBuffer, 0, read)
                    val ptsUs = (System.nanoTime() - recordStartNs) / 1000L
                    codec.queueInputBuffer(inputIdx, 0, read, ptsUs.coerceAtLeast(0L), 0)
                }
            }
            drainAudioOutput(codec, info, eos = false)
        }

        // Send audio EOS and drain remaining frames.
        val eosIdx = runCatching { codec.dequeueInputBuffer(10_000L) }.getOrDefault(-1)
        if (eosIdx >= 0) {
            val ptsUs = (System.nanoTime() - recordStartNs) / 1000L
            runCatching {
                codec.queueInputBuffer(
                    eosIdx,
                    0,
                    0,
                    ptsUs.coerceAtLeast(0L),
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                )
            }
        }
        drainAudioOutput(codec, info, eos = true)
    }

    private fun drainAudioOutput(codec: MediaCodec, info: MediaCodec.BufferInfo, eos: Boolean) {
        var attempts = 0
        while (true) {
            val idx = runCatching { codec.dequeueOutputBuffer(info, if (eos) 10_000L else 0L) }
                .getOrDefault(MediaCodec.INFO_TRY_AGAIN_LATER)
            when {
                idx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!eos || ++attempts > 8) return
                }
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    synchronized(muxerLock) {
                        if (!muxerStarted && mediaMuxer != null) {
                            audioTrackIndex = mediaMuxer!!.addTrack(codec.outputFormat)
                            maybeStartMuxerLocked()
                        }
                    }
                }
                idx >= 0 -> {
                    val buf = codec.getOutputBuffer(idx)
                    if (buf != null && info.size > 0 &&
                        (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                    ) {
                        synchronized(muxerLock) {
                            if (muxerStarted && audioTrackIndex >= 0 && mediaMuxer != null) {
                                if (info.presentationTimeUs <= lastAudioPtsUs) {
                                    info.presentationTimeUs = lastAudioPtsUs + 1L
                                }
                                lastAudioPtsUs = info.presentationTimeUs
                                buf.position(info.offset)
                                buf.limit(info.offset + info.size)
                                mediaMuxer!!.writeSampleData(audioTrackIndex, buf, info)
                            }
                        }
                    }
                    codec.releaseOutputBuffer(idx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
                }
            }
        }
    }

    private fun maybeStartMuxerLocked() {
        val videoReady = videoTrackIndex >= 0
        val audioReady = !audioEnabled || audioTrackIndex >= 0
        if (!muxerStarted && videoReady && audioReady) {
            mediaMuxer?.start()
            muxerStarted = true
            Log.i(TAG, "MediaMuxer started (videoTrack=$videoTrackIndex, audioTrack=$audioTrackIndex)")
        }
    }

    private fun cleanupAfterError() {
        recording.set(false)
        releaseCodecs()
        synchronized(muxerLock) {
            runCatching { mediaMuxer?.release() }
            mediaMuxer = null
            muxerStarted = false
        }
        runCatching { outputPfd?.close() }
        outputPfd = null
        outputUri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
        outputUri = null
    }

    private fun releaseCodecs() {
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null

        runCatching { audioEncoder?.stop() }
        runCatching { audioEncoder?.release() }
        audioEncoder = null

        runCatching { videoEncoder?.stop() }
        runCatching { videoEncoder?.release() }
        videoEncoder = null

        runCatching { inputSurface?.release() }
        inputSurface = null
    }

    private fun estimateBitrate(width: Int, height: Int): Int {
        val pixels = width * height
        return when {
            pixels >= 1080 * 1920 -> 14_000_000
            pixels >= 720 * 1280 -> 8_000_000
            else -> 5_000_000
        }
    }

    companion object {
        private const val TAG = "GestureFX.Recorder"
        private const val AUDIO_SAMPLE_RATE = 44_100
        private const val AUDIO_BIT_RATE = 128_000
    }
}
