package com.messwerk.app.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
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
    val tickCount: Long = 0L
) {
    companion object {
        const val HISTORY_SIZE = 200
    }
}

class DecibelMonitor {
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
            // Immediately release/stop the active AudioRecord so mic hardware & privacy dot turn off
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

    @SuppressLint("MissingPermission")
    private suspend fun CoroutineScope.runCaptureLoop() {
        val sampleRate = 44_100
        val channelConfig = AudioFormat.CHANNEL_IN_MONO
        val audioFormat = AudioFormat.ENCODING_PCM_16BIT
        val minBufBytes = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)
        if (minBufBytes <= 0) return

        val bufferBytes = max(minBufBytes * 2, 4096)
        val chunkSamples = 1764 // ~40ms window -> ~25 Hz seismograph update rate
        val pcmBuffer = ShortArray(chunkSamples)
        val filter = AWeightingFilter(sampleRate)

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
            // Suspend completely while paused: mic HAL off, 0% CPU, green privacy dot off
            if (pausedFlow.value) {
                pausedFlow.first { !it }
                if (!isActive) break
                filter.reset()
            }

            val recorder = createRecorder(sampleRate, channelConfig, audioFormat, bufferBytes)
            if (recorder == null) {
                delay(400L)
                continue
            }
            activeRecorder = recorder

            try {
                recorder.startRecording()

                while (isActive && !pausedFlow.value) {
                    val read = recorder.read(pcmBuffer, 0, pcmBuffer.size)
                    if (read < 0) {
                        // Mic preempted (e.g., phone call) — break out & back off instead of CPU spinning
                        delay(250L)
                        break
                    }
                    if (read == 0) continue

                    val rms = filter.computeWeightedRms(pcmBuffer, read)
                    val instantDb = AWeightingFilter.rmsToSplDb(rms)

                    if (!hasFirstSample) {
                        smoothedDb = instantDb
                        hasFirstSample = true
                        ring.fill(instantDb)
                        writeIdx = 0
                    } else {
                        // IEC Fast-like ballistic response: crisp attack, natural decay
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
                    // Copy primitive FloatArray once (~800 bytes, zero boxed Float allocations)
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
                        tickCount = ticks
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

    @SuppressLint("MissingPermission")
    private fun createRecorder(
        sampleRate: Int,
        channelConfig: Int,
        audioFormat: Int,
        bufferBytes: Int
    ): AudioRecord? {
        val sources = listOf(
            MediaRecorder.AudioSource.UNPROCESSED,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )
        for (src in sources) {
            val rec = runCatching {
                AudioRecord(src, sampleRate, channelConfig, audioFormat, bufferBytes)
            }.getOrNull()
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                return rec
            }
            rec?.release()
        }
        return null
    }
}
