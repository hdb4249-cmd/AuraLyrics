package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Animated real-time Canvas backdrop rendering the 5 Karaoke Stage Themes
 * using monotonic frame-delta timing, play/pause velocity inertia,
 * lyric-transition bloom pulses, and organic petal/ribbon geometry.
 */
@Composable
fun KaraokeStageCanvas(
    theme: KaraokeStageTheme,
    isPlaying: Boolean,
    dynamicPrimary: Color = Color.Unspecified,
    dynamicSecondary: Color = Color.Unspecified,
    auraColors: List<Color> = emptyList(),
    modifier: Modifier = Modifier
) {
    val resolvedPrimary = if (dynamicPrimary != Color.Unspecified) dynamicPrimary else theme.stageCrimson
    val resolvedSecondary = if (dynamicSecondary != Color.Unspecified) dynamicSecondary else theme.dominantHues.last()

    val motionState = rememberEffectMotionState(
        primaryColor = resolvedPrimary,
        secondaryColor = resolvedSecondary,
        auraColors = auraColors,
        isPlaying = isPlaying,
        isAodMode = false
    )

    val blossomPetals = remember {
        val rand = Random(505)
        List(28) { idx ->
            StagePetalSpec(
                xRatio = rand.nextFloat(),
                cyclesPerSec = 0.045f + (idx % 7) * 0.011f,
                phaseOffset = rand.nextFloat(),
                size = 11f + (idx % 4) * 3.5f,
                swayAmp = 28f + rand.nextFloat() * 24f,
                tumbleFreq = 1.4f + rand.nextFloat() * 1.4f,
                colorIndex = idx
            )
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val t = motionState.clockSeconds.value
        val energy = motionState.energyScale.value
        val linePulse = motionState.linePulse.value
        val pulse = (1.0f + 0.12f * sin(phaseFromSeconds(t, 2.4f))) * (1f + linePulse * 0.08f)

        val primaryStop = motionState.colorAt(0)
        val secondaryStop = motionState.colorAt(1)
        val tertiaryStop = motionState.colorAt(2)

        // 1. Rich deep Album-Tinted Stage Gradient Base
        val topHue = if (dynamicPrimary != Color.Unspecified) {
            Color(
                red = (primaryStop.red * 0.22f).coerceIn(0.03f, 0.35f),
                green = (primaryStop.green * 0.20f).coerceIn(0.03f, 0.32f),
                blue = (primaryStop.blue * 0.26f).coerceIn(0.04f, 0.40f),
                alpha = 1f
            )
        } else {
            theme.dominantHues[0]
        }

        val midHue = if (dynamicPrimary != Color.Unspecified) {
            Color(
                red = (primaryStop.red * 0.40f + theme.stageCrimson.red * 0.22f).coerceIn(0.05f, 0.65f),
                green = (primaryStop.green * 0.36f + theme.stageCrimson.green * 0.18f).coerceIn(0.04f, 0.55f),
                blue = (primaryStop.blue * 0.44f + theme.stageCrimson.blue * 0.22f).coerceIn(0.05f, 0.65f),
                alpha = 0.92f
            )
        } else {
            theme.stageCrimson.copy(alpha = 0.85f)
        }

        val bottomHue = if (dynamicSecondary != Color.Unspecified) {
            Color(
                red = (secondaryStop.red * 0.28f).coerceIn(0.03f, 0.42f),
                green = (secondaryStop.green * 0.25f).coerceIn(0.03f, 0.38f),
                blue = (secondaryStop.blue * 0.32f).coerceIn(0.04f, 0.48f),
                alpha = 0.96f
            )
        } else {
            theme.dominantHues.last().copy(alpha = 0.95f)
        }

        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(topHue, midHue, bottomHue),
                startY = 0f,
                endY = h
            )
        )

        // Multi-orb dynamic album aura radial spotlight
        if (dynamicPrimary != Color.Unspecified) {
            val orb1Center = Offset(
                w * 0.32f + sin(phaseFromSeconds(t, 18f)) * (w * 0.16f),
                h * 0.28f + cos(phaseFromSeconds(t, 24f)) * (h * 0.08f)
            )
            val orb2Center = Offset(
                w * 0.68f + cos(phaseFromSeconds(t, 20f)) * (w * 0.14f),
                h * 0.66f + sin(phaseFromSeconds(t, 16f)) * (h * 0.08f)
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryStop.copy(alpha = (0.26f * pulse * energy).coerceIn(0f, 1f)),
                        tertiaryStop.copy(alpha = (0.11f * energy).coerceIn(0f, 1f)),
                        Color.Transparent
                    ),
                    center = orb1Center,
                    radius = w * 0.78f
                ),
                radius = w * 0.78f,
                center = orb1Center,
                blendMode = BlendMode.Screen
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        secondaryStop.copy(alpha = (0.20f * energy * (1f + linePulse * 0.25f)).coerceIn(0f, 1f)),
                        Color.Transparent
                    ),
                    center = orb2Center,
                    radius = w * 0.65f
                ),
                radius = w * 0.65f,
                center = orb2Center,
                blendMode = BlendMode.Screen
            )
        }

        when (theme) {
            KaraokeStageTheme.GALAXY_SHOOTING_STARS -> {
                drawGalaxyShootingStars(w, h, t, pulse, energy, linePulse, primaryStop, secondaryStop)
            }
            KaraokeStageTheme.BLOSSOM_PARK_FLOWERS -> {
                drawBlossomParkFlowers(w, h, t, pulse, energy, linePulse, blossomPetals, primaryStop, secondaryStop)
            }
            KaraokeStageTheme.SUNSET_PASTEL_BREEZE -> {
                drawSunsetPastelBreeze(w, h, t, pulse, energy, primaryStop, secondaryStop)
            }
            KaraokeStageTheme.RETRO_VINYL_DREAM -> {
                drawRetroVinylDream(w, h, t, pulse, energy, primaryStop, secondaryStop)
            }
            KaraokeStageTheme.NEON_CYBER_ARENA -> {
                drawNeonCyberArena(w, h, t, pulse, energy, primaryStop, secondaryStop)
            }
        }
    }
}

private data class StagePetalSpec(
    val xRatio: Float,
    val cyclesPerSec: Float,
    val phaseOffset: Float,
    val size: Float,
    val swayAmp: Float,
    val tumbleFreq: Float,
    val colorIndex: Int
)

private fun DrawScope.drawGalaxyShootingStars(
    w: Float,
    h: Float,
    t: Float,
    pulse: Float,
    energy: Float,
    linePulse: Float,
    accentColor: Color,
    secondaryColor: Color
) {
    val starCount = 46
    for (i in 0 until starCount) {
        val seed = i * 739391
        val sx = (seed % 10000) / 10000f * w
        val sy = ((seed / 10000) % 10000) / 10000f * h
        val baseAlpha = (sin(t * 1.6f + i * 0.9f) + 1f) * 0.5f
        val starRadius = (if (i % 5 == 0) 2.2f else 1.2f) * (1f + linePulse * 0.25f)

        drawCircle(
            color = Color.White.copy(alpha = ((0.18f + 0.62f * baseAlpha) * energy).coerceIn(0f, 1f)),
            radius = starRadius,
            center = Offset(sx, sy)
        )
    }

    val meteorCount = 3
    for (m in 0 until meteorCount) {
        val cyclesPerSec = 0.14f + m * 0.045f
        val progress = ((t * cyclesPerSec + m * 0.33f) % 1.4f)
        if (progress in 0f..1f) {
            val env = sin(progress * PI.toFloat()).coerceIn(0f, 1f)
            val startX = (w * 0.10f) + progress * (w * 0.85f)
            val startY = (h * 0.06f) + progress * (h * 0.58f)
            val tailLen = 96f + m * 32f

            val endX = startX - tailLen * 0.866f
            val endY = startY - tailLen * 0.5f

            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = env * energy),
                        accentColor.copy(alpha = env * 0.7f * energy),
                        Color.Transparent
                    ),
                    start = Offset(startX, startY),
                    end = Offset(endX, endY)
                ),
                start = Offset(startX, startY),
                end = Offset(endX, endY),
                strokeWidth = 2.6f,
                cap = StrokeCap.Round
            )

            drawCircle(
                color = Color.White.copy(alpha = env * energy),
                radius = 3.5f,
                center = Offset(startX, startY)
            )
        }
    }

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                accentColor.copy(alpha = (0.20f * pulse * energy).coerceIn(0f, 1f)),
                secondaryColor.copy(alpha = (0.08f * energy).coerceIn(0f, 1f)),
                Color.Transparent
            ),
            center = Offset(w * 0.7f, h * 0.3f),
            radius = w * 0.6f
        ),
        radius = w * 0.6f,
        center = Offset(w * 0.7f, h * 0.3f),
        blendMode = BlendMode.Screen
    )
}

private fun DrawScope.drawBlossomParkFlowers(
    w: Float,
    h: Float,
    t: Float,
    pulse: Float,
    energy: Float,
    linePulse: Float,
    petals: List<StagePetalSpec>,
    accentPrimary: Color,
    accentSecondary: Color
) {
    // Organic curved teardrop sakura petal path reusable per petal
    val petalPath = Path()

    petals.forEach { p ->
        val progress = (t * p.cyclesPerSec + p.phaseOffset) % 1f
        val py = -30f + progress * (h + 60f)
        val sway = sin(t * 1.15f + p.phaseOffset * 6.28f) * p.swayAmp
        val px = (w * p.xRatio + sway).coerceIn(-16f, w + 16f)

        val env = when {
            progress < 0.10f -> progress / 0.10f
            progress > 0.88f -> (1f - progress) / 0.12f
            else -> 1f
        }.coerceIn(0f, 1f)

        val petalColor = if (p.colorIndex % 3 == 0) accentPrimary else accentSecondary
        val alpha = (0.48f * env * energy * (1f + linePulse * 0.2f)).coerceIn(0f, 0.85f)

        val tiltDeg = sin(t * p.tumbleFreq + p.phaseOffset * 9f) * 38f
        val flutterScaleY = 0.55f + 0.45f * cos(t * p.tumbleFreq * 0.8f + p.phaseOffset * 5f)
        val rx = p.size * 0.5f
        val ry = p.size * 0.34f

        petalPath.reset()
        petalPath.moveTo(0f, -ry)
        petalPath.cubicTo(rx * 1.1f, -ry * 0.5f, rx * 0.9f, ry * 0.9f, 0f, ry)
        petalPath.cubicTo(-rx * 0.9f, ry * 0.9f, -rx * 1.1f, -ry * 0.5f, 0f, -ry)
        petalPath.close()

        rotate(degrees = tiltDeg, pivot = Offset(px, py)) {
            scale(scaleX = 1f, scaleY = flutterScaleY, pivot = Offset(px, py)) {
                petalPath.translate(Offset(px, py))
                drawPath(
                    path = petalPath,
                    color = petalColor.copy(alpha = alpha)
                )
            }
        }
    }

    // Warm Firefly Orbs with smooth radial glow
    val fireflyCount = 12
    for (f in 0 until fireflyCount) {
        val p = f * 1.37f
        val fx = w * (0.15f + 0.70f * ((f * 0.29f) % 1f)) + sin(t * 0.45f + p) * 55f
        val fy = h * (0.35f + 0.50f * ((f * 0.41f) % 1f)) + cos(t * 0.38f + p) * 42f
        val glow = (sin(t * 1.8f + p) + 1f) * 0.5f * energy

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentPrimary.copy(alpha = (0.28f * glow * pulse).coerceIn(0f, 1f)),
                    Color.Transparent
                ),
                center = Offset(fx, fy),
                radius = 18f * pulse
            ),
            radius = 18f * pulse,
            center = Offset(fx, fy),
            blendMode = BlendMode.Screen
        )
        drawCircle(
            color = accentSecondary.copy(alpha = (0.78f * glow).coerceIn(0f, 1f)),
            radius = 3.2f,
            center = Offset(fx, fy)
        )
    }
}

private fun DrawScope.drawSunsetPastelBreeze(
    w: Float,
    h: Float,
    t: Float,
    pulse: Float,
    energy: Float,
    accentPrimary: Color,
    accentSecondary: Color
) {
    val bokehCount = 14
    for (b in 0 until bokehCount) {
        val bx = w * (0.10f + 0.80f * ((b * 0.37f) % 1f)) + cos(t * 0.22f + b) * 28f
        val by = h * (0.12f + 0.72f * ((b * 0.23f) % 1f)) + sin(t * 0.28f + b) * 38f
        val radius = 28f + (b % 5) * 18f
        val alpha = ((0.10f + 0.12f * ((sin(t * 0.8f + b) + 1f) * 0.5f)) * pulse * energy).coerceIn(0f, 0.45f)

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentPrimary.copy(alpha = alpha),
                    accentSecondary.copy(alpha = alpha * 0.45f),
                    Color.Transparent
                ),
                center = Offset(bx, by),
                radius = radius
            ),
            radius = radius,
            center = Offset(bx, by),
            blendMode = BlendMode.Screen
        )
    }

    // Smooth quadratic Bezier horizon mist ribbons
    val segments = 18
    for (wIdx in 0 until 3) {
        val yBase = h * (0.74f + wIdx * 0.08f)
        fun evalY(nx: Float): Float = yBase + sin(nx * 5.2f + t * 0.45f + wIdx * 1.1f) * 18f

        val path = Path()
        var px = 0f
        var py = evalY(0f)
        path.moveTo(px, py)
        for (s in 1..segments) {
            val nx = s.toFloat() / segments.toFloat()
            val cx = nx * w
            val cy = evalY(nx)
            path.quadraticTo(px, py, (px + cx) * 0.5f, (py + cy) * 0.5f)
            px = cx
            py = cy
        }
        path.lineTo(w, py)

        drawPath(
            path = path,
            color = accentPrimary.copy(alpha = (0.18f * energy).coerceIn(0f, 1f)),
            style = Stroke(width = 3.2f, cap = StrokeCap.Round)
        )
    }
}

private fun DrawScope.drawRetroVinylDream(
    w: Float,
    h: Float,
    t: Float,
    pulse: Float,
    energy: Float,
    accentPrimary: Color,
    accentSecondary: Color
) {
    val cx = w * 0.5f
    val cy = h * 0.38f

    val ringCount = 8
    for (r in 1..ringCount) {
        val radius = (r * 22f) * pulse
        val ringAlpha = (if (r % 2 == 0) 0.20f else 0.10f) * energy

        drawCircle(
            color = accentPrimary.copy(alpha = ringAlpha.coerceIn(0f, 1f)),
            radius = radius,
            center = Offset(cx, cy),
            style = Stroke(width = 1.6f)
        )
    }

    // Rotating vinyl specular light reflection sweep
    val sheenAngle = (t * 28f) % 360f
    drawArc(
        color = accentSecondary.copy(alpha = (0.24f * energy).coerceIn(0f, 1f)),
        startAngle = sheenAngle,
        sweepAngle = 42f,
        useCenter = false,
        topLeft = Offset(cx - 140f, cy - 140f),
        size = androidx.compose.ui.geometry.Size(280f, 280f),
        style = Stroke(width = 3.5f, cap = StrokeCap.Round)
    )

    // Continuous rising musical stardust
    val noteCount = 9
    for (n in 0 until noteCount) {
        val progress = (t * 0.08f + n.toFloat() / noteCount) % 1f
        val nx = w * (0.15f + 0.70f * ((n * 0.37f) % 1f)) + sin(t * 0.9f + n) * 28f
        val ny = h * 0.85f - progress * (h * 0.68f)
        val env = sin(progress * PI.toFloat()).coerceIn(0f, 1f)
        val alpha = (0.65f * env * energy).coerceIn(0f, 0.9f)

        drawCircle(
            color = accentPrimary.copy(alpha = alpha),
            radius = 2.8f,
            center = Offset(nx, ny)
        )
        drawLine(
            color = accentPrimary.copy(alpha = alpha * 0.7f),
            start = Offset(nx - 7f, ny),
            end = Offset(nx + 7f, ny),
            strokeWidth = 1f
        )
        drawLine(
            color = accentPrimary.copy(alpha = alpha * 0.7f),
            start = Offset(nx, ny - 7f),
            end = Offset(nx, ny + 7f),
            strokeWidth = 1f
        )
    }
}

private fun DrawScope.drawNeonCyberArena(
    w: Float,
    h: Float,
    t: Float,
    pulse: Float,
    energy: Float,
    accentPrimary: Color,
    accentSecondary: Color
) {
    val horizonY = h * 0.58f
    val gridLines = 11

    // Smoothly receding horizontal grid lines toward viewer
    val scrollOffset = (t * 0.38f) % 1f
    for (i in 0 until gridLines) {
        val fraction = ((i.toFloat() / gridLines) + scrollOffset) % 1f
        val y = horizonY + (h - horizonY) * (fraction * fraction)
        val lineAlpha = (sin(fraction * PI.toFloat()) * 0.32f * pulse * energy).coerceIn(0f, 0.8f)

        drawLine(
            color = accentPrimary.copy(alpha = lineAlpha),
            start = Offset(0f, y),
            end = Offset(w, y),
            strokeWidth = 1.2f + fraction * 1.6f
        )
    }

    val vanishingX = w * 0.5f
    val rayCount = 12
    for (r in 0..rayCount) {
        val targetX = (w / rayCount) * r
        drawLine(
            color = accentSecondary.copy(alpha = (0.22f * pulse * energy).coerceIn(0f, 1f)),
            start = Offset(vanishingX, horizonY),
            end = Offset(targetX, h),
            strokeWidth = 1.5f
        )
    }

    // Sweeping Volumetric Laser Beams
    val sweepAngle = sin(t * 1.15f) * (w * 0.25f)
    drawLine(
        brush = Brush.linearGradient(
            colors = listOf(accentPrimary.copy(alpha = (0.62f * pulse * energy).coerceIn(0f, 1f)), Color.Transparent),
            start = Offset(w * 0.1f, 0f),
            end = Offset(w * 0.5f + sweepAngle, horizonY)
        ),
        start = Offset(w * 0.1f, 0f),
        end = Offset(w * 0.5f + sweepAngle, horizonY),
        strokeWidth = 3f,
        cap = StrokeCap.Round
    )

    drawLine(
        brush = Brush.linearGradient(
            colors = listOf(accentSecondary.copy(alpha = (0.62f * pulse * energy).coerceIn(0f, 1f)), Color.Transparent),
            start = Offset(w * 0.9f, 0f),
            end = Offset(w * 0.5f - sweepAngle, horizonY)
        ),
        start = Offset(w * 0.9f, 0f),
        end = Offset(w * 0.5f - sweepAngle, horizonY),
        strokeWidth = 3f,
        cap = StrokeCap.Round
    )
}
