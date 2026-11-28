package com.messwerk.app.ui.ruler

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.messwerk.app.data.MesswerkPreferences
import com.messwerk.app.ruler.RulerMath
import com.messwerk.app.sensor.HapticController
import com.messwerk.app.ui.components.BraunHardwareKey
import com.messwerk.app.ui.components.InstrumentStatusState
import com.messwerk.app.ui.components.RecessedWell
import com.messwerk.app.ui.theme.LocalMesswerkColors
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val CM_LABELS = Array(41) { it.toString() }
private val INCH_LABELS = Array(17) { "${it}\"" }
private val StepBtnShape = RoundedCornerShape(4.dp)

@Composable
fun RulerScreen(
    prefs: MesswerkPreferences,
    haptic: HapticController,
    statusState: InstrumentStatusState,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val rawYdpi = remember { context.resources.displayMetrics.ydpi }

    var showInches by rememberSaveable { mutableStateOf(prefs.getRulerShowInches()) }
    var calFactor by rememberSaveable { mutableFloatStateOf(prefs.getRulerCalibrationFactor()) }
    var isCalibrating by rememberSaveable { mutableStateOf(false) }

    val jawAState = rememberSaveable { mutableFloatStateOf(15.0f) }
    val jawBState = rememberSaveable { mutableFloatStateOf(55.0f) }
    var lastDetentCm by remember { mutableIntStateOf(4) }

    val isCustomCal = abs(calFactor - 1.0f) > 0.002f
    val c = LocalMesswerkColors.current
    LaunchedEffect(isCalibrating, isCustomCal, c) {
        when {
            isCalibrating -> statusState.update(c.ochreAmber, "CAL", keepScreenOn = true)
            isCustomCal -> statusState.update(c.sageOlive, "1:1*", keepScreenOn = false)
            else -> statusState.update(c.sageOlive, "1:1", keepScreenOn = false)
        }
    }

    RulerScreenContent(
        rawYdpi = rawYdpi,
        calFactor = calFactor,
        showInches = showInches,
        isCalibrating = isCalibrating,
        jawAProvider = { jawAState.floatValue },
        jawBProvider = { jawBState.floatValue },
        onJawMove = { isTop, newMm ->
            if (isTop) jawAState.floatValue = newMm else jawBState.floatValue = newMm
            val cm = (RulerMath.spanMm(jawAState.floatValue, jawBState.floatValue) / 10f).roundToInt()
            if (cm != lastDetentCm) {
                lastDetentCm = cm
                haptic.subtleTick()
            }
        },
        onToggleInches = {
            haptic.subtleTick()
            showInches = !showInches
            prefs.setRulerShowInches(showInches)
        },
        onToggleCalibration = {
            haptic.subtleTick()
            if (isCalibrating) {
                prefs.setRulerCalibrationFactor(calFactor)
            }
            isCalibrating = !isCalibrating
        },
        onCalibrationDrag = { factor ->
            calFactor = factor.coerceIn(RulerMath.MIN_CAL_FACTOR, RulerMath.MAX_CAL_FACTOR)
        },
        onCalibrationCommit = {
            prefs.setRulerCalibrationFactor(calFactor)
        },
        onCalibrationStep = { delta ->
            haptic.subtleTick()
            val next = (calFactor + delta).coerceIn(RulerMath.MIN_CAL_FACTOR, RulerMath.MAX_CAL_FACTOR)
            calFactor = next
            prefs.setRulerCalibrationFactor(next)
        },
        onReset = {
            haptic.subtleTick()
            if (isCalibrating) {
                calFactor = 1.0f
                prefs.setRulerCalibrationFactor(1.0f)
            } else {
                jawAState.floatValue = 15.0f
                jawBState.floatValue = 55.0f
            }
        },
        modifier = modifier
    )
}

@Composable
fun RulerScreenContent(
    rawYdpi: Float,
    calFactor: Float,
    showInches: Boolean,
    isCalibrating: Boolean,
    jawAProvider: () -> Float,
    jawBProvider: () -> Float,
    onJawMove: (isJawA: Boolean, newMm: Float) -> Unit,
    onToggleInches: () -> Unit,
    onToggleCalibration: () -> Unit,
    onCalibrationDrag: (Float) -> Unit,
    onCalibrationCommit: () -> Unit,
    onCalibrationStep: (Float) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalMesswerkColors.current
    val density = LocalDensity.current
    val pxPerMm = RulerMath.pxPerMm(rawYdpi, calFactor)
    val topOriginPx = with(density) { 14.dp.toPx() }

    val latestJawA by rememberUpdatedState(jawAProvider)
    val latestJawB by rememberUpdatedState(jawBProvider)
    val latestOnJawMove by rememberUpdatedState(onJawMove)
    var activeJawIsA by remember { mutableStateOf<Boolean?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.chassis)
    ) {
        // Two-layer scale canvas: static scale layer (cached) + lightweight dynamic caliper layer
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            // Layer 1: Static 5mm grid + metric/imperial graduations (invalidates only on calFactor/showInches/theme)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val w = size.width
                        val h = size.height
                        val cmTickLen = 38.dp.toPx()
                        val halfTickLen = 24.dp.toPx()
                        val mmTickLen = 13.dp.toPx()
                        val inTickLen = 36.dp.toPx()
                        val inHalfLen = 24.dp.toPx()
                        val inQtrLen = 16.dp.toPx()
                        val in16Len = 10.dp.toPx()
                        val majorStrokeW = 1.5.dp.toPx()
                        val midStrokeW = 1.1.dp.toPx()
                        val fineStrokeW = 0.85.dp.toPx()
                        val labelOffsetX = 7.dp.toPx()
                        val unitOffsetX = 22.dp.toPx()

                        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            typeface = Typeface.MONOSPACE
                            textSize = 11.sp.toPx()
                            color = c.ink.toArgb()
                            isFakeBoldText = true
                        }
                        val rightLabelPaint = Paint(labelPaint).apply {
                            textAlign = Paint.Align.RIGHT
                        }
                        val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            typeface = Typeface.MONOSPACE
                            textSize = 9.sp.toPx()
                            color = c.inkMuted.toArgb()
                        }
                        val labelBaselineOffset = labelPaint.textSize * 0.35f

                        val gridStepPx = RulerMath.mmToPx(5f, pxPerMm)
                        val maxMm = floor((h - topOriginPx - 6f) / pxPerMm).toInt().coerceAtLeast(1)
                        val pxPerInch = pxPerMm * RulerMath.MM_PER_INCH
                        val maxSixteenths = if (showInches) {
                            floor(((h - topOriginPx - 6f) / pxPerInch) * 16f).toInt()
                        } else 0

                        onDrawBehind {
                            if (gridStepPx >= 6f) {
                                var gx = 0f
                                while (gx <= w) {
                                    drawLine(c.gridFine, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
                                    gx += gridStepPx
                                }
                                var gy = topOriginPx
                                while (gy <= h) {
                                    drawLine(c.gridFine, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
                                    gy += gridStepPx
                                }
                            }

                            // Left Edge Metric Scale
                            val nc = drawContext.canvas.nativeCanvas
                            for (mm in 0..maxMm) {
                                val y = topOriginPx + mm * pxPerMm
                                val isCm = mm % 10 == 0
                                val isHalf = mm % 5 == 0 && !isCm
                                val tickLen = when {
                                    isCm -> cmTickLen
                                    isHalf -> halfTickLen
                                    else -> mmTickLen
                                }
                                val strokeW = when {
                                    isCm -> majorStrokeW
                                    isHalf -> midStrokeW
                                    else -> fineStrokeW
                                }
                                drawLine(
                                    color = if (isCm || isHalf) c.ink else c.inkSubtle,
                                    start = Offset(0f, y),
                                    end = Offset(tickLen, y),
                                    strokeWidth = strokeW
                                )
                                if (isCm) {
                                    val cmVal = mm / 10
                                    val cmText = if (cmVal < CM_LABELS.size) CM_LABELS[cmVal] else cmVal.toString()
                                    val textY = y + labelBaselineOffset
                                    nc.drawText(cmText, tickLen + labelOffsetX, textY, labelPaint)
                                    if (cmVal == 0) {
                                        nc.drawText("cm", tickLen + unitOffsetX, textY, unitPaint)
                                    }
                                }
                            }

                            // Optional Right Edge Imperial Scale
                            if (showInches) {
                                for (s in 0..maxSixteenths) {
                                    val y = topOriginPx + (s / 16f) * pxPerInch
                                    val isInch = s % 16 == 0
                                    val isHalf = s % 8 == 0 && !isInch
                                    val isQuarter = s % 4 == 0 && !isHalf && !isInch
                                    val tickLen = when {
                                        isInch -> inTickLen
                                        isHalf -> inHalfLen
                                        isQuarter -> inQtrLen
                                        else -> in16Len
                                    }
                                    drawLine(
                                        color = if (isInch || isHalf) c.ink else c.inkSubtle,
                                        start = Offset(w, y),
                                        end = Offset(w - tickLen, y),
                                        strokeWidth = if (isInch) majorStrokeW else fineStrokeW
                                    )
                                    if (isInch) {
                                        val inchVal = s / 16
                                        val inchText = if (inchVal < INCH_LABELS.size) INCH_LABELS[inchVal] else "${inchVal}\""
                                        nc.drawText(inchText, w - tickLen - labelOffsetX, y + labelBaselineOffset, rightLabelPaint)
                                    }
                                }
                            }
                        }
                    }
            )

            // Layer 2: Dynamic caliper jaws OR calibration card overlay (zero per-frame Paint/Stroke allocations)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isCalibrating, pxPerMm) {
                        if (isCalibrating) return@pointerInput
                        detectDragGestures(
                            onDragStart = { offset ->
                                val yA = topOriginPx + RulerMath.mmToPx(latestJawA(), pxPerMm)
                                val yB = topOriginPx + RulerMath.mmToPx(latestJawB(), pxPerMm)
                                activeJawIsA = abs(offset.y - yA) <= abs(offset.y - yB)
                            },
                            onDragEnd = { activeJawIsA = null },
                            onDragCancel = { activeJawIsA = null },
                            onDrag = { change, _ ->
                                val targetA = activeJawIsA ?: return@detectDragGestures
                                change.consume()
                                val maxMm = RulerMath.pxToMm(
                                    (size.height - topOriginPx - 12f).coerceAtLeast(10f),
                                    pxPerMm
                                )
                                val newMm = RulerMath.pxToMm(change.position.y - topOriginPx, pxPerMm)
                                    .coerceIn(0f, maxMm)
                                latestOnJawMove(targetA, newMm)
                            }
                        )
                    }
                    .drawWithCache {
                        val w = size.width
                        val h = size.height

                        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
                        val calCardStroke = Stroke(width = 1.6.dp.toPx(), pathEffect = dashEffect)
                        val jawBorderStroke = Stroke(width = 1.1.dp.toPx())
                        val boxBorderStroke = Stroke(width = 1.2.dp.toPx())
                        val lineStrokeW = 1.5.dp.toPx()
                        val dimStrokeW = 1.2.dp.toPx()

                        val cardRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                        val gripRadius = CornerRadius(4.dp.toPx())
                        val gripW = 46.dp.toPx()
                        val gripH = 22.dp.toPx()
                        val gripX = if (showInches) w - 98.dp.toPx() else w - 62.dp.toPx()
                        val knurlDx = 6.dp.toPx()
                        val knurlHalfH = 5.dp.toPx()
                        val dimX = 104.dp.toPx()
                        val arrowSize = 5.dp.toPx()
                        val boxW = 114.dp.toPx()
                        val boxH = if (showInches) 50.dp.toPx() else 36.dp.toPx()
                        val boxX = (dimX + 12.dp.toPx()).coerceAtMost(gripX - boxW - 10.dp.toPx())
                        val pad16 = 16.dp.toPx()
                        val pad2 = 2.dp.toPx()
                        val mmTextYOff = 22.dp.toPx()
                        val inTextYOff = 40.dp.toPx()

                        val mmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            typeface = Typeface.MONOSPACE
                            textSize = 15.sp.toPx()
                            color = c.ink.toArgb()
                            textAlign = Paint.Align.CENTER
                            isFakeBoldText = true
                        }
                        val inPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            typeface = Typeface.MONOSPACE
                            textSize = 10.5.sp.toPx()
                            color = c.inkMuted.toArgb()
                            textAlign = Paint.Align.CENTER
                        }
                        val calTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            typeface = Typeface.MONOSPACE
                            textSize = 10.sp.toPx()
                            color = c.ink.toArgb()
                            textAlign = Paint.Align.CENTER
                            isFakeBoldText = true
                        }
                        val calDimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            typeface = Typeface.MONOSPACE
                            textSize = 18.sp.toPx()
                            color = c.ochreAmber.toArgb()
                            textAlign = Paint.Align.CENTER
                            isFakeBoldText = true
                        }
                        val calHintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            typeface = Typeface.MONOSPACE
                            textSize = 9.5.sp.toPx()
                            color = c.inkMuted.toArgb()
                            textAlign = Paint.Align.CENTER
                        }

                        var lastTenthsMm = -1
                        var cachedMmText = ""
                        var cachedInText = ""

                        onDrawBehind {
                            val nc = drawContext.canvas.nativeCanvas
                            if (isCalibrating) {
                                val cardH = RulerMath.mmToPx(RulerMath.ISO_ID1_CARD_LENGTH_MM, pxPerMm)
                                val cardW = RulerMath.mmToPx(RulerMath.ISO_ID1_CARD_WIDTH_MM, pxPerMm)
                                    .coerceAtMost(w - 92.dp.toPx())
                                val cardLeft = 72.dp.toPx()

                                drawRoundRect(
                                    color = c.ochreAmberSoft,
                                    topLeft = Offset(cardLeft, topOriginPx),
                                    size = Size(cardW, cardH),
                                    cornerRadius = cardRadius
                                )
                                drawRoundRect(
                                    color = c.ochreAmber,
                                    topLeft = Offset(cardLeft, topOriginPx),
                                    size = Size(cardW, cardH),
                                    cornerRadius = cardRadius,
                                    style = calCardStroke
                                )
                                drawLine(
                                    color = c.ochreAmber,
                                    start = Offset(0f, topOriginPx + cardH),
                                    end = Offset(cardLeft + cardW, topOriginPx + cardH),
                                    strokeWidth = 1.4.dp.toPx()
                                )
                                val calCenter = cardLeft + cardW / 2f
                                nc.drawText("ISO/IEC 7810 ID-1", calCenter, topOriginPx + 36.dp.toPx(), calTitlePaint)
                                nc.drawText("85.60 mm", calCenter, topOriginPx + 60.dp.toPx(), calDimPaint)
                                nc.drawText("Place card flush at 0 cm", calCenter, topOriginPx + 80.dp.toPx(), calHintPaint)
                                nc.drawText("Adjust until edges match", calCenter, topOriginPx + 95.dp.toPx(), calHintPaint)
                            } else {
                                val jawAMm = jawAProvider()
                                val jawBMm = jawBProvider()
                                val yA = topOriginPx + RulerMath.mmToPx(jawAMm, pxPerMm)
                                val yB = topOriginPx + RulerMath.mmToPx(jawBMm, pxPerMm)
                                val topY = min(yA, yB)
                                val botY = max(yA, yB)
                                val spanMm = RulerMath.spanMm(jawAMm, jawBMm)

                                drawRect(
                                    color = c.signalOrangeSoft,
                                    topLeft = Offset(0f, topY),
                                    size = Size(w, (botY - topY).coerceAtLeast(1f))
                                )

                                // Draw both jaws without listOf allocations
                                for (j in 0..1) {
                                    val y = if (j == 0) yA else yB
                                    drawLine(c.signalOrange, Offset(0f, y), Offset(w, y), strokeWidth = lineStrokeW)
                                    drawRoundRect(
                                        color = c.keyDarkSurface,
                                        topLeft = Offset(gripX, y - gripH / 2f),
                                        size = Size(gripW, gripH),
                                        cornerRadius = gripRadius
                                    )
                                    drawRoundRect(
                                        color = c.signalOrange,
                                        topLeft = Offset(gripX, y - gripH / 2f),
                                        size = Size(gripW, gripH),
                                        cornerRadius = gripRadius,
                                        style = jawBorderStroke
                                    )
                                    val centerGripX = gripX + gripW / 2f
                                    drawLine(c.keyDarkContent, Offset(centerGripX - knurlDx, y - knurlHalfH), Offset(centerGripX - knurlDx, y + knurlHalfH), strokeWidth = dimStrokeW)
                                    drawLine(c.keyDarkContent, Offset(centerGripX, y - knurlHalfH), Offset(centerGripX, y + knurlHalfH), strokeWidth = dimStrokeW)
                                    drawLine(c.keyDarkContent, Offset(centerGripX + knurlDx, y - knurlHalfH), Offset(centerGripX + knurlDx, y + knurlHalfH), strokeWidth = dimStrokeW)
                                }

                                // Architectural dimension arrows
                                if (botY - topY > 14.dp.toPx()) {
                                    drawLine(c.signalOrange, Offset(dimX, topY + pad2), Offset(dimX, botY - pad2), strokeWidth = dimStrokeW)
                                    val arrHalf = arrowSize * 0.7f
                                    drawLine(c.signalOrange, Offset(dimX - arrHalf, topY + pad2 + arrowSize), Offset(dimX, topY + pad2), strokeWidth = dimStrokeW)
                                    drawLine(c.signalOrange, Offset(dimX + arrHalf, topY + pad2 + arrowSize), Offset(dimX, topY + pad2), strokeWidth = dimStrokeW)
                                    drawLine(c.signalOrange, Offset(dimX - arrHalf, botY - pad2 - arrowSize), Offset(dimX, botY - pad2), strokeWidth = dimStrokeW)
                                    drawLine(c.signalOrange, Offset(dimX + arrHalf, botY - pad2 - arrowSize), Offset(dimX, botY - pad2), strokeWidth = dimStrokeW)
                                }

                                // Recessed readout box beside dimension line
                                val boxY = ((topY + botY) / 2f - boxH / 2f)
                                    .coerceIn(pad16, (h - boxH - pad16).coerceAtLeast(pad16))
                                drawRoundRect(
                                    color = c.wellSurface,
                                    topLeft = Offset(boxX, boxY),
                                    size = Size(boxW, boxH),
                                    cornerRadius = gripRadius
                                )
                                drawRoundRect(
                                    color = c.signalOrange,
                                    topLeft = Offset(boxX, boxY),
                                    size = Size(boxW, boxH),
                                    cornerRadius = gripRadius,
                                    style = boxBorderStroke
                                )

                                val tenths = (spanMm * 10f).roundToInt()
                                if (tenths != lastTenthsMm) {
                                    lastTenthsMm = tenths
                                    val qMm = tenths / 10f
                                    cachedMmText = String.format(Locale.US, "%.1f mm", qMm)
                                    cachedInText = String.format(Locale.US, "%.2f in", RulerMath.mmToInches(qMm))
                                }
                                nc.drawText(cachedMmText, boxX + boxW / 2f, boxY + mmTextYOff, mmPaint)
                                if (showInches) {
                                    nc.drawText(cachedInText, boxX + boxW / 2f, boxY + inTextYOff, inPaint)
                                }
                            }
                        }
                    }
            )

            // Floating Calibration Fine-Tuning Panel (keeps Material 3 Slider, commits on release)
            if (isCalibrating) {
                RecessedWell(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    borderColor = c.ochreAmber
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "DPI SCALE FACTOR",
                                color = c.inkMuted,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = String.format(Locale.US, "%.3f×  (%.1f DPI)", calFactor, rawYdpi * calFactor),
                                color = c.ink,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }
                        Slider(
                            value = calFactor,
                            onValueChange = onCalibrationDrag,
                            onValueChangeFinished = onCalibrationCommit,
                            valueRange = RulerMath.MIN_CAL_FACTOR..RulerMath.MAX_CAL_FACTOR,
                            colors = SliderDefaults.colors(
                                thumbColor = c.ochreAmber,
                                activeTrackColor = c.ochreAmber,
                                inactiveTrackColor = c.hairline
                            )
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MiniCalStepButton("-0.5%", onClick = { onCalibrationStep(-0.005f) }, modifier = Modifier.weight(1f))
                            MiniCalStepButton("+0.5%", onClick = { onCalibrationStep(0.005f) }, modifier = Modifier.weight(1f))
                            MiniCalStepButton("DONE", accent = true, onClick = onToggleCalibration, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Machined Footer Control Dock (above Bottom Rail)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(c.hairline)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.chassis)
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BraunHardwareKey(
                label = if (showInches) "MM + IN" else "MM / IN",
                active = showInches,
                ledColor = c.sageOlive,
                onClick = onToggleInches,
                modifier = Modifier.weight(1f)
            )
            BraunHardwareKey(
                label = "CAL 85.6",
                active = isCalibrating || abs(calFactor - 1f) > 0.002f,
                ledColor = c.ochreAmber,
                darkKey = true,
                onClick = onToggleCalibration,
                modifier = Modifier.weight(1.1f)
            )
            BraunHardwareKey(
                label = "RESET",
                active = false,
                ledColor = c.inkMuted,
                onClick = onReset,
                modifier = Modifier.weight(0.85f)
            )
        }
    }
}

@Composable
private fun MiniCalStepButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false
) {
    val c = LocalMesswerkColors.current
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(StepBtnShape)
            .background(if (accent) c.keyDarkSurface else c.keySurface)
            .border(1.dp, if (accent) c.ochreAmber else c.hairline, StepBtnShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (accent) c.keyDarkContent else c.ink,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            letterSpacing = 0.8.sp
        )
    }
}
