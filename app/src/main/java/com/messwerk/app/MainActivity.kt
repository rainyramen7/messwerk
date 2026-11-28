package com.messwerk.app

import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.messwerk.app.data.MesswerkPreferences
import com.messwerk.app.data.SurfaceFinish
import com.messwerk.app.sensor.HapticController
import com.messwerk.app.ui.components.BraunBottomRail
import com.messwerk.app.ui.components.BraunTopChassisBar
import com.messwerk.app.ui.components.InstrumentStatusState
import com.messwerk.app.ui.components.InstrumentTab
import com.messwerk.app.ui.level.LevelScreen
import com.messwerk.app.ui.ruler.RulerScreen
import com.messwerk.app.ui.sound.SoundScreen
import com.messwerk.app.ui.theme.BraunAluminumPalette
import com.messwerk.app.ui.theme.LocalMesswerkColors
import com.messwerk.app.ui.theme.MesswerkTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val prefs = MesswerkPreferences(applicationContext)
        val haptic = HapticController(applicationContext)

        setContent {
            MesswerkApp(
                prefs = prefs,
                haptic = haptic,
                onApplySystemBars = { isDark ->
                    enableEdgeToEdge(
                        statusBarStyle = if (isDark) {
                            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                        },
                        navigationBarStyle = if (isDark) {
                            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                        }
                    )
                },
                onKeepScreenOnChanged = { keepOn ->
                    if (keepOn) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }
            )
        }
    }
}

@Composable
private fun MesswerkApp(
    prefs: MesswerkPreferences,
    haptic: HapticController,
    onApplySystemBars: (isDark: Boolean) -> Unit,
    onKeepScreenOnChanged: (Boolean) -> Unit
) {
    var surfaceFinish by remember { mutableStateOf(prefs.getSurfaceFinish()) }
    var selectedTab by rememberSaveable { mutableStateOf(InstrumentTab.LEVEL) }

    val systemDark = isSystemInDarkTheme()
    val effectiveDark = when (surfaceFinish) {
        SurfaceFinish.ALUMINUM -> false
        SurfaceFinish.SLATE -> true
        SurfaceFinish.SYSTEM -> systemDark
    }

    LaunchedEffect(effectiveDark) {
        onApplySystemBars(effectiveDark)
    }

    val statusState = remember {
        InstrumentStatusState(initialColor = BraunAluminumPalette.sageOlive)
    }

    // Scope FLAG_KEEP_SCREEN_ON only while actively measuring (sleep allowed when paused/held/standby)
    val keepOn = statusState.keepScreenOn
    DisposableEffect(keepOn) {
        onKeepScreenOnChanged(keepOn)
        onDispose { onKeepScreenOnChanged(false) }
    }

    MesswerkTheme(surfaceFinish = surfaceFinish) {
        val c = LocalMesswerkColors.current

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(c.chassis)
        ) {
            BraunTopChassisBar(
                surfaceFinish = surfaceFinish,
                statusState = statusState,
                onCycleSurface = {
                    haptic.subtleTick()
                    val next = surfaceFinish.next()
                    surfaceFinish = next
                    prefs.setSurfaceFinish(next)
                }
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
            ) {
                when (selectedTab) {
                    InstrumentTab.LEVEL -> LevelScreen(
                        haptic = haptic,
                        statusState = statusState
                    )

                    InstrumentTab.RULER -> RulerScreen(
                        prefs = prefs,
                        haptic = haptic,
                        statusState = statusState
                    )

                    InstrumentTab.SOUND -> SoundScreen(
                        prefs = prefs,
                        haptic = haptic,
                        statusState = statusState
                    )
                }
            }

            BraunBottomRail(
                selectedTab = selectedTab,
                onSelectTab = { tab ->
                    if (tab != selectedTab) {
                        haptic.subtleTick()
                        selectedTab = tab
                    }
                }
            )
        }
    }
}
