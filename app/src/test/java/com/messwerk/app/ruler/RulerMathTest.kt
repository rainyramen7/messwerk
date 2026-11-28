package com.messwerk.app.ruler

import org.junit.Assert.assertEquals
import org.junit.Test

class RulerMathTest {

    @Test
    fun dpiConversionProducesExactPhysicalMillimeters() {
        val pxPerMm = RulerMath.pxPerMm(ydpi = 254f, calibrationFactor = 1.0f)
        assertEquals(10f, pxPerMm, 0.001f)
        assertEquals(856f, RulerMath.mmToPx(RulerMath.ISO_ID1_CARD_LENGTH_MM, pxPerMm), 0.01f)
        assertEquals(1.0f, RulerMath.mmToInches(25.4f), 0.001f)
    }

    @Test
    fun calibrationFactorClampsSafelyAndComputesSpan() {
        val clampedLow = RulerMath.pxPerMm(ydpi = 254f, calibrationFactor = 0.2f)
        val clampedHigh = RulerMath.pxPerMm(ydpi = 254f, calibrationFactor = 2.5f)
        assertEquals(7f, clampedLow, 0.01f)
        assertEquals(13f, clampedHigh, 0.01f)
        assertEquals(38.5f, RulerMath.spanMm(54.5f, 16.0f), 0.001f)
    }
}
