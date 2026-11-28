package com.messwerk.app.ui.level

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.messwerk.app.sensor.ActiveLevelGeometry
import com.messwerk.app.sensor.HapticController
import com.messwerk.app.sensor.LevelMath
import com.messwerk.app.sensor.LevelModePreference
import com.messwerk.app.sensor.LevelSensorManager
import com.messwerk.app.sensor.LevelSnapEvaluator
import com.messwerk.app.sensor.LevelSnapTarget
import com.messwerk.app.sensor.RawLevelSample
import com.messwerk.app.ui.components.BraunHardwareKey
import com.messwerk.app.ui.components.BraunLcdReadout
import com.messwerk.app.ui.components.InstrumentStatusState
import com.messwerk.app.ui.theme.LocalMesswerkColors
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private val DIAL_RING_FACTORS = floatArrayOf(0.84f, 0.54f, 0.25f)

@Composable
fun LevelScreen(
    haptic: HapticController,
    statusState: InstrumentStatusState,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val sensorManager = remember { LevelSensorManager(context) }

    var modePref by rememberSaveable { mutableStateOf(LevelModePreference.AUTO) }
    var isHold by rememberSaveable { mutableStateOf(false) }
    var heldRoll by rememberSaveable { mutableFloatStateOf(0f) }
    var heldPitch by rememberSaveable { mutableFloatStateOf(0f) }
    var heldEdge by rememberSaveable { mutableFloatStateOf(0f) }
    var heldFlat by rememberSaveable { mutableStateOf(true) }

    var zeroRoll by rememberSaveable { mutableFloatStateOf(0f) }
    var zeroPitch by rememberSaveable { mutableFloatStateOf(0f) }
    var zeroEdge by rememberSaveable { mutableFloatStateOf(0f) }
    var isTared by rememberSaveable { mutableStateOf(false) }

    // Lifecycle-safe single registration; also powers down gyro/sensor while in HOLD!
    LifecycleResumeEffect(isHold) {
        if (!isHold) {
            sensorManager.start()
        } else {
            sensorManager.stop()
        }
        onPauseOrDispose {
            sensorManager.stop()
        }
    }

    DisposableEffect(sensorManager) {
        onDispose { sensorManager.release() }
    }

    val rawSampleState: State<RawLevelSample> = sensorManager.sample.collectAsStateWithLifecycle()

    val snapEvaluator = remember { LevelSnapEvaluator() }
    var activeSnap by remember { mutableStateOf<LevelSnapTarget?>(null) }
    var pulseEventId by remember { mutableIntStateOf(0) }
    val snapPulse = remember { Animatable(0f) }

    // Single long-lived collector evaluates alignment locks without 50 Hz coroutine cancellation
    LaunchedEffect(sensorManager) {
        sensorManager.sample.collect { s ->
            if (isHold) return@collect
            val geom = when (modePref) {
                LevelModePreference.AUTO ->
                    if (s.isFlatPosture) ActiveLevelGeometry.FLAT_2D else ActiveLevelGeometry.EDGE_1D
                LevelModePreference.FLAT_2D -> ActiveLevelGeometry.FLAT_2D
                LevelModePreference.EDGE_1D -> ActiveLevelGeometry.EDGE_1D
            }
            val roll = (s.rollDeg - zeroRoll).coerceIn(-90f, 90f)
            val pitch = (s.pitchDeg - zeroPitch).coerceIn(-90f, 90f)
            val edge = LevelMath.normalizeInclination(s.edgeAngleDeg - zeroEdge)

            val result = snapEvaluator.evaluate(
                geometry = geom,
                rollDeg = roll,
                pitchDeg = pitch,
                edgeInclinationDeg = edge,
                elapsedRealtimeMs = SystemClock.elapsedRealtime()
            )
            if (activeSnap != result.activeTarget) {
                activeSnap = result.activeTarget
            }
            if (result.triggerHaptic) {
                haptic.alignmentLockClick()
                pulseEventId++
            }
        }
    }

    // Independent pulse animation coroutine — never cancelled by incoming 50 Hz sensor ticks!
    LaunchedEffect(pulseEventId) {
        if (pulseEventId > 0) {
            snapPulse.snapTo(1f)
            snapPulse.animateTo(0f, animationSpec = tween(durationMillis = 360))
        }
    }

    val geometry by remember {
        derivedStateOf {
            when (modePref) {
                LevelModePreference.AUTO -> {
                    val flat = if (isHold) heldFlat else rawSampleState.value.isFlatPosture
                    if (flat) ActiveLevelGeometry.FLAT_2D else ActiveLevelGeometry.EDGE_1D
                }
                LevelModePreference.FLAT_2D -> ActiveLevelGeometry.FLAT_2D
                LevelModePreference.EDGE_1D -> ActiveLevelGeometry.EDGE_1D
            }
        }
    }

    val sensorSource by remember {
        derivedStateOf { rawSampleState.value.sensorSource }
    }

    // Quantized 0.1° text readouts — LCD wells only recompose when visible digit changes
    val rollText by remember {
        derivedStateOf {
            val raw = if (isHold) heldRoll else rawSampleState.value.rollDeg
            val deg = (raw - zeroRoll).coerceIn(-90f, 90f)
            formatSignedDeg((deg * 10f).roundToInt() / 10f)
        }
    }
    val pitchText by remember {
        derivedStateOf {
            val raw = if (isHold) heldPitch else rawSampleState.value.pitchDeg
            val deg = (raw - zeroPitch).coerceIn(-90f, 90f)
            formatSignedDeg((deg * 10f).roundToInt() / 10f)
        }
    }
    val edgeInclinationText by remember {
        derivedStateOf {
            val raw = if (isHold) heldEdge else rawSampleState.value.edgeAngleDeg
            val deg = LevelMath.normalizeInclination(raw - zeroEdge)
            formatSignedDeg((deg * 10f).roundToInt() / 10f)
        }
    }
    val gradeText by remember {
        derivedStateOf {
            val raw = if (isHold) heldEdge else rawSampleState.value.edgeAngleDeg
            val deg = LevelMath.normalizeInclination(raw - zeroEdge)
            val pct = (LevelMath.slopePercent(deg) * 10f).roundToInt() / 10f
            String.format(Locale.US, "%.1f%%", pct)
        }
    }

    val c = LocalMesswerkColors.current
    LaunchedEffect(activeSnap, isHold, isTared, c) {
        when {
            isHold -> statusState.update(c.signalOrange, "HOLD", keepScreenOn = false)
            activeSnap != null -> statusState.update(c.signalOrange, "LOCK", keepScreenOn = true)
            isTared -> statusState.update(c.ochreAmber, "TARE", keepScreenOn = true)
            else -> statusState.update(c.sageOlive, "LIVE", keepScreenOn = true)
        }
    }

    LevelScreenContent(
        geometry = geometry,
        modePref = modePref,
        sensorSource = sensorSource,
        rollProvider = {
            val raw = if (isHold) heldRoll else rawSampleState.value.rollDeg
            (raw - zeroRoll).coerceIn(-90f, 90f)
        },
        pitchProvider = {
            val raw = if (isHold) heldPitch else rawSampleState.value.pitchDeg
            (raw - zeroPitch).coerceIn(-90f, 90f)
        },
        edgeAngleProvider = {
            val raw = if (isHold) heldEdge else rawSampleState.value.edgeAngleDeg
            raw - zeroEdge
        },
        snapPulseProvider = { snapPulse.value },
        rollText = rollText,
        pitchText = pitchText,
        edgeInclinationText = edgeInclinationText,
        gradeText = gradeText,
        activeSnap = activeSnap,
        isTared = isTared,
        isHold = isHold,
        onToggleZero = {
            haptic.subtleTick()
            if (isTared) {
                zeroRoll = 0f
                zeroPitch = 0f
                zeroEdge = 0f
                isTared = false
            } else {
                val cur = rawSampleState.value
                zeroRoll = if (isHold) heldRoll else cur.rollDeg
                zeroPitch = if (isHold) heldPitch else cur.pitchDeg
                zeroEdge = if (isHold) heldEdge else cur.edgeAngleDeg
                isTared = true
            }
            snapEvaluator.reset()
            activeSnap = null
        },
        onToggleHold = {
            haptic.subtleTick()
            if (!isHold) {
                val cur = rawSampleState.value
                heldRoll = cur.rollDeg
                heldPitch = cur.pitchDeg
                heldEdge = cur.edgeAngleDeg
                heldFlat = cur.isFlatPosture
                isHold = true
            } else {
                isHold = false
            }
        },
        onCycleMode = {
            haptic.subtleTick()
            modePref = modePref.next()
            snapEvaluator.reset()
            activeSnap = null
        },
        modifier = modifier
    )
}

@Composable
fun LevelScreenContent(
    geometry: ActiveLevelGeometry,
    modePref: LevelModePreference,
    sensorSource: String,
    rollProvider: () -> Float,
    pitchProvider: () -> Float,
    edgeAngleProvider: () -> Float,
    snapPulseProvider: () -> Float,
    rollText: String,
    pitchText: String,
    edgeInclinationText: String,
    gradeText: String,
    activeSnap: LevelSnapTarget?,
    isTared: Boolean,
    isHold: Boolean,
    onToggleZero: () -> Unit,
    onToggleHold: () -> Unit,
    onCycleMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalMesswerkColors.current
    val isLocked = activeSnap != null

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.chassis)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Instrument sub-header strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (geometry == ActiveLevelGeometry.FLAT_2D) {
                    "2-AXIS SPIRIT · $sensorSource"
                } else {
                    "EDGE CLINOMETER · $sensorSource"
                },
                color = c.inkMuted,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                letterSpacing = 1.sp
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isLocked) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(c.signalOrange)
                    )
                }
                Text(
                    text = activeSnap?.label ?: "0° · 45° · 90°",
                    color = if (isLocked) c.signalOrange else c.inkMuted,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    letterSpacing = 0.8.sp
                )
            }
        }

        // Center Machined Recessed Spirit Dial (draw-phase reads only, cached static geometry)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            BraunSpiritDial(
                geometry = geometry,
                rollProvider = rollProvider,
                pitchProvider = pitchProvider,
                edgeAngleProvider = edgeAngleProvider,
                snapPulseProvider = snapPulseProvider,
                isLocked = isLocked,
                modifier = Modifier
                    .fillMaxWidth(0.90f)
                    .aspectRatio(1f)
            )
        }

        // Recessed Tabular Readout Wells + ET 66 Hardware Keys
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (geometry == ActiveLevelGeometry.FLAT_2D) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BraunLcdReadout(
                        label = "X · ROLL",
                        value = rollText,
                        valueColor = if (isLocked) c.signalOrange else c.ink,
                        borderColor = if (isLocked) c.signalOrange.copy(alpha = 0.6f) else null,
                        modifier = Modifier.weight(1f)
                    )
                    BraunLcdReadout(
                        label = "Y · PITCH",
                        value = pitchText,
                        valueColor = if (isLocked) c.signalOrange else c.ink,
                        borderColor = if (isLocked) c.signalOrange.copy(alpha = 0.6f) else null,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BraunLcdReadout(
                        label = "INCLINATION",
                        value = edgeInclinationText,
                        valueColor = if (isLocked) c.signalOrange else c.ink,
                        borderColor = if (isLocked) c.signalOrange.copy(alpha = 0.6f) else null,
                        modifier = Modifier.weight(1.25f)
                    )
                    BraunLcdReadout(
                        label = "GRADE",
                        value = gradeText,
                        valueColor = c.ink,
                        modifier = Modifier.weight(0.95f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BraunHardwareKey(
                    label = if (isTared) "ZERO *" else "ZERO",
                    active = isTared,
                    ledColor = c.ochreAmber,
                    onClick = onToggleZero,
                    modifier = Modifier.weight(1f)
                )
                BraunHardwareKey(
                    label = if (isHold) "FROZEN" else "HOLD",
                    active = isHold,
                    ledColor = c.signalOrange,
                    darkKey = true,
                    onClick = onToggleHold,
                    modifier = Modifier.weight(1f)
                )
                BraunHardwareKey(
                    label = modePref.shortLabel,
                    active = true,
                    ledColor = c.sageOlive,
                    onClick = onCycleMode,
                    modifier = Modifier.weight(0.9f)
                )
            }
        }
    }
}

private class CachedVernierTick(
    val start: Offset,
    val end: Offset,
    val is45: Boolean,
    val strokeWidth: Float
)

@Composable
private fun BraunSpiritDial(
    geometry: ActiveLevelGeometry,
    rollProvider: () -> Float,
    pitchProvider: () -> Float,
    edgeAngleProvider: () -> Float,
    snapPulseProvider: () -> Float,
    isLocked: Boolean,
    modifier: Modifier = Modifier
) {
    val c = LocalMesswerkColors.current

    Box(
        modifier = modifier.drawWithCache {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val center = Offset(cx, cy)
            val outerR = min(size.width, size.height) / 2f - 4.dp.toPx()
            val dialR = outerR - 14.dp.toPx()

            val px1 = 1.dp.toPx()
            val hairlineStroke = Stroke(width = px1)
            val outerWellStroke = Stroke(width = 1.2.dp.toPx())
            val bevelStroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
            val targetRingStroke = Stroke(width = 1.3.dp.toPx())
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
            val dashedRingStroke = Stroke(width = px1, pathEffect = dashEffect)
            val puckBorderStroke = Stroke(width = 1.8.dp.toPx())
            val pulseStroke = Stroke(width = 2.dp.toPx())

            val bevelTopLeft = Offset(cx - outerR + px1, cy - outerR + px1)
            val bevelSize = Size((outerR - px1) * 2f, (outerR - px1) * 2f)

            // Precompute all 72 vernier tick coordinates once per size change (zero trig at 50 Hz!)
            val ticks = Array(72) { idx ->
                val deg = idx * 5
                val rad = deg * PI / 180.0
                val is90 = deg % 90 == 0
                val is45 = deg % 45 == 0
                val is15 = deg % 15 == 0
                val tickLen = when {
                    is90 -> 11.dp.toPx()
                    is45 -> 8.dp.toPx()
                    is15 -> 5.5.dp.toPx()
                    else -> 3.dp.toPx()
                }
                val cosA = cos(rad).toFloat()
                val sinA = sin(rad).toFloat()
                CachedVernierTick(
                    start = Offset(cx + cosA * (dialR - tickLen), cy + sinA * (dialR - tickLen)),
                    end = Offset(cx + cosA * dialR, cy + sinA * dialR),
                    is45 = is45,
                    strokeWidth = when {
                        is90 -> 1.8.dp.toPx()
                        is45 -> 1.3.dp.toPx()
                        else -> 0.9.dp.toPx()
                    }
                )
            }

            val crossPad = 12.dp.toPx()
            val puckRadius = 17.dp.toPx()
            val jewelRadius = 3.8.dp.toPx()
            val pivotRadius = 9.dp.toPx()
            val pivotJewelRadius = 2.6.dp.toPx()
            val maxTravel = dialR * 0.84f - 18.dp.toPx()
            val pulseBaseR = 22.dp.toPx()

            onDrawBehind {
                // Outer machined recessed circular well
                drawCircle(color = c.wellSurface, radius = outerR, center = center)
                drawCircle(color = c.hairline, radius = outerR, center = center, style = outerWellStroke)
                drawArc(
                    color = c.wellInnerShadow,
                    startAngle = 200f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = bevelTopLeft,
                    size = bevelSize,
                    style = bevelStroke
                )

                // Etched vernier perimeter ring
                for (tick in ticks) {
                    val tickColor = when {
                        tick.is45 && isLocked -> c.signalOrange
                        tick.is45 -> c.ink
                        else -> c.inkSubtle
                    }
                    drawLine(tickColor, tick.start, tick.end, strokeWidth = tick.strokeWidth, cap = StrokeCap.Butt)
                }

                // Expanding Braun Signal Orange lock pulse ring
                val pulse = snapPulseProvider()
                if (pulse > 0.01f) {
                    val pulseRadius = pulseBaseR + (1f - pulse) * (dialR * 0.65f)
                    drawCircle(
                        color = c.signalOrange.copy(alpha = pulse * 0.7f),
                        radius = pulseRadius,
                        center = center,
                        style = pulseStroke
                    )
                }

                if (geometry == ActiveLevelGeometry.FLAT_2D) {
                    // Concentric drafting target circles
                    for (idx in DIAL_RING_FACTORS.indices) {
                        val isCenterTarget = idx == 2
                        drawCircle(
                            color = when {
                                isCenterTarget && isLocked -> c.signalOrange
                                isCenterTarget -> c.ink
                                else -> c.hairline
                            },
                            radius = dialR * DIAL_RING_FACTORS[idx],
                            center = center,
                            style = when (idx) {
                                1 -> dashedRingStroke
                                2 -> targetRingStroke
                                else -> hairlineStroke
                            }
                        )
                    }

                    // Crosshairs
                    drawLine(c.hairline, Offset(cx - dialR + crossPad, cy), Offset(cx + dialR - crossPad, cy), strokeWidth = px1)
                    drawLine(c.hairline, Offset(cx, cy - dialR + crossPad), Offset(cx, cy + dialR - crossPad), strokeWidth = px1)

                    // Moving bubble puck (read in draw phase — zero recompositions!)
                    val rollDeg = rollProvider()
                    val pitchDeg = pitchProvider()
                    val bx = cx + (rollDeg / 45f).coerceIn(-1f, 1f) * maxTravel
                    val by = cy - (pitchDeg / 45f).coerceIn(-1f, 1f) * maxTravel
                    val bubbleCenter = Offset(bx, by)

                    if (!isLocked) {
                        drawLine(c.inkSubtle, center, bubbleCenter, strokeWidth = px1)
                    }

                    drawCircle(
                        color = if (isLocked) c.signalOrange else c.chassis,
                        radius = puckRadius,
                        center = bubbleCenter
                    )
                    drawCircle(
                        color = if (isLocked) c.signalOrange else c.ink,
                        radius = puckRadius,
                        center = bubbleCenter,
                        style = puckBorderStroke
                    )
                    drawCircle(
                        color = if (isLocked) Color.White else c.signalOrange,
                        radius = jewelRadius,
                        center = bubbleCenter
                    )
                } else {
                    // 1-Axis Edge Clinometer Horizon Bar
                    val ringR = dialR * 0.84f
                    drawCircle(color = c.hairline, radius = ringR, center = center, style = hairlineStroke)
                    drawLine(c.gridMajor, Offset(cx - ringR, cy), Offset(cx + ringR, cy), strokeWidth = 0.9.dp.toPx())
                    drawLine(c.gridMajor, Offset(cx, cy - ringR), Offset(cx, cy + ringR), strokeWidth = 0.9.dp.toPx())

                    rotate(degrees = edgeAngleProvider(), pivot = center) {
                        drawLine(
                            color = if (isLocked) c.signalOrange else c.ink,
                            start = Offset(cx - dialR * 0.86f, cy),
                            end = Offset(cx + dialR * 0.86f, cy),
                            strokeWidth = if (isLocked) 2.4.dp.toPx() else 2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = c.inkSubtle,
                            start = Offset(cx, cy - dialR * 0.56f),
                            end = Offset(cx, cy + dialR * 0.56f),
                            strokeWidth = 1.1.dp.toPx(),
                            pathEffect = dashEffect
                        )
                        drawCircle(color = if (isLocked) c.signalOrange else c.chassis, radius = pivotRadius, center = center)
                        drawCircle(color = if (isLocked) c.signalOrange else c.ink, radius = pivotRadius, center = center, style = puckBorderStroke)
                        drawCircle(color = if (isLocked) Color.White else c.signalOrange, radius = pivotJewelRadius, center = center)
                    }
                }
            }
        }
    )
}

fun formatSignedDeg(deg: Float): String {
    val clean = if (abs(deg) < 0.05f) 0f else deg
    val sign = if (clean > 0f) "+" else if (clean < 0f) "-" else " "
    return String.format(Locale.US, "%s%.1f°", sign, abs(clean))
}
