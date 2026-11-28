package com.messwerk.app.sensor

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlin.math.tan

enum class LevelModePreference(val shortLabel: String) {
    AUTO("AUTO"),
    FLAT_2D("2D"),
    EDGE_1D("1D");

    fun next(): LevelModePreference = when (this) {
        AUTO -> FLAT_2D
        FLAT_2D -> EDGE_1D
        EDGE_1D -> AUTO
    }
}

enum class ActiveLevelGeometry {
    FLAT_2D,
    EDGE_1D
}

enum class LevelSnapTarget(val label: String) {
    LEVEL_0("0.0° LEVEL"),
    HORIZON_0("0.0° HORIZON"),
    MITER_45("45.0° MITER"),
    PLUMB_90("90.0° PLUMB")
}

data class RawLevelSample(
    val rollDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val edgeAngleDeg: Float = 0f,
    val isFlatPosture: Boolean = true,
    val sensorSource: String = "FUSION"
)

object LevelMath {
    private const val FLAT_ENTER_Z = 0.62f
    private const val FLAT_EXIT_Z = 0.46f
    private const val RAD_TO_DEG = (180.0 / Math.PI)

    /**
     * Converts a device-frame Up vector (ux, uy, uz) into:
     * - rollDeg: X-axis tilt (-90..+90), positive when right edge is raised
     * - pitchDeg: Y-axis tilt (-90..+90), positive when top edge is raised
     * - edgeAngleDeg: in-plane inclination (-180..+180), 0 when upright portrait, ±90 when on side edge
     */
    fun fromUpVector(
        ux: Float,
        uy: Float,
        uz: Float,
        wasFlat: Boolean,
        sensorSource: String = "FUSION"
    ): RawLevelSample {
        val dx = ux.toDouble()
        val dy = uy.toDouble()
        val dz = uz.toDouble()
        val mag = sqrt(dx * dx + dy * dy + dz * dz)
        if (mag < 1e-4) {
            return RawLevelSample(sensorSource = sensorSource)
        }
        val nx = dx / mag
        val ny = dy / mag
        val nz = dz / mag

        val rollDeg = (atan2(nx, sqrt(ny * ny + nz * nz)) * RAD_TO_DEG).toFloat().coerceIn(-90f, 90f)
        val pitchDeg = (atan2(ny, sqrt(nx * nx + nz * nz)) * RAD_TO_DEG).toFloat().coerceIn(-90f, 90f)
        val edgeDeg = (atan2(nx, ny) * RAD_TO_DEG).toFloat()

        val absZ = abs(nz.toFloat())
        val isFlat = if (wasFlat) absZ >= FLAT_EXIT_Z else absZ >= FLAT_ENTER_Z

        return RawLevelSample(
            rollDeg = rollDeg,
            pitchDeg = pitchDeg,
            edgeAngleDeg = edgeDeg,
            isFlatPosture = isFlat,
            sensorSource = sensorSource
        )
    }

    /**
     * Normalizes an arbitrary edge angle (-180..180) to [-90, +90] inclination
     * relative to horizontal (0°) and plumb vertical (±90°).
     */
    fun normalizeInclination(angleDeg: Float): Float {
        var a = angleDeg % 360f
        if (a > 180f) a -= 360f
        if (a < -180f) a += 360f
        if (a > 90f) a -= 180f
        if (a < -90f) a += 180f
        return a
    }

    /**
     * Architectural grade/slope percentage for angles up to 85°.
     */
    fun slopePercent(angleDeg: Float): Float {
        val clamped = abs(angleDeg).coerceAtMost(85f)
        return (tan(Math.toRadians(clamped.toDouble())) * 100.0).toFloat()
    }
}

/**
 * Hysteresis + monotonic-clock cooldown evaluator for 0° / 45° / 90° alignment locks.
 * Prevents haptic buzzing when hovering right at the threshold boundary.
 */
class LevelSnapEvaluator(
    private val enterThresholdDeg: Float = 0.55f,
    private val exitThresholdDeg: Float = 1.15f,
    private val hapticCooldownMs: Long = 180L
) {
    data class SnapResult(
        val activeTarget: LevelSnapTarget?,
        val triggerHaptic: Boolean
    )

    private var lockedTarget: LevelSnapTarget? = null
    private var lastHapticTimeMs: Long = -10_000L

    fun evaluate(
        geometry: ActiveLevelGeometry,
        rollDeg: Float,
        pitchDeg: Float,
        edgeInclinationDeg: Float,
        elapsedRealtimeMs: Long
    ): SnapResult {
        val prev = lockedTarget
        val candidate = when (geometry) {
            ActiveLevelGeometry.FLAT_2D -> evaluateFlat(rollDeg, pitchDeg, prev)
            ActiveLevelGeometry.EDGE_1D -> evaluateEdge(edgeInclinationDeg, prev)
        }

        val enteredNewLock = candidate != null && candidate != prev
        val shouldVibrate = enteredNewLock && (elapsedRealtimeMs - lastHapticTimeMs >= hapticCooldownMs)
        if (shouldVibrate) {
            lastHapticTimeMs = elapsedRealtimeMs
        }
        lockedTarget = candidate
        return SnapResult(activeTarget = candidate, triggerHaptic = shouldVibrate)
    }

    fun reset() {
        lockedTarget = null
    }

    private fun evaluateFlat(
        rollDeg: Float,
        pitchDeg: Float,
        prev: LevelSnapTarget?
    ): LevelSnapTarget? {
        val zeroTol = if (prev == LevelSnapTarget.LEVEL_0) exitThresholdDeg else enterThresholdDeg
        if (abs(rollDeg) <= zeroTol && abs(pitchDeg) <= zeroTol) {
            return LevelSnapTarget.LEVEL_0
        }
        val miterTol = if (prev == LevelSnapTarget.MITER_45) exitThresholdDeg else enterThresholdDeg
        val rollNear45 = abs(abs(rollDeg) - 45f) <= miterTol && abs(pitchDeg) <= 3.0f
        val pitchNear45 = abs(abs(pitchDeg) - 45f) <= miterTol && abs(rollDeg) <= 3.0f
        if (rollNear45 || pitchNear45) {
            return LevelSnapTarget.MITER_45
        }
        return null
    }

    private fun evaluateEdge(
        edgeInclinationDeg: Float,
        prev: LevelSnapTarget?
    ): LevelSnapTarget? {
        val a = abs(edgeInclinationDeg)
        val zeroTol = if (prev == LevelSnapTarget.HORIZON_0) exitThresholdDeg else enterThresholdDeg
        if (a <= zeroTol) return LevelSnapTarget.HORIZON_0

        val miterTol = if (prev == LevelSnapTarget.MITER_45) exitThresholdDeg else enterThresholdDeg
        if (abs(a - 45f) <= miterTol) return LevelSnapTarget.MITER_45

        val plumbTol = if (prev == LevelSnapTarget.PLUMB_90) exitThresholdDeg else enterThresholdDeg
        if (abs(a - 90f) <= plumbTol) return LevelSnapTarget.PLUMB_90

        return null
    }
}
