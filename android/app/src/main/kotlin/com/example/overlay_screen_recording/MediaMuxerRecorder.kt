package com.example.overlay_screen_recording

import android.annotation.SuppressLint
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import android.view.Surface
import java.io.FileDescriptor
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight screen + audio recorder using MediaCodec (H.264 + AAC) and MediaMuxer.
 * Supports four audio modes: "none", "mic", "media", and "media_mic".
 */
class MediaMuxerRecorder(
    private val width: Int,
    private val height: Int,
    private val densityDpi: Int,
    private val bitrate: Int,
    private val audioMode: String,
    private val projection: MediaProjection,
    private val outputFd: FileDescriptor?,
    private val outputPath: String?
) {
    companion object {
        private const val VIDEO_MIME = MediaFormat.MIMETYPE_VIDEO_AVC
        private const val AUDIO_MIME = MediaFormat.MIMETYPE_AUDIO_AAC
        private const val SAMPLE_RATE = 44100
        private const val CHANNEL_COUNT = 1
        private const val AUDIO_BITRATE = 128_000
        private const val TIMEOUT_US = 10_000L
    }

    private var videoEncoder: MediaCodec? = null
    private var audioEncoder: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var muxer: MediaMuxer? = null

    private var mediaAudioRecord: AudioRecord? = null
    private var micAudioRecord: AudioRecord? = null

    private val isRunning = AtomicBoolean(false)
    private val muxerStarted = AtomicBoolean(false)
    private val muxerLock = Any()

    private var videoTrackIndex = -1
    private var audioTrackIndex = -1
    private var hasAudio = false

    private var videoDrainThread: Thread? = null
    private var audioDrainThread: Thread? = null
    private var audioFeedThread: Thread? = null

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        return try {
            val useMedia = (audioMode == "media" || audioMode == "media_mic") &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
            val useMic = audioMode == "mic" || audioMode == "media_mic"
            hasAudio = useMedia || useMic

            muxer = if (outputFd != null) {
                MediaMuxer(outputFd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            } else {
                MediaMuxer(outputPath!!, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            }

            // Configure H.264 Video Encoder
            val videoFormat = MediaFormat.createVideoFormat(VIDEO_MIME, width, height).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                )
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, 30)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            }
            val vEnc = MediaCodec.createEncoderByType(VIDEO_MIME)
            vEnc.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = vEnc.createInputSurface()
            vEnc.start()
            videoEncoder = vEnc

            // Configure AAC Audio Encoder + AudioRecord(s) if requested
            if (hasAudio) {
                val audioFormat = MediaFormat.createAudioFormat(
                    AUDIO_MIME,
                    SAMPLE_RATE,
                    CHANNEL_COUNT
                ).apply {
                    setInteger(
                        MediaFormat.KEY_AAC_PROFILE,
                        MediaCodecInfo.CodecProfileLevel.AACObjectLC
                    )
                    setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BITRATE)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
                }
                val aEnc = MediaCodec.createEncoderByType(AUDIO_MIME)
                aEnc.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                aEnc.start()
                audioEncoder = aEnc

                val minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(4096)

                if (useMedia && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val captureConfig = AudioPlaybackCaptureConfiguration.Builder(projection)
                        .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                        .addMatchingUsage(AudioAttributes.USAGE_GAME)
                        .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                        .build()
                    val recFormat = AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build()
                    mediaAudioRecord = AudioRecord.Builder()
                        .setAudioFormat(recFormat)
                        .setBufferSizeInBytes(minBuf * 2)
                        .setAudioPlaybackCaptureConfig(captureConfig)
                        .build()
                }

                if (useMic) {
                    micAudioRecord = AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        minBuf * 2
                    )
                }

                if (mediaAudioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                    mediaAudioRecord?.release()
                    mediaAudioRecord = null
                }
                if (micAudioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                    micAudioRecord?.release()
                    micAudioRecord = null
                }
                if (mediaAudioRecord == null && micAudioRecord == null) {
                    throw IllegalStateException("AudioRecord could not be initialized (check Microphone permission)")
                }

                mediaAudioRecord?.startRecording()
                micAudioRecord?.startRecording()
            }

            virtualDisplay = projection.createVirtualDisplay(
                "OverlayRecorder",
                width,
                height,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                inputSurface,
                null,
                null
            )

            isRunning.set(true)

            videoDrainThread = Thread({ drainVideo() }, "VideoDrain").apply { start() }
            if (hasAudio) {
                audioFeedThread = Thread({ feedAudio() }, "AudioFeed").apply { start() }
                audioDrainThread = Thread({ drainAudio() }, "AudioDrain").apply { start() }
            }
            true
        } catch (e: Exception) {
            OverlayStateBus.notifyError("Recorder start failed: ${e.message}")
            stop()
            false
        }
    }

    fun stop() {
        if (!isRunning.compareAndSet(true, false)) {
            releaseResources()
            return
        }

        try {
            videoEncoder?.signalEndOfInputStream()
        } catch (_: Exception) {
        }

        try {
            audioFeedThread?.join(1500)
            videoDrainThread?.join(2000)
            audioDrainThread?.join(1500)
        } catch (_: InterruptedException) {
        }

        releaseResources()
    }

    private fun feedAudio() {
        val encoder = audioEncoder ?: return
        val chunkShorts = 1024
        val mediaBuf = ShortArray(chunkShorts)
        val micBuf = ShortArray(chunkShorts)
        val outBytes = ByteArray(chunkShorts * 2)
        val startNs = System.nanoTime()

        while (isRunning.get()) {
            val mediaCount = mediaAudioRecord?.read(mediaBuf, 0, chunkShorts) ?: 0
            val micCount = micAudioRecord?.read(micBuf, 0, chunkShorts) ?: 0
            val sampleCount = maxOf(mediaCount, micCount)
            if (sampleCount <= 0) continue

            for (i in 0 until sampleCount) {
                val m1 = if (i < mediaCount) mediaBuf[i].toInt() else 0
                val m2 = if (i < micCount) micBuf[i].toInt() else 0
                val mixed = (m1 + m2).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                outBytes[i * 2] = (mixed and 0xFF).toByte()
                outBytes[i * 2 + 1] = ((mixed shr 8) and 0xFF).toByte()
            }

            val inIndex = encoder.dequeueInputBuffer(TIMEOUT_US)
            if (inIndex >= 0) {
                val inputBuf: ByteBuffer? = encoder.getInputBuffer(inIndex)
                inputBuf?.clear()
                inputBuf?.put(outBytes, 0, sampleCount * 2)
                val ptsUs = (System.nanoTime() - startNs) / 1000L
                encoder.queueInputBuffer(inIndex, 0, sampleCount * 2, ptsUs, 0)
            }
        }

        val endIndex = encoder.dequeueInputBuffer(TIMEOUT_US)
        if (endIndex >= 0) {
            val ptsUs = (System.nanoTime() - startNs) / 1000L
            encoder.queueInputBuffer(endIndex, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        }
    }

    private fun drainVideo() {
        val encoder = videoEncoder ?: return
        val info = MediaCodec.BufferInfo()
        while (true) {
            val outIndex = encoder.dequeueOutputBuffer(info, TIMEOUT_US)
            if (outIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!isRunning.get()) break
            } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                synchronized(muxerLock) {
                    if (videoTrackIndex == -1) {
                        videoTrackIndex = muxer!!.addTrack(encoder.outputFormat)
                        tryStartMuxerLocked()
                    }
                }
            } else if (outIndex >= 0) {
                val encodedData = encoder.getOutputBuffer(outIndex)
                if (encodedData != null && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    if (info.size > 0 && muxerStarted.get()) {
                        encodedData.position(info.offset)
                        encodedData.limit(info.offset + info.size)
                        synchronized(muxerLock) {
                            muxer?.writeSampleData(videoTrackIndex, encodedData, info)
                        }
                    }
                }
                encoder.releaseOutputBuffer(outIndex, false)
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
            }
        }
    }

    private fun drainAudio() {
        val encoder = audioEncoder ?: return
        val info = MediaCodec.BufferInfo()
        while (true) {
            val outIndex = encoder.dequeueOutputBuffer(info, TIMEOUT_US)
            if (outIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!isRunning.get()) break
            } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                synchronized(muxerLock) {
                    if (audioTrackIndex == -1) {
                        audioTrackIndex = muxer!!.addTrack(encoder.outputFormat)
                        tryStartMuxerLocked()
                    }
                }
            } else if (outIndex >= 0) {
                val encodedData = encoder.getOutputBuffer(outIndex)
                if (encodedData != null && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    if (info.size > 0 && muxerStarted.get()) {
                        encodedData.position(info.offset)
                        encodedData.limit(info.offset + info.size)
                        synchronized(muxerLock) {
                            muxer?.writeSampleData(audioTrackIndex, encodedData, info)
                        }
                    }
                }
                encoder.releaseOutputBuffer(outIndex, false)
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
            }
        }
    }

    private fun tryStartMuxerLocked() {
        val videoReady = videoTrackIndex != -1
        val audioReady = !hasAudio || audioTrackIndex != -1
        if (videoReady && audioReady && muxerStarted.compareAndSet(false, true)) {
            muxer?.start()
        }
    }

    private fun releaseResources() {
        try {
            mediaAudioRecord?.stop()
            mediaAudioRecord?.release()
        } catch (_: Exception) {
        }
        mediaAudioRecord = null

        try {
            micAudioRecord?.stop()
            micAudioRecord?.release()
        } catch (_: Exception) {
        }
        micAudioRecord = null

        try {
            virtualDisplay?.release()
        } catch (_: Exception) {
        }
        virtualDisplay = null

        try {
            videoEncoder?.stop()
            videoEncoder?.release()
        } catch (_: Exception) {
        }
        videoEncoder = null

        try {
            audioEncoder?.stop()
            audioEncoder?.release()
        } catch (_: Exception) {
        }
        audioEncoder = null

        try {
            inputSurface?.release()
        } catch (_: Exception) {
        }
        inputSurface = null

        try {
            if (muxerStarted.get()) {
                muxer?.stop()
            }
            muxer?.release()
        } catch (_: Exception) {
        }
        muxer = null
    }
}
