package com.messwerk.app.ui.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.messwerk.app.audio.SoundHistory
import com.messwerk.app.audio.SoundTelemetry
import com.messwerk.app.data.SurfaceFinish
import com.messwerk.app.sensor.ActiveLevelGeometry
import com.messwerk.app.sensor.LevelModePreference
import com.messwerk.app.sensor.LevelSnapTarget
import com.messwerk.app.ui.components.BraunBottomRail
import com.messwerk.app.ui.components.BraunTopChassisBar
import com.messwerk.app.ui.components.InstrumentStatusState
import com.messwerk.app.ui.components.InstrumentTab
import com.messwerk.app.ui.level.LevelScreenContent
import com.messwerk.app.ui.ruler.RulerScreenContent
import com.messwerk.app.ui.sound.SoundScreenContent
import com.messwerk.app.ui.theme.LocalMesswerkColors
import com.messwerk.app.ui.theme.MesswerkTheme
import kotlin.math.sin

@Preview(name = "Level · Braun Aluminum", showBackground = true, widthDp = 390, heightDp = 820)
@Composable
fun LevelAluminumPreview() {
    PreviewShell(SurfaceFinish.ALUMINUM, InstrumentTab.LEVEL) {
        LevelScreenContent(
            geometry = ActiveLevelGeometry.FLAT_2D,
            modePref = LevelModePreference.AUTO,
            sensorSource = "GYRO+ACC",
            rollProvider = { 0.0f },
            pitchProvider = { 0.0f },
            edgeAngleProvider = { 0.0f },
            snapPulseProvider = { 0.35f },
            rollText = " 0.0°",
            pitchText = " 0.0°",
            edgeInclinationText = " 0.0°",
            gradeText = "0.0%",
            activeSnap = LevelSnapTarget.LEVEL_0,
            isTared = false,
            isHold = false,
            onToggleZero = {},
            onToggleHold = {},
            onCycleMode = {}
        )
    }
}

@Preview(name = "Ruler · Braun Aluminum", showBackground = true, widthDp = 390, heightDp = 820)
@Composable
fun RulerAluminumPreview() {
    PreviewShell(SurfaceFinish.ALUMINUM, InstrumentTab.RULER) {
        RulerScreenContent(
            rawYdpi = 420f,
            calFactor = 1.0f,
            showInches = false,
            isCalibrating = false,
            jawAProvider = { 16.0f },
            jawBProvider = { 54.5f },
            onJawMove = { _, _ -> },
            onToggleInches = {},
            onToggleCalibration = {},
            onCalibrationDrag = {},
            onCalibrationCommit = {},
            onCalibrationStep = {},
            onReset = {}
        )
    }
}

@Preview(name = "Sound · Braun Aluminum", showBackground = true, widthDp = 390, heightDp = 820)
@Composable
fun SoundAluminumPreview() {
    val telemetryState = remember {
        val values = FloatArray(160) { i ->
            (46.0 + sin(i * 0.17) * 5.0 + if (i == 112) 32.0 else 0.0).toFloat()
        }
        mutableStateOf(
            SoundTelemetry(
                currentDb = 48.4f,
                minDb = 41.0f,
                avgDb = 47.2f,
                peakDb = 78.5f,
                history = SoundHistory(values = values, headIndex = 0, version = 42L),
                tickCount = 42L,
                inputSourceBadge = "RAW · 48k"
            )
        )
    }
    PreviewShell(SurfaceFinish.ALUMINUM, InstrumentTab.SOUND) {
        SoundScreenContent(
            telemetryState = telemetryState,
            hasMicPermission = true,
            permissionDeniedAfterAsk = false,
            isPaused = false,
            offsetDb = 0,
            onRequestPermission = {},
            onOpenAppSettings = {},
            onTogglePause = {},
            onCycleOffset = {},
            onResetStats = {}
        )
    }
}

@Preview(name = "Level · Braun Slate Dark", showBackground = true, widthDp = 390, heightDp = 820)
@Composable
fun LevelSlatePreview() {
    PreviewShell(SurfaceFinish.SLATE, InstrumentTab.LEVEL) {
        LevelScreenContent(
            geometry = ActiveLevelGeometry.FLAT_2D,
            modePref = LevelModePreference.AUTO,
            sensorSource = "GYRO+ACC",
            rollProvider = { 11.4f },
            pitchProvider = { -6.2f },
            edgeAngleProvider = { 0f },
            snapPulseProvider = { 0f },
            rollText = "+11.4°",
            pitchText = "-6.2°",
            edgeInclinationText = " 0.0°",
            gradeText = "0.0%",
            activeSnap = null,
            isTared = false,
            isHold = false,
            onToggleZero = {},
            onToggleHold = {},
            onCycleMode = {}
        )
    }
}

@Composable
private fun PreviewShell(
    finish: SurfaceFinish,
    tab: InstrumentTab,
    content: @Composable () -> Unit
) {
    MesswerkTheme(surfaceFinish = finish) {
        val c = LocalMesswerkColors.current
        val statusState = remember(c) { InstrumentStatusState(c.sageOlive, "LIVE") }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(c.chassis)
        ) {
            BraunTopChassisBar(
                surfaceFinish = finish,
                statusState = statusState,
                onCycleSurface = {}
            )
            Box(modifier = Modifier.weight(1f)) {
                content()
            }
            BraunBottomRail(selectedTab = tab, onSelectTab = {})
        }
    }
}
