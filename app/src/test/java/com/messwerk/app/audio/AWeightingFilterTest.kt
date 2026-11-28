package com.messwerk.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin

class AWeightingFilterTest {

    private fun measureToneGainDb(freqHz: Double, sampleRate: Int = 44_100): Double {
        val filter = AWeightingFilter(sampleRate)
        val totalSamples = sampleRate
        val settle = sampleRate / 4
        var inSq = 0.0
        var outSq = 0.0
        for (n in 0 until totalSamples) {
            val x = sin(2.0 * PI * freqHz * n / sampleRate)
            val y = filter.processSample(x)
            if (n >= settle) {
                inSq += x * x
                outSq += y * y
            }
        }
        return 10.0 * log10(outSq / inSq)
    }

    @Test
    fun aWeightingMatchesIec61672CurveAt44kAnd48k() {
        // IEC 61672-1 targets: 1000 Hz = 0.0 dB, 100 Hz = -19.1 dB, 2500 Hz = +1.3 dB, 8000 Hz = -1.1 dB
        for (rate in intArrayOf(44_100, 48_000)) {
            assertEquals(0.0, measureToneGainDb(1000.0, rate), 0.25)
            assertEquals(-19.1, measureToneGainDb(100.0, rate), 0.6)
            assertEquals(1.3, measureToneGainDb(2500.0, rate), 0.6)
            assertEquals(-1.1, measureToneGainDb(8000.0, rate), 1.0)
        }
    }

    @Test
    fun sensitivityToFullScaleSplValidatesBounds() {
        assertEquals(130.0, AWeightingFilter.fullScaleSplFromSensitivity(-36.0f)!!, 0.01)
        assertEquals(null, AWeightingFilter.fullScaleSplFromSensitivity(-Float.MAX_VALUE))
        assertEquals(null, AWeightingFilter.fullScaleSplFromSensitivity(0f))
    }

    @Test
    fun rmsToSplDbClampsCleanlyAndMapsLandmarks() {
        val silence = AWeightingFilter.rmsToSplDb(0.0)
        assertEquals(AWeightingFilter.MIN_DISPLAY_DB, silence, 0.01f)
        assertEquals("QUIET ROOM", AWeightingFilter.acousticLandmark(30f))
        assertEquals("STUDIO / CALM", AWeightingFilter.acousticLandmark(46f))
        assertEquals("HIGH EXPOSURE", AWeightingFilter.acousticLandmark(86f))

        val louder = AWeightingFilter.rmsToSplDb(0.1)
        val quieter = AWeightingFilter.rmsToSplDb(0.01)
        assertTrue(louder - quieter in 19.5f..20.5f)
    }
}
