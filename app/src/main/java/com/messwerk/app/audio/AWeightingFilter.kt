package com.messwerk.app.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Second-order IIR biquad section (Direct Form II Transposed).
 */
class Biquad(
    var b0: Double,
    var b1: Double,
    var b2: Double,
    private val a1: Double,
    private val a2: Double
) {
    private var z1 = 0.0
    private var z2 = 0.0

    fun process(x: Double): Double {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }

    fun reset() {
        z1 = 0.0
        z2 = 0.0
    }

    fun magnitudeAt(freqHz: Double, sampleRate: Double): Double {
        val w = 2.0 * PI * freqHz / sampleRate
        val cosW = cos(w)
        val sinW = sin(w)
        val cos2W = cos(2.0 * w)
        val sin2W = sin(2.0 * w)

        val numRe = b0 + b1 * cosW + b2 * cos2W
        val numIm = -(b1 * sinW + b2 * sin2W)
        val denRe = 1.0 + a1 * cosW + a2 * cos2W
        val denIm = -(a1 * sinW + a2 * sin2W)

        return hypot(numRe, numIm) / hypot(denRe, denIm)
    }
}

/**
 * IEC 61672-1 A-weighting digital filter cascade via prewarped bilinear transform,
 * unity-normalized at 1000 Hz. Uses 3 direct fields for zero-allocation 44.1/48 kHz DSP.
 */
class AWeightingFilter(sampleRateHz: Int = 44_100) {
    private val s1: Biquad
    private val s2: Biquad
    private val s3: Biquad

    init {
        val fs = sampleRateHz.toDouble().coerceAtLeast(8000.0)
        val k = 2.0 * fs

        // Prewarped IEC 61672-1 poles for accurate high-frequency response at 44.1 / 48 kHz
        fun prewarp(freqHz: Double): Double {
            val clampedFreq = freqHz.coerceAtMost(fs * 0.45)
            return k * tan(PI * clampedFreq / fs)
        }

        val w1 = prewarp(20.598997)
        val w2 = prewarp(107.65265)
        val w3 = prewarp(737.86223)
        val w4 = prewarp(12194.217)

        // Section 1: s^2 / (s + w1)^2
        val d1a0 = (k + w1) * (k + w1)
        s1 = Biquad(
            b0 = (k * k) / d1a0,
            b1 = (-2.0 * k * k) / d1a0,
            b2 = (k * k) / d1a0,
            a1 = (2.0 * (w1 * w1 - k * k)) / d1a0,
            a2 = ((k - w1) * (k - w1)) / d1a0
        )

        // Section 2: s^2 / ((s + w2)(s + w3))
        val d2a0 = (k + w2) * (k + w3)
        s2 = Biquad(
            b0 = (k * k) / d2a0,
            b1 = (-2.0 * k * k) / d2a0,
            b2 = (k * k) / d2a0,
            a1 = (2.0 * (w2 * w3 - k * k)) / d2a0,
            a2 = ((k - w2) * (k - w3)) / d2a0
        )

        // Section 3: w4^2 / (s + w4)^2 (unity gain at 1000 Hz folded directly into numerator)
        val d3a0 = (k + w4) * (k + w4)
        s3 = Biquad(
            b0 = (w4 * w4) / d3a0,
            b1 = (2.0 * w4 * w4) / d3a0,
            b2 = (w4 * w4) / d3a0,
            a1 = (2.0 * (w4 * w4 - k * k)) / d3a0,
            a2 = ((k - w4) * (k - w4)) / d3a0
        )

        val mag1k = s1.magnitudeAt(1000.0, fs) *
            s2.magnitudeAt(1000.0, fs) *
            s3.magnitudeAt(1000.0, fs)
        val norm = if (mag1k > 1e-9) 1.0 / mag1k else 1.0
        s3.b0 *= norm
        s3.b1 *= norm
        s3.b2 *= norm
    }

    fun processSample(sampleNormalized: Double): Double =
        s3.process(s2.process(s1.process(sampleNormalized)))

    fun reset() {
        s1.reset()
        s2.reset()
        s3.reset()
    }

    fun computeWeightedRms(pcm16: ShortArray, count: Int): Double {
        if (count <= 0) return 0.0
        var sumSq = 0.0
        for (i in 0 until count) {
            val weighted = processSample(pcm16[i].toDouble() * INV_32768)
            sumSq += weighted * weighted
        }
        return sqrt(sumSq / count)
    }

    companion object {
        private const val INV_32768 = 1.0 / 32768.0
        const val DEFAULT_FULL_SCALE_SPL = 96.0
        // Android CDD §5.4 AUDIO_SOURCE_UNPROCESSED leaves high headroom (~118–130 dB SPL @ 0 dBFS)
        const val UNPROCESSED_FULL_SCALE_SPL = 118.0
        const val MIN_DISPLAY_DB = 20.0f
        const val MAX_DISPLAY_DB = 115.0f

        fun fullScaleSplFromSensitivity(sensitivityDbfsAt94: Float): Double? {
            if (!sensitivityDbfsAt94.isFinite() || sensitivityDbfsAt94 !in -55f..-15f) return null
            return (94.0 - sensitivityDbfsAt94.toDouble()).coerceIn(106.0, 134.0)
        }

        fun rmsToSplDb(
            rmsNormalized: Double,
            referenceSplAtFullScale: Double = DEFAULT_FULL_SCALE_SPL
        ): Float {
            if (rmsNormalized <= 1e-6) return MIN_DISPLAY_DB
            val dbfs = 20.0 * log10(rmsNormalized)
            return (referenceSplAtFullScale + dbfs).toFloat().coerceIn(MIN_DISPLAY_DB, MAX_DISPLAY_DB)
        }

        fun acousticLandmark(dbA: Float): String = when {
            dbA < 36f -> "QUIET ROOM"
            dbA < 52f -> "STUDIO / CALM"
            dbA < 68f -> "CONVERSATION"
            dbA < 80f -> "URBAN TRAFFIC"
            else -> "HIGH EXPOSURE"
        }
    }
}
