package com.messwerk.app.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.MicrophoneInfo
import android.os.Build
import android.os.Process
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

/**
 * Primitive-backed immutable sample snapshot for zero-boxing 25 Hz seismograph rendering.
 */
@Immutable
class SoundHistory(
    val values: FloatArray,
    val headIndex: Int,
    val version: Long
) {
    val size: Int get() = values.size

    fun getOrdered(i: Int): Float = values[(headIndex + i) % values.size]

    fun latest(): Float = values[(headIndex + values.size - 1) % values.size]

    override fun equals(other: Any?): Boolean =
        other is SoundHistory && version == other.version && headIndex == other.headIndex

    override fun hashCode(): Int = 31 * version.hashCode() + headIndex
}

@Immutable
data class SoundTelemetry(
    val currentDb: Float = 32.0f,
    val minDb: Float = 32.0f,
    val avgDb: Float = 32.0f,
    val peakDb: Float = 32.0f,
    val history: SoundHistory = SoundHistory(FloatArray(HISTORY_SIZE) { 32.0f }, 0, 0L),
    val tickCount: Long = 0L,
    val inputSourceBadge: String = "STANDBY"
) {
    companion object {
        const val HISTORY_SIZE = 200
    }
}

class DecibelMonitor(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val supportsUnprocessedProperty: Boolean =
        audioManager?.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"

    private val preferredSampleRateHz: Int = run {
        val raw = audioManager?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()
        when (raw) {
            48_000, 44_100 -> raw
            else -> 48_000
        }
    }

    private val _telemetry = MutableStateFlow(SoundTelemetry())
    val telemetry: StateFlow<SoundTelemetry> = _telemetry.asStateFlow()

    private val pausedFlow = MutableStateFlow(false)

    @Volatile
    private var resetRequested = false

    @Volatile
    private var activeRecorder: AudioRecord? = null

    private val lock = Any()
    private val audioDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            runnable.run()
        }, "messwerk-audio")
    }.asCoroutineDispatcher()

    private var scope: CoroutineScope? = null
    private var captureJob: Job? = null

    fun setPaused(pause: Boolean) {
        pausedFlow.value = pause
        if (pause) {
            runCatching { activeRecorder?.stop() }
        }
    }

    fun resetSessionStats() {
        resetRequested = true
        if (pausedFlow.value) {
            val cur = _telemetry.value.currentDb
            _telemetry.value = _telemetry.value.copy(
                minDb = cur,
                avgDb = cur,
                peakDb = cur
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        synchronized(lock) {
            if (captureJob?.isActive == true) return
            val newScope = CoroutineScope(SupervisorJob() + audioDispatcher)
            scope = newScope
            captureJob = newScope.launch { runCaptureLoop() }
        }
    }

    fun stop() {
        synchronized(lock) {
            runCatching { activeRecorder?.stop() }
            captureJob?.cancel()
            captureJob = null
            scope?.cancel()
            scope = null
        }
    }

    fun release() {
        stop()
        audioDispatcher.close()
    }

    private data class RecorderSession(
        val recorder: AudioRecord,
        val sampleRateHz: Int,
        val audioSource: Int
    )

    @SuppressLint("MissingPermission")
    private suspend fun CoroutineScope.runCaptureLoop() {
        val channelConfig = AudioFormat.CHANNEL_IN_MONO
        val audioFormat = AudioFormat.ENCODING_PCM_16BIT

        val ring = FloatArray(SoundTelemetry.HISTORY_SIZE) { 32.0f }
        var writeIdx = 0

        var smoothedDb = _telemetry.value.currentDb
        var hasFirstSample = _telemetry.value.tickCount > 0L
        var sessionMin = if (hasFirstSample) _telemetry.value.minDb else Float.POSITIVE_INFINITY
        var sessionPeak = if (hasFirstSample) _telemetry.value.peakDb else Float.NEGATIVE_INFINITY
        var sessionSum = if (hasFirstSample) _telemetry.value.avgDb.toDouble() else 0.0
        var sessionCount = if (hasFirstSample) 1L else 0L
        var ticks = _telemetry.value.tickCount

        while (isActive) {
            if (pausedFlow.value) {
                pausedFlow.first { !it }
                if (!isActive) break
            }

            val session = createRecorder(channelConfig, audioFormat)
            if (session == null) {
                delay(400L)
                continue
            }

            val recorder = session.recorder
            val sampleRate = session.sampleRateHz
            val chunkSamples = (sampleRate * 40) / 1000 // exact 40ms window -> 25 Hz
            val pcmBuffer = ShortArray(chunkSamples)
            val filter = AWeightingFilter(sampleRate)
            val badge = buildSourceBadge(session.audioSource, sampleRate)
            activeRecorder = recorder

            try {
                recorder.startRecording()
                val fullScaleSpl = resolveFullScaleSpl(recorder, session.audioSource)

                while (isActive && !pausedFlow.value) {
                    val read = recorder.read(pcmBuffer, 0, pcmBuffer.size)
                    if (read < 0) {
                        delay(250L)
                        break
                    }
                    if (read == 0) continue

                    val rms = filter.computeWeightedRms(pcmBuffer, read)
                    val instantDb = AWeightingFilter.rmsToSplDb(rms, referenceSplAtFullScale = fullScaleSpl)

                    if (!hasFirstSample) {
                        smoothedDb = instantDb
                        hasFirstSample = true
                        ring.fill(instantDb)
                        writeIdx = 0
                    } else {
                        val alpha = if (instantDb > smoothedDb) 0.55f else 0.28f
                        smoothedDb += alpha * (instantDb - smoothedDb)
                    }

                    if (resetRequested) {
                        resetRequested = false
                        sessionMin = smoothedDb
                        sessionPeak = smoothedDb
                        sessionSum = smoothedDb.toDouble()
                        sessionCount = 1L
                    } else {
                        sessionMin = min(sessionMin, smoothedDb)
                        sessionPeak = max(sessionPeak, smoothedDb)
                        sessionSum += smoothedDb.toDouble()
                        sessionCount++
                    }

                    ring[writeIdx] = smoothedDb
                    writeIdx = (writeIdx + 1) % ring.size
                    ticks++

                    val avg = (sessionSum / sessionCount.coerceAtLeast(1L)).toFloat()
                    val snapshot = SoundHistory(
                        values = ring.copyOf(),
                        headIndex = writeIdx,
                        version = ticks
                    )
                    _telemetry.value = SoundTelemetry(
                        currentDb = smoothedDb,
                        minDb = sessionMin,
                        avgDb = avg,
                        peakDb = sessionPeak,
                        history = snapshot,
                        tickCount = ticks,
                        inputSourceBadge = badge
                    )
                }
            } catch (_: SecurityException) {
                break
            } catch (_: IllegalStateException) {
                delay(300L)
            } finally {
                if (activeRecorder === recorder) {
                    activeRecorder = null
                }
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
            }
        }
    }

    private fun resolveFullScaleSpl(recorder: AudioRecord, audioSource: Int): Double {
        if (audioSource != MediaRecorder.AudioSource.UNPROCESSED) {
            return AWeightingFilter.DEFAULT_FULL_SCALE_SPL
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val halFullScale = runCatching {
                recorder.activeMicrophones.firstOrNull()?.let { mic ->
                    if (mic.sensitivity != MicrophoneInfo.SENSITIVITY_UNKNOWN) {
                        AWeightingFilter.fullScaleSplFromSensitivity(mic.sensitivity)
                    } else null
                }
            }.getOrNull()
            if (halFullScale != null) return halFullScale
        }
        return AWeightingFilter.UNPROCESSED_FULL_SCALE_SPL
    }

    private fun buildSourceBadge(audioSource: Int, sampleRateHz: Int): String {
        val rateTag = if (sampleRateHz == 48_000) "48k" else "44k"
        val srcTag = when (audioSource) {
            MediaRecorder.AudioSource.UNPROCESSED ->
                if (supportsUnprocessedProperty) "RAW" else "UNPROC"
            MediaRecorder.AudioSource.VOICE_RECOGNITION -> "VOICE"
            else -> "MIC"
        }
        return "$srcTag · $rateTag"
    }

    @SuppressLint("MissingPermission")
    private fun createRecorder(
        channelConfig: Int,
        audioFormat: Int
    ): RecorderSession? {
        val rates = if (preferredSampleRateHz == 48_000) intArrayOf(48_000, 44_100) else intArrayOf(44_100, 48_000)
        val sources = intArrayOf(
            MediaRecorder.AudioSource.UNPROCESSED,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )
        for (rate in rates) {
            val minBufBytes = AudioRecord.getMinBufferSize(rate, channelConfig, audioFormat)
            if (minBufBytes <= 0) continue
            val bufferBytes = max(minBufBytes * 2, 4096)
            for (src in sources) {
                val rec = runCatching {
                    AudioRecord(src, rate, channelConfig, audioFormat, bufferBytes)
                }.getOrNull()
                if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                    return RecorderSession(rec, rate, src)
                }
                rec?.release()
            }
        }
        return null
    }
}
