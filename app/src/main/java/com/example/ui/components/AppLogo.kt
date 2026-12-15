package com.example.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Custom color-graded Logo for "AuraLyrics", featuring the multi-color theme
 * and luminous color framing with Cyan, Electric Blue, Neon Purple, and Hot Pink.
 */
@Composable
fun AppLogoIcon(
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    showGlow: Boolean = true,
    framed: Boolean = false
) {
    val cyanColor = Color(0xFF00F2FE)
    val electricBlue = Color(0xFF4FACFE)
    val neonPurple = Color(0xFF7F00FF)
    val hotPink = Color(0xFFFF007F)


    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        if (showGlow) {
            Box(
                modifier = Modifier
                    .size(size * 1.15f)
                    .background(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                cyanColor.copy(alpha = 0.42f),
                                neonPurple.copy(alpha = 0.24f),
                                neonPurple.copy(alpha = 0.08f),
                                Color.Transparent
                            )
                        ),
                        shape = CircleShape
                    )
            )
        }

        Canvas(modifier = Modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height

            // 0. Borderless clean glyph - no circular border


            // 1. Left frequency bars (Cyan to Blue)
            val leftBarBrush = Brush.horizontalGradient(
                colors = listOf(cyanColor, electricBlue),
                startX = w * 0.25f,
                endX = w * 0.55f
            )
            val barStroke = Stroke(width = w * 0.032f, cap = StrokeCap.Round)

            drawLine(
                brush = leftBarBrush,
                start = Offset(w * 0.28f, h * 0.32f),
                end = Offset(w * 0.56f, h * 0.32f),
                strokeWidth = barStroke.width,
                cap = StrokeCap.Round
            )
            drawLine(
                brush = leftBarBrush,
                start = Offset(w * 0.36f, h * 0.42f),
                end = Offset(w * 0.54f, h * 0.42f),
                strokeWidth = barStroke.width,
                cap = StrokeCap.Round
            )
            drawLine(
                brush = leftBarBrush,
                start = Offset(w * 0.43f, h * 0.52f),
                end = Offset(w * 0.53f, h * 0.52f),
                strokeWidth = barStroke.width,
                cap = StrokeCap.Round
            )

            // 2. Right frequency bars (Purple to Pink)
            val rightBarBrush = Brush.horizontalGradient(
                colors = listOf(neonPurple, hotPink),
                startX = w * 0.58f,
                endX = w * 0.80f
            )

            drawLine(
                brush = rightBarBrush,
                start = Offset(w * 0.58f, h * 0.26f),
                end = Offset(w * 0.78f, h * 0.26f),
                strokeWidth = barStroke.width,
                cap = StrokeCap.Round
            )
            drawLine(
                brush = rightBarBrush,
                start = Offset(w * 0.58f, h * 0.36f),
                end = Offset(w * 0.78f, h * 0.36f),
                strokeWidth = barStroke.width,
                cap = StrokeCap.Round
            )
            drawLine(
                brush = rightBarBrush,
                start = Offset(w * 0.58f, h * 0.46f),
                end = Offset(w * 0.78f, h * 0.46f),
                strokeWidth = barStroke.width,
                cap = StrokeCap.Round
            )

            // 3. Main central dynamic soundwave S-curve
            val curvePath = Path().apply {
                moveTo(w * 0.18f, h * 0.74f)
                cubicTo(
                    w * 0.24f, h * 0.74f,
                    w * 0.26f, h * 0.62f,
                    w * 0.32f, h * 0.62f
                )
                cubicTo(
                    w * 0.38f, h * 0.62f,
                    w * 0.40f, h * 0.78f,
                    w * 0.48f, h * 0.78f
                )
                cubicTo(
                    w * 0.56f, h * 0.78f,
                    w * 0.54f, h * 0.32f,
                    w * 0.70f, h * 0.20f
                )
            }

            val curveBrush = Brush.linearGradient(
                colors = listOf(cyanColor, electricBlue, neonPurple, hotPink),
                start = Offset(w * 0.18f, h * 0.74f),
                end = Offset(w * 0.70f, h * 0.20f)
            )

            drawPath(
                path = curvePath,
                brush = curveBrush,
                style = Stroke(width = w * 0.045f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

/**
 * Renders the complete "Lyrics Sync" branding with framed logo mark + typography.
 * Matches Screenshot_20261023_160126_AuraLyrics_b6eb6340.jpg.
 */
@Composable
fun AppLogoHeader(
    modifier: Modifier = Modifier,
    isVertical: Boolean = false,
    iconSize: Dp = 34.dp,
    textSize: Int = 16
) {
    if (isVertical) {
        Column(
            modifier = modifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            AppLogoIcon(size = iconSize, framed = false)
            Spacer(modifier = Modifier.height(6.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Aura",
                    fontSize = textSize.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    letterSpacing = 0.5.sp
                )
                Text(
                    text = "Lyrics",
                    fontSize = textSize.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF00E5FF),
                    letterSpacing = 1.sp
                )
            }
        }
    } else {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            AppLogoIcon(size = iconSize, framed = false)
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    text = "Aura",
                    fontSize = textSize.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    lineHeight = (textSize * 1.1).sp
                )
                Text(
                    text = "Lyrics",
                    fontSize = textSize.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF00E5FF),
                    letterSpacing = 1.sp,
                    lineHeight = (textSize * 1.0).sp
                )
            }
        }
    }
}

/**
 * Animated Logo composable for the Boot-Up Splash Screen.
 * Uses Compose [Animatable] properties for path drawing, spring frequency bar expansions,
 * and glowing scale pulses.
 */
@Composable
fun AnimatedAppLogo(
    modifier: Modifier = Modifier,
    onAnimationComplete: () -> Unit = {}
) {
    val cyanColor = Color(0xFF00F2FE)
    val electricBlue = Color(0xFF4FACFE)
    val neonPurple = Color(0xFF7F00FF)
    val hotPink = Color(0xFFFF007F)

    // Animatable properties
    val auraScale = remember { Animatable(0.4f) }
    val auraAlpha = remember { Animatable(0f) }
    val pathProgress = remember { Animatable(0f) }
    val barScale = remember { Animatable(0f) }
    val titleAlpha = remember { Animatable(0f) }
    val titleScale = remember { Animatable(0.85f) }

    LaunchedEffect(Unit) {
        // 1. Ambient aura glow pulse
        launch {
            auraAlpha.animateTo(0.8f, animationSpec = tween(800, easing = LinearOutSlowInEasing))
            auraScale.animateTo(
                targetValue = 1.2f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1800, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                )
            )
        }

        // 2. Main soundwave curve path draw
        pathProgress.animateTo(
            targetValue = 1.0f,
            animationSpec = tween(900, easing = FastOutSlowInEasing)
        )

        // 3. Frequency bars spring expansion
        barScale.animateTo(
            targetValue = 1.0f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        )

        // 4. Title fade & scale in
        delay(150)
        launch {
            titleAlpha.animateTo(1.0f, animationSpec = tween(500))
        }
        titleScale.animateTo(
            targetValue = 1.0f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessLow
            )
        )

        // Notify completion after splash duration
        delay(1000)
        onAnimationComplete()
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier.size(160.dp),
            contentAlignment = Alignment.Center
        ) {
            // Ambient Aura (smooth multi-stop radial gradient without offscreen GPU blur stall)
            Box(
                modifier = Modifier
                    .size(160.dp)
                    .scale(auraScale.value)
                    .alpha(auraAlpha.value)
                    .background(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                cyanColor.copy(alpha = 0.48f),
                                neonPurple.copy(alpha = 0.30f),
                                neonPurple.copy(alpha = 0.10f),
                                Color.Transparent
                            )
                        ),
                        shape = CircleShape
                    )
            )

            // Animated Canvas Logo
            Canvas(modifier = Modifier.size(140.dp)) {
                val w = size.width
                val h = size.height
                val progress = pathProgress.value
                val bars = barScale.value

                // Left Frequency Bars
                if (bars > 0f) {
                    val leftBarBrush = Brush.horizontalGradient(
                        colors = listOf(cyanColor, electricBlue),
                        startX = w * 0.25f,
                        endX = w * 0.55f
                    )
                    val barWidth = w * 0.035f

                    drawLine(
                        brush = leftBarBrush,
                        start = Offset(w * 0.28f, h * 0.32f),
                        end = Offset(w * 0.28f + (w * 0.28f * bars), h * 0.32f),
                        strokeWidth = barWidth,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        brush = leftBarBrush,
                        start = Offset(w * 0.36f, h * 0.42f),
                        end = Offset(w * 0.36f + (w * 0.18f * bars), h * 0.42f),
                        strokeWidth = barWidth,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        brush = leftBarBrush,
                        start = Offset(w * 0.43f, h * 0.52f),
                        end = Offset(w * 0.43f + (w * 0.10f * bars), h * 0.52f),
                        strokeWidth = barWidth,
                        cap = StrokeCap.Round
                    )
                }

                // Right Frequency Bars
                if (bars > 0f) {
                    val rightBarBrush = Brush.horizontalGradient(
                        colors = listOf(neonPurple, hotPink),
                        startX = w * 0.58f,
                        endX = w * 0.80f
                    )
                    val barWidth = w * 0.035f

                    drawLine(
                        brush = rightBarBrush,
                        start = Offset(w * 0.58f, h * 0.26f),
                        end = Offset(w * 0.58f + (w * 0.20f * bars), h * 0.26f),
                        strokeWidth = barWidth,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        brush = rightBarBrush,
                        start = Offset(w * 0.58f, h * 0.36f),
                        end = Offset(w * 0.58f + (w * 0.20f * bars), h * 0.36f),
                        strokeWidth = barWidth,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        brush = rightBarBrush,
                        start = Offset(w * 0.58f, h * 0.46f),
                        end = Offset(w * 0.58f + (w * 0.20f * bars), h * 0.46f),
                        strokeWidth = barWidth,
                        cap = StrokeCap.Round
                    )
                }

                // Central Dynamic Soundwave S-Curve Path with path progress
                if (progress > 0f) {
                    val fullCurvePath = Path().apply {
                        moveTo(w * 0.18f, h * 0.74f)
                        cubicTo(
                            w * 0.24f, h * 0.74f,
                            w * 0.26f, h * 0.62f,
                            w * 0.32f, h * 0.62f
                        )
                        cubicTo(
                            w * 0.38f, h * 0.62f,
                            w * 0.40f, h * 0.78f,
                            w * 0.48f, h * 0.78f
                        )
                        cubicTo(
                            w * 0.56f, h * 0.78f,
                            w * 0.54f, h * 0.32f,
                            w * 0.70f, h * 0.20f
                        )
                    }

                    val pathMeasure = PathMeasure()
                    pathMeasure.setPath(fullCurvePath, false)
                    val partialPath = Path()
                    pathMeasure.getSegment(0f, pathMeasure.length * progress, partialPath, true)

                    val curveBrush = Brush.linearGradient(
                        colors = listOf(cyanColor, electricBlue, neonPurple, hotPink),
                        start = Offset(w * 0.18f, h * 0.74f),
                        end = Offset(w * 0.70f, h * 0.20f)
                    )

                    drawPath(
                        path = partialPath,
                        brush = curveBrush,
                        style = Stroke(width = w * 0.048f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Title Typography with Scale & Alpha animation
        Column(
            modifier = Modifier
                .alpha(titleAlpha.value)
                .scale(titleScale.value),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "AURALYRICS",
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                letterSpacing = 4.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "REAL-TIME MEDIA LYRICS ENGINE",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = cyanColor.copy(alpha = 0.85f),
                letterSpacing = 2.sp
            )
        }
    }
}
