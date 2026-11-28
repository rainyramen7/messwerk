package com.messwerk.app.ui.sound

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.messwerk.app.audio.AWeightingFilter
import com.messwerk.app.audio.DecibelMonitor
import com.messwerk.app.audio.SoundTelemetry
import com.messwerk.app.data.MesswerkPreferences
import com.messwerk.app.sensor.HapticController
import com.messwerk.app.ui.components.BraunHardwareKey
import com.messwerk.app.ui.components.BraunLcdReadout
import com.messwerk.app.ui.components.InstrumentStatusState
import com.messwerk.app.ui.components.RecessedWell
import com.messwerk.app.ui.theme.LocalMesswerkColors
import java.util.Locale
import kotlin.math.roundToInt

private val DB_OFFSET_STEPS = intArrayOf(0, 2, 4, 6, -6, -4, -2)
private val TabularStyle = TextStyle(fontFeatureSettings = "tnum")

private data class AcousticRefLine(
    val db: Float,
    val label: String,
    val warn: Boolean
)

private val ACOUSTIC_REFS = arrayOf(
    AcousticRefLine(85f, "85 MAX", true),
    AcousticRefLine(70f, "70 STREET", false),
    AcousticRefLine(50f, "50 STUDIO", false),
    AcousticRefLine(30f, "30 QUIET", false)
)

@Composable
fun SoundScreen(
    prefs: MesswerkPreferences,
    haptic: HapticController,
    statusState: InstrumentStatusState,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    var hasMicPermission by remember {
        mutableStateOf(
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionRequestedOnce by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        permissionRequestedOnce = true
    }

    val monitor = remember { DecibelMonitor(context) }
    var isPaused by rememberSaveable { mutableStateOf(false) }
    var offsetDb by rememberSaveable { mutableIntStateOf(prefs.getDbOffset()) }

    // Sync restored pause state into monitor once
    LaunchedEffect(monitor) {
        monitor.setPaused(isPaused)
    }

    // Lifecycle-safe single AudioRecord start/stop; re-checks permission on resume from Settings
    LifecycleResumeEffect(hasMicPermission) {
        val granted = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted != hasMicPermission) {
            hasMicPermission = granted
        }
        if (granted) {
            monitor.start()
        }
        onPauseOrDispose {
            monitor.stop()
        }
    }

    DisposableEffect(monitor) {
        onDispose { monitor.release() }
    }

    val telemetryState: State<SoundTelemetry> = monitor.telemetry.collectAsStateWithLifecycle()

    val isPeak by remember {
        derivedStateOf {
            (telemetryState.value.currentDb + offsetDb).coerceIn(20f, 115f) >= 75f
        }
    }

    val c = LocalMesswerkColors.current
    LaunchedEffect(hasMicPermission, isPaused, isPeak, c) {
        when {
            !hasMicPermission -> statusState.update(c.ochreAmber, "MIC?", keepScreenOn = false)
            isPaused -> statusState.update(c.signalOrange, "HOLD", keepScreenOn = false)
            isPeak -> statusState.update(c.signalOrange, "PEAK", keepScreenOn = true)
            else -> statusState.update(c.sageOlive, "LIVE", keepScreenOn = true)
        }
    }

    SoundScreenContent(
        telemetryState = telemetryState,
        hasMicPermission = hasMicPermission,
        permissionDeniedAfterAsk = permissionRequestedOnce && !hasMicPermission,
        isPaused = isPaused,
        offsetDb = offsetDb,
        onRequestPermission = {
            haptic.subtleTick()
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        },
        onOpenAppSettings = {
            haptic.subtleTick()
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            )
            context.startActivity(intent)
        },
        onTogglePause = {
            haptic.subtleTick()
            isPaused = !isPaused
            monitor.setPaused(isPaused)
        },
        onCycleOffset = {
            haptic.subtleTick()
            val idx = DB_OFFSET_STEPS.indexOf(offsetDb).let { if (it < 0) 0 else it }
            val next = DB_OFFSET_STEPS[(idx + 1) % DB_OFFSET_STEPS.size]
            offsetDb = next
            prefs.setDbOffset(next)
        },
        onResetStats = {
            haptic.subtleTick()
            monitor.resetSessionStats()
        },
        modifier = modifier
    )
}

@Composable
fun SoundScreenContent(
    telemetryState: State<SoundTelemetry>,
    hasMicPermission: Boolean,
    permissionDeniedAfterAsk: Boolean,
    isPaused: Boolean,
    offsetDb: Int,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onTogglePause: () -> Unit,
    onCycleOffset: () -> Unit,
    onResetStats: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalMesswerkColors.current

    // Quantized derived states — each text/VU element only recomposes when its visible value changes
    val curTenths by remember(offsetDb) {
        derivedStateOf {
            (((telemetryState.value.currentDb + offsetDb).coerceIn(20f, 115f)) * 10f).roundToInt()
        }
    }
    val curText by remember(hasMicPermission) {
        derivedStateOf {
            if (hasMicPermission) String.format(Locale.US, "%.1f", curTenths / 10f) else "--.-"
        }
    }
    val isLoud by remember { derivedStateOf { curTenths >= 750 } }
    val landmark by remember(hasMicPermission) {
        derivedStateOf {
            if (hasMicPermission) AWeightingFilter.acousticLandmark(curTenths / 10f) else "STANDBY"
        }
    }
    val activeVuCols by remember(hasMicPermission) {
        derivedStateOf {
            if (!hasMicPermission) 0
            else ((((curTenths / 10f) - 24f) / 64f) * 6f).roundToInt().coerceIn(0, 6)
        }
    }

    val minTenths by remember(offsetDb) {
        derivedStateOf {
            (((telemetryState.value.minDb + offsetDb).coerceIn(20f, 115f)) * 10f).roundToInt()
        }
    }
    val avgTenths by remember(offsetDb) {
        derivedStateOf {
            (((telemetryState.value.avgDb + offsetDb).coerceIn(20f, 115f)) * 10f).roundToInt()
        }
    }
    val peakTenths by remember(offsetDb) {
        derivedStateOf {
            (((telemetryState.value.peakDb + offsetDb).coerceIn(20f, 115f)) * 10f).roundToInt()
        }
    }
    val minText by remember(hasMicPermission) {
        derivedStateOf { if (hasMicPermission) String.format(Locale.US, "%.1f", minTenths / 10f) else "--.-" }
    }
    val avgText by remember(hasMicPermission) {
        derivedStateOf { if (hasMicPermission) String.format(Locale.US, "%.1f", avgTenths / 10f) else "--.-" }
    }
    val peakText by remember(hasMicPermission) {
        derivedStateOf { if (hasMicPermission) String.format(Locale.US, "%.1f", peakTenths / 10f) else "--.-" }
    }
    val peakIsLoud by remember { derivedStateOf { peakTenths >= 750 } }

    val sourceBadge by remember(hasMicPermission) {
        derivedStateOf {
            if (hasMicPermission) telemetryState.value.inputSourceBadge else "STANDBY"
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.chassis)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top Readout + Iconic Braun T 3 Perforated Acoustic VU Grille
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "dB(A) · $sourceBadge",
                    color = c.inkMuted,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    letterSpacing = 1.sp
                )
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = curText,
                        color = if (hasMicPermission && isLoud) c.signalOrange else c.ink,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Light,
                        fontSize = 52.sp,
                        style = TabularStyle,
                        lineHeight = 56.sp
                    )
                    Text(
                        text = "dB",
                        color = c.inkMuted,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(bottom = 9.dp)
                    )
                }
                Text(
                    text = landmark,
                    color = if (hasMicPermission && isLoud) c.signalOrange else c.inkMuted,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    letterSpacing = 1.2.sp
                )
            }

            // Discrete 7-state Braun T 3 6x3 Perforated Acoustic Grille VU
            BraunPerforatedVuGrille(
                activeCols = activeVuCols,
                modifier = Modifier
                    .padding(top = 18.dp)
                    .size(width = 74.dp, height = 36.dp)
            )
        }

        // Recessed Seismograph Chart Window
        RecessedWell(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            cornerRadius = 6.dp
        ) {
            if (!hasMicPermission) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "MICROPHONE INPUT REQUIRED",
                        color = c.ink,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 1.4.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Messwerk analyzes ambient sound pressure locally in real time. Audio is never recorded or stored.",
                        color = c.inkMuted,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    BraunHardwareKey(
                        label = if (permissionDeniedAfterAsk) "OPEN SETTINGS" else "ENABLE MIC",
                        active = true,
                        ledColor = c.signalOrange,
                        darkKey = true,
                        onClick = if (permissionDeniedAfterAsk) onOpenAppSettings else onRequestPermission,
                        modifier = Modifier.width(180.dp)
                    )
                }
            } else {
                SeismographCanvas(
                    telemetryState = telemetryState,
                    offsetDb = offsetDb,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Recessed MIN / AVG / PEAK LCD Wells
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BraunLcdReadout(
                label = "MIN",
                value = minText,
                centered = true,
                valueSize = 17.sp,
                modifier = Modifier.weight(1f)
            )
            BraunLcdReadout(
                label = "AVG",
                value = avgText,
                centered = true,
                valueSize = 17.sp,
                modifier = Modifier.weight(1f)
            )
            BraunLcdReadout(
                label = "PEAK",
                value = peakText,
                valueColor = if (hasMicPermission && peakIsLoud) c.signalOrange else c.ink,
                borderColor = if (hasMicPermission && peakIsLoud) c.signalOrange.copy(alpha = 0.6f) else null,
                centered = true,
                valueSize = 17.sp,
                modifier = Modifier.weight(1f)
            )
        }

        // ET 66 Tactile Hardware Key Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BraunHardwareKey(
                label = if (isPaused) "RESUME" else "PAUSE",
                active = isPaused,
                ledColor = c.signalOrange,
                darkKey = true,
                onClick = onTogglePause,
                modifier = Modifier.weight(1.05f)
            )
            BraunHardwareKey(
                label = "${if (offsetDb >= 0) "+" else ""}${offsetDb} dB",
                active = offsetDb != 0,
                ledColor = c.ochreAmber,
                onClick = onCycleOffset,
                modifier = Modifier.weight(1f)
            )
            BraunHardwareKey(
                label = "RESET",
                active = false,
                ledColor = c.sageOlive,
                onClick = onResetStats,
                modifier = Modifier.weight(0.95f)
            )
        }
    }
}

@Composable
private fun BraunPerforatedVuGrille(
    activeCols: Int,
    modifier: Modifier = Modifier
) {
    val c = LocalMesswerkColors.current
    Canvas(modifier = modifier) {
        val cols = 6
        val rows = 3
        val spacingX = size.width / (cols - 1)
        val spacingY = size.height / (rows - 1)
        val radius = 2.6.dp.toPx()

        for (col in 0 until cols) {
            val lit = col < activeCols
            val dotColor = when {
                !lit -> c.grilleOff
                col >= 4 -> c.signalOrange
                col >= 2 -> c.ochreAmber
                else -> c.sageOlive
            }
            val cx = col * spacingX
            for (row in 0 until rows) {
                drawCircle(
                    color = dotColor,
                    radius = radius,
                    center = Offset(cx, row * spacingY)
                )
            }
        }
    }
}

@Composable
private fun SeismographCanvas(
    telemetryState: State<SoundTelemetry>,
    offsetDb: Int,
    modifier: Modifier = Modifier
) {
    val c = LocalMesswerkColors.current

    Box(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val padTop = 10.dp.toPx()
            val padBot = 10.dp.toPx()
            val plotH = (h - padTop - padBot).coerceAtLeast(10f)
            val penMarginRight = 18.dp.toPx()
            val startX = 6.dp.toPx()
            val penX = w - penMarginRight
            val colSpacing = 34.dp.toPx()
            val refStrokeW = 1.dp.toPx()
            val labelX = 8.dp.toPx()
            val labelOffY = 4.dp.toPx()
            val peakDotR = 2.8.dp.toPx()
            val stylusGap = 5.dp.toPx()
            val stylusStrokeW = 1.2.dp.toPx()
            val stylusDotR = 4.dp.toPx()

            val minDb = 20f
            val maxDb = 105f
            val invDbRange = 1f / (maxDb - minDb)
            fun dbToY(db: Float): Float {
                val norm = (db.coerceIn(minDb, maxDb) - minDb) * invDbRange
                return padTop + plotH * (1f - norm)
            }

            // Cached drawing objects — ZERO native/Skia/Brush allocations during 25 Hz draws!
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 7f))
            val traceStroke = Stroke(width = 1.65.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val fillBrush = Brush.verticalGradient(
                colors = listOf(c.ink.copy(alpha = 0.08f), Color.Transparent),
                startY = padTop,
                endY = h
            )
            val warnColor = c.signalOrange.copy(alpha = 0.55f)
            val refPaintNormal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.MONOSPACE
                textSize = 9.sp.toPx()
                isFakeBoldText = true
                color = c.inkMuted.toArgb()
            }
            val refPaintWarn = Paint(refPaintNormal).apply {
                color = c.signalOrange.toArgb()
            }
            val refYs = FloatArray(ACOUSTIC_REFS.size) { dbToY(ACOUSTIC_REFS[it].db) }

            val tracePath = Path()
            val fillPath = Path()

            onDrawBehind {
                val telemetry = telemetryState.value
                val history = telemetry.history
                val n = history.size

                // Moving vertical time divisions
                val scrollOffset = ((telemetry.tickCount * 3.5f) % colSpacing)
                var gx = penX - scrollOffset
                while (gx >= 0f) {
                    drawLine(c.gridFine, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
                    gx -= colSpacing
                }

                // Horizontal dashed acoustic reference lines
                val nc = drawContext.canvas.nativeCanvas
                for (i in ACOUSTIC_REFS.indices) {
                    val ref = ACOUSTIC_REFS[i]
                    val y = refYs[i]
                    drawLine(
                        color = if (ref.warn) warnColor else c.hairline,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = refStrokeW,
                        pathEffect = dashEffect
                    )
                    nc.drawText(ref.label, labelX, y - labelOffY, if (ref.warn) refPaintWarn else refPaintNormal)
                }

                if (n < 2) return@onDrawBehind

                val stepX = (penX - startX) / (n - 1)
                tracePath.rewind()
                fillPath.rewind()

                for (i in 0 until n) {
                    val x = startX + i * stepX
                    val y = dbToY(history.getOrdered(i) + offsetDb)
                    if (i == 0) {
                        tracePath.moveTo(x, y)
                        fillPath.moveTo(x, h)
                        fillPath.lineTo(x, y)
                    } else {
                        tracePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                }
                fillPath.lineTo(penX, h)
                fillPath.close()

                drawPath(path = fillPath, brush = fillBrush)
                drawPath(path = tracePath, color = c.ink, style = traceStroke)

                // Highlight local peak maxima >= 75 dB in Braun Signal Orange
                var prevV = history.getOrdered(0) + offsetDb
                var currV = history.getOrdered(1) + offsetDb
                for (i in 1 until n - 1) {
                    val nextV = history.getOrdered(i + 1) + offsetDb
                    if (currV >= 75f && currV >= prevV && currV >= nextV) {
                        drawCircle(
                            color = c.signalOrange,
                            radius = peakDotR,
                            center = Offset(startX + i * stepX, dbToY(currV))
                        )
                    }
                    prevV = currV
                    currV = nextV
                }

                // Live stylus needle at right edge
                val lastY = dbToY(history.latest() + offsetDb)
                drawLine(c.signalOrange, Offset(penX + stylusGap, lastY), Offset(w, lastY), strokeWidth = stylusStrokeW)
                drawCircle(c.signalOrange, radius = stylusDotR, center = Offset(penX, lastY))
            }
        }
    )
}
