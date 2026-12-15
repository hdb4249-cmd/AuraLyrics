package com.example.ui.components

import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.VisualThemePreset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object AodClockStyleRegistry {
    val SUPPORTED_STYLES = listOf(
        "Pixel Minimal",
        "Glowing Ring",
        "Typographic Stack",
        "Cyber Deck",
        "Celestial Orbit",
        "Neon Horizon",
        "Analog Time",
        "Retro Wave"
    )
}

/**
 * Unified Always-On Display Clock renderer shared by [com.example.ui.screens.FullscreenAodScreen]
 * (portrait + landscape, LockScreenAodActivity, LyricsDreamService) and the live OLED preview card
 * in AodTab. Uses pure transparent backgrounds, low-fill luminous accents, and tabular numerals.
 */
@Composable
fun AodClockDisplay(
    aodStyle: String,
    theme: VisualThemePreset,
    hour24: Int,
    minute: Int,
    second: Int,
    formattedTime: String,
    formattedSeconds: String,
    amPmLabel: String,
    formattedDate: String,
    progressFraction: Float,
    isPlaying: Boolean,
    auraColors: List<Color> = emptyList(),
    isCompactPreview: Boolean = false,
    isLandscape: Boolean = false,
    isPowerSaverActive: Boolean = false,
    modifier: Modifier = Modifier
) {
    val accentPrimary = auraColors.getOrNull(0) ?: theme.primaryColor
    val accentSecondary = auraColors.getOrNull(1) ?: theme.secondaryColor
    val accentTertiary = auraColors.getOrNull(2) ?: accentPrimary.copy(alpha = 0.7f)

    val displayTime = formattedTime.ifBlank { "12:00" }
    val displaySecs = formattedSeconds.ifBlank { "00" }
    val displayDate = formattedDate.ifBlank { "TODAY" }
    val timeParts = displayTime.split(":")
    val hh = timeParts.getOrNull(0)?.padStart(2, '0') ?: "12"
    val mm = timeParts.getOrNull(1)?.padStart(2, '0') ?: "00"

    val ambientBreath = if (isPowerSaverActive) {
        0.55f
    } else {
        val pulseTransition = rememberInfiniteTransition(label = "aod_clock_pulse")
        val animatedBreath by pulseTransition.animateFloat(
            initialValue = 0.72f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (isPlaying) 1400 else 2800, easing = EaseInOutSine),
                repeatMode = RepeatMode.Reverse
            ),
            label = "aod_ambient_breath"
        )
        animatedBreath
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        when (aodStyle) {
            "Glowing Ring" -> {
                val ringSize = when {
                    isCompactPreview -> 114.dp
                    isLandscape -> 134.dp
                    else -> 168.dp
                }
                val timeFontSize = when {
                    isCompactPreview -> 23.sp
                    isLandscape -> 28.sp
                    else -> 36.sp
                }
                val activeSweep = when {
                    progressFraction > 0.01f -> progressFraction.coerceIn(0f, 1f) * 360f
                    else -> ((second.coerceIn(0, 59) + 1) / 60f) * 360f
                }.coerceAtLeast(18f)

                Box(
                    modifier = Modifier.size(ringSize),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokePx = if (isCompactPreview) 4.dp.toPx() else 5.5.dp.toPx()
                        val inset = strokePx + 4.dp.toPx()
                        val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                        val arcTopLeft = Offset(inset, inset)

                        // Subtle segmented dial track
                        drawCircle(
                            color = accentSecondary.copy(alpha = 0.16f),
                            radius = arcSize.minDimension / 2f,
                            style = Stroke(width = strokePx * 0.65f)
                        )
                        // Subtle glow halo behind progress arc
                        drawArc(
                            color = accentPrimary.copy(alpha = 0.22f * ambientBreath),
                            startAngle = -90f,
                            sweepAngle = activeSweep,
                            useCenter = false,
                            topLeft = arcTopLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx * 2.1f, cap = StrokeCap.Round)
                        )
                        // Sharp gradient progress arc
                        drawArc(
                            brush = Brush.sweepGradient(
                                listOf(accentPrimary, accentSecondary, accentTertiary, accentPrimary)
                            ),
                            startAngle = -90f,
                            sweepAngle = activeSweep,
                            useCenter = false,
                            topLeft = arcTopLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                        // Bright tip indicator at arc end
                        val endRad = (-90f + activeSweep) * (PI / 180.0)
                        val radius = arcSize.minDimension / 2f
                        val tip = Offset(
                            x = center.x + (cos(endRad) * radius).toFloat(),
                            y = center.y + (sin(endRad) * radius).toFloat()
                        )
                        drawCircle(
                            color = Color.White,
                            radius = if (isCompactPreview) 2.5.dp.toPx() else 3.5.dp.toPx(),
                            center = tip
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = displayTime,
                                fontSize = timeFontSize,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White.copy(alpha = 0.94f),
                                fontFamily = FontFamily.SansSerif,
                                letterSpacing = 1.5.sp,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                            Text(
                                text = ":$displaySecs",
                                fontSize = (timeFontSize.value * 0.42f).sp,
                                fontWeight = FontWeight.Bold,
                                color = accentPrimary.copy(alpha = 0.85f),
                                fontFamily = FontFamily.SansSerif,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                                modifier = Modifier.padding(start = 2.dp, bottom = 3.dp)
                            )
                        }
                        if (amPmLabel.isNotEmpty() || !isCompactPreview) {
                            Text(
                                text = if (amPmLabel.isNotEmpty()) "$amPmLabel • $displayDate" else displayDate,
                                fontSize = if (isCompactPreview) 7.5.sp else 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = accentPrimary.copy(alpha = 0.82f),
                                fontFamily = FontFamily.SansSerif,
                                letterSpacing = 0.8.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            "Analog Time" -> {
                val dialSize = when {
                    isCompactPreview -> 88.dp
                    isLandscape -> 114.dp
                    else -> 142.dp
                }
                Canvas(modifier = Modifier.size(dialSize)) {
                    val radius = size.minDimension / 2f - 4.dp.toPx()

                    // Outer luminous halo ring
                    drawCircle(
                        color = accentPrimary.copy(alpha = 0.18f * ambientBreath),
                        radius = radius,
                        style = Stroke(width = 3.dp.toPx())
                    )
                    drawCircle(
                        brush = Brush.sweepGradient(
                            listOf(
                                accentPrimary.copy(alpha = 0.85f),
                                accentSecondary.copy(alpha = 0.45f),
                                accentPrimary.copy(alpha = 0.85f)
                            )
                        ),
                        radius = radius,
                        style = Stroke(width = 1.6.dp.toPx())
                    )

                    // 60 precision tick marks (12 hour markers accented)
                    for (tick in 0 until 60) {
                        val isHour = tick % 5 == 0
                        val angleRad = (tick * 6.0 - 90.0) * (PI / 180.0)
                        val innerFrac = if (isHour) 0.82f else 0.90f
                        val start = Offset(
                            x = center.x + (cos(angleRad) * radius * innerFrac).toFloat(),
                            y = center.y + (sin(angleRad) * radius * innerFrac).toFloat()
                        )
                        val end = Offset(
                            x = center.x + (cos(angleRad) * radius * 0.95f).toFloat(),
                            y = center.y + (sin(angleRad) * radius * 0.95f).toFloat()
                        )
                        drawLine(
                            color = if (isHour) Color.White.copy(alpha = 0.82f) else accentSecondary.copy(alpha = 0.35f),
                            start = start,
                            end = end,
                            strokeWidth = if (isHour) 1.8.dp.toPx() else 0.9.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }

                    val hourFloat = (hour24 % 12) + minute / 60f
                    val minuteFloat = minute + second / 60f
                    val hourRad = (hourFloat * 30.0 - 90.0) * (PI / 180.0)
                    val minuteRad = (minuteFloat * 6.0 - 90.0) * (PI / 180.0)
                    val secondRad = (second * 6.0 - 90.0) * (PI / 180.0)

                    // Hour hand
                    drawLine(
                        color = Color.White.copy(alpha = 0.95f),
                        start = center,
                        end = Offset(
                            x = center.x + (cos(hourRad) * radius * 0.50f).toFloat(),
                            y = center.y + (sin(hourRad) * radius * 0.50f).toFloat()
                        ),
                        strokeWidth = if (isCompactPreview) 2.6.dp.toPx() else 3.4.dp.toPx(),
                        cap = StrokeCap.Round
                    )

                    // Minute hand
                    drawLine(
                        color = accentSecondary.copy(alpha = 0.92f),
                        start = center,
                        end = Offset(
                            x = center.x + (cos(minuteRad) * radius * 0.72f).toFloat(),
                            y = center.y + (sin(minuteRad) * radius * 0.72f).toFloat()
                        ),
                        strokeWidth = if (isCompactPreview) 2.0.dp.toPx() else 2.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )

                    // Sweeping second hand with counterweight tail
                    val tailEnd = Offset(
                        x = center.x - (cos(secondRad) * radius * 0.16f).toFloat(),
                        y = center.y - (sin(secondRad) * radius * 0.16f).toFloat()
                    )
                    val secTip = Offset(
                        x = center.x + (cos(secondRad) * radius * 0.80f).toFloat(),
                        y = center.y + (sin(secondRad) * radius * 0.80f).toFloat()
                    )
                    drawLine(
                        color = accentPrimary,
                        start = tailEnd,
                        end = secTip,
                        strokeWidth = if (isCompactPreview) 1.2.dp.toPx() else 1.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )

                    // Center watch jewel pin
                    drawCircle(color = accentPrimary, radius = if (isCompactPreview) 3.dp.toPx() else 4.dp.toPx(), center = center)
                    drawCircle(color = Color.White, radius = if (isCompactPreview) 1.3.dp.toPx() else 1.8.dp.toPx(), center = center)
                }

                Spacer(modifier = Modifier.height(if (isCompactPreview) 4.dp else 10.dp))
                Text(
                    text = buildString {
                        append(displayTime)
                        append(":$displaySecs")
                        if (amPmLabel.isNotEmpty()) append(" $amPmLabel")
                        if (!isCompactPreview) append("  •  $displayDate")
                    },
                    fontSize = if (isCompactPreview) 10.sp else 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentPrimary.copy(alpha = 0.9f),
                    fontFamily = FontFamily.SansSerif,
                    letterSpacing = 1.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            "Typographic Stack" -> {
                if (isCompactPreview || isLandscape) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = hh,
                            fontSize = if (isCompactPreview) 36.sp else 48.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White.copy(alpha = 0.96f),
                            fontFamily = FontFamily.SansSerif,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text(
                            text = ":",
                            fontSize = if (isCompactPreview) 32.sp else 42.sp,
                            fontWeight = FontWeight.Light,
                            color = accentPrimary.copy(alpha = ambientBreath),
                            fontFamily = FontFamily.SansSerif,
                            modifier = Modifier.padding(horizontal = 3.dp)
                        )
                        Text(
                            text = mm,
                            fontSize = if (isCompactPreview) 36.sp else 48.sp,
                            fontWeight = FontWeight.Black,
                            color = accentPrimary,
                            fontFamily = FontFamily.SansSerif,
                            style = TextStyle(
                                fontFeatureSettings = "tnum",
                                shadow = Shadow(color = accentPrimary.copy(alpha = 0.55f), blurRadius = 18f)
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(
                            modifier = Modifier
                                .border(0.8.dp, accentPrimary.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                                .background(accentPrimary.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = displaySecs,
                                fontSize = if (isCompactPreview) 10.sp else 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                fontFamily = FontFamily.SansSerif,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                            if (amPmLabel.isNotEmpty()) {
                                Text(
                                    text = amPmLabel,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = accentPrimary,
                                    fontFamily = FontFamily.SansSerif
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = hh,
                                fontSize = 58.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.White.copy(alpha = 0.96f),
                                lineHeight = 54.sp,
                                letterSpacing = 2.sp,
                                fontFamily = FontFamily.SansSerif,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                            Text(
                                text = mm,
                                fontSize = 58.sp,
                                fontWeight = FontWeight.Black,
                                color = accentPrimary,
                                lineHeight = 54.sp,
                                letterSpacing = 2.sp,
                                fontFamily = FontFamily.SansSerif,
                                style = TextStyle(
                                    fontFeatureSettings = "tnum",
                                    shadow = Shadow(color = accentPrimary.copy(alpha = 0.6f), blurRadius = 24f)
                                )
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .height(78.dp)
                                .background(
                                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.7f), accentPrimary))
                                )
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(horizontalAlignment = Alignment.Start) {
                            Text(
                                text = ":$displaySecs",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = accentSecondary,
                                fontFamily = FontFamily.SansSerif,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                            if (amPmLabel.isNotEmpty()) {
                                Text(
                                    text = amPmLabel,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = accentPrimary,
                                    fontFamily = FontFamily.SansSerif
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = displayDate,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White.copy(alpha = 0.7f),
                                fontFamily = FontFamily.SansSerif,
                                letterSpacing = 1.sp
                            )
                        }
                    }
                }
            }

            "Cyber Deck" -> {
                val deckWidth = if (isCompactPreview) 196.dp else if (isLandscape) 220.dp else 256.dp
                Box(
                    modifier = Modifier
                        .width(deckWidth)
                        .padding(vertical = if (isCompactPreview) 2.dp else 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val bLen = 12.dp.toPx()
                        val sw = 1.6.dp.toPx()
                        val col = accentPrimary.copy(alpha = 0.85f)
                        // Top-left bracket
                        drawLine(col, Offset(0f, 0f), Offset(bLen, 0f), sw)
                        drawLine(col, Offset(0f, 0f), Offset(0f, bLen), sw)
                        // Top-right bracket
                        drawLine(col, Offset(size.width - bLen, 0f), Offset(size.width, 0f), sw)
                        drawLine(col, Offset(size.width, 0f), Offset(size.width, bLen), sw)
                        // Bottom-left bracket
                        drawLine(col, Offset(0f, size.height), Offset(bLen, size.height), sw)
                        drawLine(col, Offset(0f, size.height - bLen), Offset(0f, size.height), sw)
                        // Bottom-right bracket
                        drawLine(col, Offset(size.width - bLen, size.height), Offset(size.width, size.height), sw)
                        drawLine(col, Offset(size.width, size.height - bLen), Offset(size.width, size.height), sw)
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = if (isCompactPreview) 6.dp else 10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = hh,
                                fontSize = if (isCompactPreview) 28.sp else if (isLandscape) 36.sp else 44.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 2.sp
                            )
                            Text(
                                text = ":",
                                fontSize = if (isCompactPreview) 26.sp else if (isLandscape) 34.sp else 42.sp,
                                fontWeight = FontWeight.Bold,
                                color = accentPrimary.copy(alpha = ambientBreath),
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(horizontal = 2.dp)
                            )
                            Text(
                                text = mm,
                                fontSize = if (isCompactPreview) 28.sp else if (isLandscape) 36.sp else 44.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 2.sp,
                                style = TextStyle(
                                    shadow = Shadow(color = accentPrimary.copy(alpha = 0.6f), blurRadius = 18f)
                                )
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = displaySecs,
                                    fontSize = if (isCompactPreview) 10.sp else 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = accentPrimary,
                                    fontFamily = FontFamily.Monospace
                                )
                                if (amPmLabel.isNotEmpty()) {
                                    Text(
                                        text = amPmLabel,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = accentSecondary,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(accentPrimary.copy(alpha = 0.12f))
                                .border(0.6.dp, accentPrimary.copy(alpha = 0.4f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(accentPrimary.copy(alpha = ambientBreath))
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "CYBER // $displayDate",
                                fontSize = if (isCompactPreview) 7.5.sp else 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = accentPrimary,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 1.2.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            "Celestial Orbit" -> {
                val orbitSize = when {
                    isCompactPreview -> 114.dp
                    isLandscape -> 132.dp
                    else -> 162.dp
                }
                Box(
                    modifier = Modifier.size(orbitSize),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val outerR = size.minDimension * 0.46f
                        val innerR = size.minDimension * 0.35f
                        drawCircle(
                            color = accentSecondary.copy(alpha = 0.22f),
                            radius = outerR,
                            style = Stroke(width = 1.3.dp.toPx())
                        )
                        drawCircle(
                            color = accentPrimary.copy(alpha = 0.26f),
                            radius = innerR,
                            style = Stroke(width = 1.1.dp.toPx())
                        )

                        val primaryAngle = (if (progressFraction > 0.01f) progressFraction else second / 60f) * 2.0 * PI - PI / 2.0
                        val planetCenter = Offset(
                            x = center.x + (cos(primaryAngle) * outerR).toFloat(),
                            y = center.y + (sin(primaryAngle) * outerR).toFloat()
                        )
                        drawCircle(
                            color = accentPrimary.copy(alpha = 0.38f * ambientBreath),
                            radius = if (isCompactPreview) 5.5.dp.toPx() else 7.5.dp.toPx(),
                            center = planetCenter
                        )
                        drawCircle(
                            color = Color.White,
                            radius = if (isCompactPreview) 2.6.dp.toPx() else 3.5.dp.toPx(),
                            center = planetCenter
                        )

                        // Opposing micro-satellite driven by live seconds
                        val secAngle = (-second / 60.0) * 2.0 * PI - PI / 2.0
                        val satCenter = Offset(
                            x = center.x + (cos(secAngle) * innerR).toFloat(),
                            y = center.y + (sin(secAngle) * innerR).toFloat()
                        )
                        drawCircle(
                            color = accentSecondary,
                            radius = if (isCompactPreview) 2.dp.toPx() else 2.8.dp.toPx(),
                            center = satCenter
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = displayTime,
                            fontSize = if (isCompactPreview) 21.sp else if (isLandscape) 26.sp else 32.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            fontFamily = FontFamily.SansSerif,
                            letterSpacing = 1.2.sp,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text(
                            text = if (amPmLabel.isNotEmpty()) "$amPmLabel • :$displaySecs" else if (isCompactPreview) ":$displaySecs" else displayDate,
                            fontSize = if (isCompactPreview) 7.5.sp else 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = accentPrimary.copy(alpha = 0.88f),
                            fontFamily = FontFamily.SansSerif,
                            letterSpacing = 1.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            "Neon Horizon" -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = displayTime,
                            fontSize = if (isCompactPreview) 34.sp else if (isLandscape) 44.sp else 54.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            fontFamily = FontFamily.SansSerif,
                            letterSpacing = 2.sp,
                            style = TextStyle(
                                fontFeatureSettings = "tnum",
                                shadow = Shadow(color = accentPrimary.copy(alpha = 0.75f * ambientBreath), blurRadius = 26f)
                            )
                        )
                        if (amPmLabel.isNotEmpty()) {
                            Text(
                                text = amPmLabel,
                                fontSize = if (isCompactPreview) 9.sp else 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = accentPrimary,
                                fontFamily = FontFamily.SansSerif,
                                modifier = Modifier.padding(start = 5.dp, bottom = 6.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .width(if (isCompactPreview) 130.dp else 176.dp)
                            .height(2.5.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color.Transparent, accentPrimary, accentSecondary, accentTertiary, Color.Transparent)
                                ),
                                CircleShape
                            )
                    )
                    if (!isCompactPreview) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "$displayDate • :$displaySecs",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = accentSecondary.copy(alpha = 0.9f),
                            fontFamily = FontFamily.SansSerif,
                            letterSpacing = 1.4.sp
                        )
                    }
                }
            }

            "Retro Wave" -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = displayTime,
                        fontSize = if (isCompactPreview) 36.sp else if (isLandscape) 46.sp else 56.sp,
                        fontWeight = FontWeight.Light,
                        color = accentPrimary,
                        fontFamily = FontFamily.SansSerif,
                        letterSpacing = 4.sp,
                        style = TextStyle(
                            fontFeatureSettings = "tnum",
                            shadow = Shadow(color = accentSecondary.copy(alpha = 0.65f), blurRadius = 22f)
                        )
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    // Synthwave stepped horizon lines
                    val barW = if (isCompactPreview) 128.dp else 172.dp
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(barW)
                                .height(2.dp)
                                .background(Brush.horizontalGradient(listOf(Color.Transparent, accentPrimary, accentSecondary, Color.Transparent)))
                        )
                        Box(
                            modifier = Modifier
                                .width(barW * 0.72f)
                                .height(1.5.dp)
                                .background(Brush.horizontalGradient(listOf(Color.Transparent, accentSecondary.copy(alpha = 0.7f), Color.Transparent)))
                        )
                        Box(
                            modifier = Modifier
                                .width(barW * 0.44f)
                                .height(1.dp)
                                .background(accentPrimary.copy(alpha = 0.45f))
                        )
                    }
                    if (!isCompactPreview) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (amPmLabel.isNotEmpty()) "$displayDate • $amPmLabel" else displayDate,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = accentSecondary.copy(alpha = 0.85f),
                            fontFamily = FontFamily.SansSerif,
                            letterSpacing = 2.sp
                        )
                    }
                }
            }

            else -> { // Pixel Minimal
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = displayTime,
                            fontSize = if (isCompactPreview) 38.sp else if (isLandscape) 50.sp else 62.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White.copy(alpha = 0.94f),
                            fontFamily = FontFamily.SansSerif,
                            letterSpacing = 2.5.sp,
                            style = TextStyle(
                                fontFeatureSettings = "tnum",
                                shadow = Shadow(
                                    color = accentPrimary.copy(alpha = 0.5f * ambientBreath),
                                    blurRadius = 24f
                                )
                            )
                        )
                        Column(
                            modifier = Modifier.padding(start = 5.dp, bottom = if (isCompactPreview) 5.dp else 9.dp),
                            horizontalAlignment = Alignment.Start
                        ) {
                            Text(
                                text = ":$displaySecs",
                                fontSize = if (isCompactPreview) 11.sp else 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = accentPrimary.copy(alpha = 0.9f),
                                fontFamily = FontFamily.SansSerif,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                            if (amPmLabel.isNotEmpty()) {
                                Text(
                                    text = amPmLabel,
                                    fontSize = if (isCompactPreview) 8.sp else 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = accentSecondary.copy(alpha = 0.8f),
                                    fontFamily = FontFamily.SansSerif
                                )
                            }
                        }
                    }
                    if (!isCompactPreview) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .width(44.dp)
                                .height(2.dp)
                                .background(
                                    Brush.horizontalGradient(listOf(accentPrimary, accentSecondary)),
                                    CircleShape
                                )
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = displayDate,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = accentPrimary.copy(alpha = 0.85f),
                            fontFamily = FontFamily.SansSerif,
                            letterSpacing = 1.5.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}
