package com.messwerk.app.ruler

import kotlin.math.abs

object RulerMath {
    const val MM_PER_INCH = 25.4f
    const val ISO_ID1_CARD_LENGTH_MM = 85.60f
    const val ISO_ID1_CARD_WIDTH_MM = 53.98f
    const val MIN_CAL_FACTOR = 0.70f
    const val MAX_CAL_FACTOR = 1.30f

    /**
     * Pixels per millimeter from display YDPI and user calibration multiplier.
     */
    fun pxPerMm(ydpi: Float, calibrationFactor: Float): Float {
        val safeDpi = if (ydpi > 40f && ydpi.isFinite()) ydpi else 400f
        val safeFactor = calibrationFactor.coerceIn(MIN_CAL_FACTOR, MAX_CAL_FACTOR)
        return (safeDpi / MM_PER_INCH) * safeFactor
    }

    fun mmToPx(mm: Float, pxPerMm: Float): Float = mm * pxPerMm

    fun pxToMm(px: Float, pxPerMm: Float): Float =
        if (pxPerMm > 0.001f) px / pxPerMm else 0f

    fun mmToInches(mm: Float): Float = mm / MM_PER_INCH

    fun spanMm(jawAMm: Float, jawBMm: Float): Float = abs(jawBMm - jawAMm)
}
