package com.messwerk.app.sensor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class LevelMathTest {

    @Test
    fun flatLevelDeviceProducesZeroRollAndPitch() {
        val sample = LevelMath.fromUpVector(0f, 0f, 9.81f, wasFlat = true)
        assertEquals(0f, sample.rollDeg, 0.01f)
        assertEquals(0f, sample.pitchDeg, 0.01f)
        assertTrue(sample.isFlatPosture)
    }

    @Test
    fun uprightPortraitDeviceTransitionsToEdgePosture() {
        val sample = LevelMath.fromUpVector(0f, 1f, 0f, wasFlat = true)
        assertFalse(sample.isFlatPosture)
        assertEquals(0f, LevelMath.normalizeInclination(sample.edgeAngleDeg), 0.01f)
    }

    @Test
    fun uprightSideEdgeComputes90DegreesPlumb() {
        val sample = LevelMath.fromUpVector(9.81f, 0f, 0f, wasFlat = false)
        assertFalse(sample.isFlatPosture)
        assertEquals(90f, LevelMath.normalizeInclination(sample.edgeAngleDeg), 0.05f)
    }

    @Test
    fun miter45UprightTiltComputesExact45Degrees() {
        val s = (1.0 / sqrt(2.0)).toFloat()
        val sample = LevelMath.fromUpVector(s, s, 0f, wasFlat = false)
        assertFalse(sample.isFlatPosture)
        assertEquals(45f, LevelMath.normalizeInclination(sample.edgeAngleDeg), 0.1f)
        assertEquals(100f, LevelMath.slopePercent(45f), 0.2f)
    }

    @Test
    fun snapEvaluatorFiresOnceWithHysteresisAndCooldown() {
        val evaluator = LevelSnapEvaluator(
            enterThresholdDeg = 0.55f,
            exitThresholdDeg = 1.15f,
            hapticCooldownMs = 180L
        )

        val r0 = evaluator.evaluate(ActiveLevelGeometry.FLAT_2D, 3.0f, 0.0f, 0f, elapsedRealtimeMs = 1000L)
        assertNull(r0.activeTarget)
        assertFalse(r0.triggerHaptic)

        val r1 = evaluator.evaluate(ActiveLevelGeometry.FLAT_2D, 0.2f, -0.3f, 0f, elapsedRealtimeMs = 1050L)
        assertEquals(LevelSnapTarget.LEVEL_0, r1.activeTarget)
        assertTrue(r1.triggerHaptic)

        val r2 = evaluator.evaluate(ActiveLevelGeometry.FLAT_2D, 0.9f, 0.0f, 0f, elapsedRealtimeMs = 1300L)
        assertEquals(LevelSnapTarget.LEVEL_0, r2.activeTarget)
        assertFalse(r2.triggerHaptic)

        val r3 = evaluator.evaluate(ActiveLevelGeometry.FLAT_2D, 1.5f, 0.0f, 0f, elapsedRealtimeMs = 1400L)
        assertNull(r3.activeTarget)
        assertFalse(r3.triggerHaptic)
    }

    @Test
    fun edgeClinometerLocksAt0And45And90() {
        val evaluator = LevelSnapEvaluator()

        val r0 = evaluator.evaluate(ActiveLevelGeometry.EDGE_1D, 0f, 0f, 0.1f, elapsedRealtimeMs = 1000L)
        assertEquals(LevelSnapTarget.HORIZON_0, r0.activeTarget)
        assertTrue(r0.triggerHaptic)

        val r45 = evaluator.evaluate(ActiveLevelGeometry.EDGE_1D, 0f, 0f, 45.2f, elapsedRealtimeMs = 1500L)
        assertEquals(LevelSnapTarget.MITER_45, r45.activeTarget)
        assertTrue(r45.triggerHaptic)

        val r90 = evaluator.evaluate(ActiveLevelGeometry.EDGE_1D, 0f, 0f, -89.8f, elapsedRealtimeMs = 2000L)
        assertEquals(LevelSnapTarget.PLUMB_90, r90.activeTarget)
        assertTrue(r90.triggerHaptic)
    }
}
