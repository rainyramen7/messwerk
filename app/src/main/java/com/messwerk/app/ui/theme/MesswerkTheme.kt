package com.messwerk.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.messwerk.app.data.SurfaceFinish

@Immutable
data class MesswerkPalette(
    val isDark: Boolean,
    val chassis: Color,
    val barSurface: Color,
    val wellSurface: Color,
    val wellInnerShadow: Color,
    val keySurface: Color,
    val keyDarkSurface: Color,
    val keyDarkContent: Color,
    val hairline: Color,
    val gridFine: Color,
    val gridMajor: Color,
    val ink: Color,
    val inkMuted: Color,
    val inkSubtle: Color,
    val signalOrange: Color,
    val signalOrangeSoft: Color,
    val ochreAmber: Color,
    val ochreAmberSoft: Color,
    val sageOlive: Color,
    val grilleOff: Color
)

val BraunAluminumPalette = MesswerkPalette(
    isDark = false,
    chassis = Color(0xFFE6E5E0),
    barSurface = Color(0xFFDFDED8),
    wellSurface = Color(0xFFD8D7D0),
    wellInnerShadow = Color(0x24000000),
    keySurface = Color(0xFFECEBE6),
    keyDarkSurface = Color(0xFF27282A),
    keyDarkContent = Color(0xFFF2F1EC),
    hairline = Color(0x30171717),
    gridFine = Color(0x0D171717),
    gridMajor = Color(0x1C171717),
    ink = Color(0xFF171717),
    inkMuted = Color(0xFF61605B),
    inkSubtle = Color(0x57171717),
    signalOrange = Color(0xFFE85D04),
    signalOrangeSoft = Color(0x24E85D04),
    ochreAmber = Color(0xFFC69214),
    ochreAmberSoft = Color(0x29C69214),
    sageOlive = Color(0xFF4A6B53),
    grilleOff = Color(0x24171717)
)

val BraunSlatePalette = MesswerkPalette(
    isDark = true,
    chassis = Color(0xFF1C1D20),
    barSurface = Color(0xFF17181B),
    wellSurface = Color(0xFF131416),
    wellInnerShadow = Color(0x8C000000),
    keySurface = Color(0xFF26282C),
    keyDarkSurface = Color(0xFF32353B),
    keyDarkContent = Color(0xFFF4F4F0),
    hairline = Color(0x22FFFFFF),
    gridFine = Color(0x09FFFFFF),
    gridMajor = Color(0x16FFFFFF),
    ink = Color(0xFFF1F0EC),
    inkMuted = Color(0xFF8D9095),
    inkSubtle = Color(0x4DF1F0EC),
    signalOrange = Color(0xFFF26419),
    signalOrangeSoft = Color(0x30F26419),
    ochreAmber = Color(0xFFD9A326),
    ochreAmberSoft = Color(0x2ED9A326),
    sageOlive = Color(0xFF628B6D),
    grilleOff = Color(0x1CFFFFFF)
)

private val BraunLightColorScheme = lightColorScheme(
    primary = BraunAluminumPalette.signalOrange,
    background = BraunAluminumPalette.chassis,
    surface = BraunAluminumPalette.barSurface,
    onPrimary = Color.White,
    onBackground = BraunAluminumPalette.ink,
    onSurface = BraunAluminumPalette.ink
)

private val BraunDarkColorScheme = darkColorScheme(
    primary = BraunSlatePalette.signalOrange,
    background = BraunSlatePalette.chassis,
    surface = BraunSlatePalette.barSurface,
    onPrimary = Color.White,
    onBackground = BraunSlatePalette.ink,
    onSurface = BraunSlatePalette.ink
)

val LocalMesswerkColors = staticCompositionLocalOf { BraunAluminumPalette }

@Composable
fun MesswerkTheme(
    surfaceFinish: SurfaceFinish,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (surfaceFinish) {
        SurfaceFinish.ALUMINUM -> false
        SurfaceFinish.SLATE -> true
        SurfaceFinish.SYSTEM -> systemDark
    }
    val palette = if (useDark) BraunSlatePalette else BraunAluminumPalette
    val colorScheme = if (useDark) BraunDarkColorScheme else BraunLightColorScheme

    CompositionLocalProvider(LocalMesswerkColors provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
