package com.messwerk.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.messwerk.app.data.SurfaceFinish
import com.messwerk.app.ui.theme.LocalMesswerkColors

enum class InstrumentTab(val label: String) {
    LEVEL("LEVEL"),
    RULER("RULER"),
    SOUND("SOUND")
}

/**
 * Confines top-bar status LED / label updates to BraunTopChassisBar without recomposing
 * sibling instrument screens or the bottom rail.
 */
@Stable
class InstrumentStatusState(
    initialColor: Color,
    initialLabel: String = "LIVE",
    initialKeepScreenOn: Boolean = true
) {
    var color by mutableStateOf(initialColor)
        private set
    var label by mutableStateOf(initialLabel)
        private set
    var keepScreenOn by mutableStateOf(initialKeepScreenOn)
        private set

    fun update(color: Color, label: String, keepScreenOn: Boolean) {
        if (this.color != color) this.color = color
        if (this.label != label) this.label = label
        if (this.keepScreenOn != keepScreenOn) this.keepScreenOn = keepScreenOn
    }
}

private val Shape4dp = RoundedCornerShape(4.dp)
private val Shape5dp = RoundedCornerShape(5.dp)
private val Shape6dp = RoundedCornerShape(6.dp)
private val TabularTextStyle = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun BraunTopChassisBar(
    surfaceFinish: SurfaceFinish,
    statusState: InstrumentStatusState,
    onCycleSurface: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalMesswerkColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(c.chassis)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: Live instrument status dot + state (only reads statusState here)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusState.color)
                )
                Text(
                    text = statusState.label,
                    color = c.inkMuted,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.sp,
                    letterSpacing = 1.sp
                )
            }

            // Center: Braun hardware model stamp
            Text(
                text = "MESSWERK  M1",
                color = c.ink,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                letterSpacing = 2.4.sp
            )

            // Right: Tactile surface finish cycle switch (ALU / SLT / SYS)
            Row(
                modifier = Modifier
                    .clip(Shape4dp)
                    .background(c.keySurface)
                    .border(1.dp, c.hairline, Shape4dp)
                    .clickable(onClick = onCycleSurface)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (c.isDark) c.ink else c.inkMuted)
                )
                Text(
                    text = surfaceFinish.badge,
                    color = c.ink,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    letterSpacing = 0.8.sp
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(c.hairline)
        )
    }
}

@Composable
fun BraunBottomRail(
    selectedTab: InstrumentTab,
    onSelectTab: (InstrumentTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalMesswerkColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(c.barSurface)
            .navigationBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(c.hairline)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            InstrumentTab.entries.forEach { tab ->
                val active = tab == selectedTab
                val iconColor = if (active) c.ink else c.inkMuted
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectTab(tab) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (active) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth(0.46f)
                                .height(2.5.dp)
                                .background(c.signalOrange)
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        InstrumentGlyph(
                            tab = tab,
                            color = iconColor,
                            accent = if (active) c.signalOrange else iconColor,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = tab.label,
                            color = iconColor,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 10.sp,
                            letterSpacing = 1.4.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InstrumentGlyph(
    tab: InstrumentTab,
    color: Color,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val strokeWidthPx = 1.6.dp.toPx()
            val stroke = Stroke(width = strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val corner = CornerRadius(1.5.dp.toPx())
            val soundPath = if (tab == InstrumentTab.SOUND) {
                Path().apply {
                    moveTo(w * 0.05f, h * 0.52f)
                    lineTo(w * 0.24f, h * 0.52f)
                    lineTo(w * 0.34f, h * 0.26f)
                    lineTo(w * 0.46f, h * 0.78f)
                    lineTo(w * 0.60f, h * 0.16f)
                    lineTo(w * 0.72f, h * 0.66f)
                    lineTo(w * 0.82f, h * 0.52f)
                    lineTo(w * 0.95f, h * 0.52f)
                }
            } else null

            onDrawBehind {
                when (tab) {
                    InstrumentTab.LEVEL -> {
                        val r = w * 0.42f
                        val cx = w / 2f
                        val cy = h / 2f
                        drawCircle(color = color, radius = r, center = Offset(cx, cy), style = stroke)
                        drawCircle(color = accent, radius = w * 0.13f, center = Offset(cx, cy))
                        drawLine(color, Offset(w * 0.04f, cy), Offset(cx - r * 0.55f, cy), strokeWidth = strokeWidthPx)
                        drawLine(color, Offset(cx + r * 0.55f, cy), Offset(w * 0.96f, cy), strokeWidth = strokeWidthPx)
                        drawLine(color, Offset(cx, h * 0.04f), Offset(cx, cy - r * 0.55f), strokeWidth = strokeWidthPx)
                        drawLine(color, Offset(cx, cy + r * 0.55f), Offset(cx, h * 0.96f), strokeWidth = strokeWidthPx)
                    }

                    InstrumentTab.RULER -> {
                        val left = w * 0.18f
                        val top = h * 0.08f
                        val rw = w * 0.64f
                        val rh = h * 0.84f
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(left, top),
                            size = Size(rw, rh),
                            cornerRadius = corner,
                            style = stroke
                        )
                        drawLine(color, Offset(left, h * 0.30f), Offset(left + rw * 0.45f, h * 0.30f), strokeWidth = strokeWidthPx)
                        drawLine(accent, Offset(left, h * 0.50f), Offset(left + rw * 0.62f, h * 0.50f), strokeWidth = strokeWidthPx)
                        drawLine(color, Offset(left, h * 0.70f), Offset(left + rw * 0.40f, h * 0.70f), strokeWidth = strokeWidthPx)
                    }

                    InstrumentTab.SOUND -> {
                        if (soundPath != null) {
                            drawPath(path = soundPath, color = color, style = stroke)
                        }
                        drawCircle(color = accent, radius = 1.9.dp.toPx(), center = Offset(w * 0.60f, h * 0.16f))
                    }
                }
            }
        }
    )
}

@Composable
fun RecessedWell(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 5.dp,
    borderColor: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val c = LocalMesswerkColors.current
    val shape = when (cornerRadius) {
        4.dp -> Shape4dp
        5.dp -> Shape5dp
        6.dp -> Shape6dp
        else -> remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    }
    val strokeColor = borderColor ?: c.hairline

    Box(
        modifier = modifier
            .clip(shape)
            .background(c.wellSurface)
            .border(1.dp, strokeColor, shape)
            .drawWithContent {
                drawContent()
                val cr = cornerRadius.toPx()
                val px1 = 1.dp.toPx()
                drawLine(
                    color = c.wellInnerShadow,
                    start = Offset(cr, px1),
                    end = Offset(size.width - cr, px1),
                    strokeWidth = px1
                )
            },
        content = content
    )
}

@Composable
fun BraunLcdReadout(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = LocalMesswerkColors.current.ink,
    borderColor: Color? = null,
    centered: Boolean = false,
    valueSize: TextUnit = 20.sp
) {
    val c = LocalMesswerkColors.current
    RecessedWell(
        modifier = modifier,
        cornerRadius = 5.dp,
        borderColor = borderColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 8.dp),
            horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                color = c.inkMuted,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = 9.sp,
                letterSpacing = 1.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                color = valueColor,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = valueSize,
                style = TabularTextStyle,
                maxLines = 1
            )
        }
    }
}

@Composable
fun BraunHardwareKey(
    label: String,
    active: Boolean,
    ledColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    darkKey: Boolean = false,
    height: Dp = 44.dp
) {
    val c = LocalMesswerkColors.current
    val bg = if (darkKey) c.keyDarkSurface else c.keySurface
    val fg = if (darkKey) c.keyDarkContent else c.ink
    val border = if (active) ledColor else c.hairline

    Row(
        modifier = modifier
            .height(height)
            .clip(Shape6dp)
            .background(bg)
            .border(1.dp, border, Shape6dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(if (active) ledColor else c.grilleOff)
        )
        Spacer(modifier = Modifier.width(7.dp))
        Text(
            text = label,
            color = fg,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            letterSpacing = 0.9.sp,
            maxLines = 1
        )
    }
}
