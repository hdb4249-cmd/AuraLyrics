package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.service.MediaStateHolder
import com.example.ui.theme.VisualThemePreset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun CanvasScreensaver(
    saverType: String,
    theme: VisualThemePreset,
    isDimmedAod: Boolean = false,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = MediaStateHolder.isPlaying.collectAsState().value,
    auraColors: List<Color> = MediaStateHolder.auraColors.collectAsState().value
) {
    if (saverType == "None") return

    val motionState = rememberEffectMotionState(
        primaryColor = theme.primaryColor,
        secondaryColor = theme.secondaryColor,
        auraColors = auraColors,
        isPlaying = isPlaying,
        isAodMode = isDimmedAod
    )

    val saverColorPrimary = if (isDimmedAod) theme.primaryColor.copy(alpha = 0.25f) else theme.primaryColor
    val saverColorSecondary = if (isDimmedAod) Color.DarkGray.copy(alpha = 0.15f) else theme.secondaryColor

    when (saverType) {
        "Neon Audio Waveform" -> AudioWaveformVisualizer(
            modifier = modifier,
            visualizerStyle = WaveformVisualizerStyle.SPECTRUM_WAVE,
            theme = theme,
            isPlaying = isPlaying,
            isDimmedAod = isDimmedAod,
            auraColors = auraColors,
            externalMotionState = motionState
        )
        "Radial Equalizer Pulse" -> AudioWaveformVisualizer(
            modifier = modifier,
            visualizerStyle = WaveformVisualizerStyle.RADIAL_PULSE,
            theme = theme,
            isPlaying = isPlaying,
            isDimmedAod = isDimmedAod,
            auraColors = auraColors,
            externalMotionState = motionState
        )
        "Symmetric Studio Bars" -> AudioWaveformVisualizer(
            modifier = modifier,
            visualizerStyle = WaveformVisualizerStyle.SYMMETRIC_BARS,
            theme = theme,
            isPlaying = isPlaying,
            isDimmedAod = isDimmedAod,
            auraColors = auraColors,
            externalMotionState = motionState
        )
        "Liquid Audio Plasma" -> AudioWaveformVisualizer(
            modifier = modifier,
            visualizerStyle = WaveformVisualizerStyle.LIQUID_PLASMA,
            theme = theme,
            isPlaying = isPlaying,
            isDimmedAod = isDimmedAod,
            auraColors = auraColors,
            externalMotionState = motionState
        )
        "Cyber Warp Grid" -> AudioWaveformVisualizer(
            modifier = modifier,
            visualizerStyle = WaveformVisualizerStyle.CYBER_WARP_GRID,
            theme = theme,
            isPlaying = isPlaying,
            isDimmedAod = isDimmedAod,
            auraColors = auraColors,
            externalMotionState = motionState
        )
        "Purple Aurora Waves" -> AuroraWavesSaver(
            primaryColor = saverColorPrimary,
            secondaryColor = saverColorSecondary,
            isDimmedAod = isDimmedAod,
            modifier = modifier,
            externalMotionState = motionState
        )
        "Retro Starfield" -> StarfieldSaver(
            starColor = saverColorPrimary,
            isDimmedAod = isDimmedAod,
            modifier = modifier,
            externalMotionState = motionState
        )
        "Cyberpunk Matrix Rain" -> MatrixRainSaver(
            primaryColor = saverColorPrimary,
            isDimmedAod = isDimmedAod,
            modifier = modifier,
            externalMotionState = motionState
        )
        "Bokeh Particle Drift" -> BokehDriftSaver(
            primaryColor = saverColorPrimary,
            secondaryColor = saverColorSecondary,
            isDimmedAod = isDimmedAod,
            modifier = modifier,
            externalMotionState = motionState
        )
        "Cosmic Space-Dust Particles" -> SpaceDustSaver(
            primaryColor = saverColorPrimary,
            isDimmedAod = isDimmedAod,
            modifier = modifier,
            externalMotionState = motionState
        )
        "Falling Celestial Comets" -> FallingCometsAmbient(
            primaryColor = saverColorPrimary,
            secondaryColor = saverColorSecondary,
            isAodMode = isDimmedAod,
            modifier = modifier,
            isPlaying = isPlaying,
            auraColors = auraColors,
            externalMotionState = motionState
        )
        "Iridescent Floating Bubbles" -> FloatingBubblesAmbient(
            primaryColor = saverColorPrimary,
            secondaryColor = saverColorSecondary,
            isAodMode = isDimmedAod,
            modifier = modifier,
            isPlaying = isPlaying,
            auraColors = auraColors,
            externalMotionState = motionState
        )
        "Cosmic Star Showers" -> StarShowersAmbient(
            primaryColor = saverColorPrimary,
            secondaryColor = saverColorSecondary,
            isAodMode = isDimmedAod,
            modifier = modifier,
            isPlaying = isPlaying,
            auraColors = auraColors,
            externalMotionState = motionState
        )
        else -> AudioWaveformVisualizer(
            modifier = modifier,
            visualizerStyle = WaveformVisualizerStyle.SPECTRUM_WAVE,
            theme = theme,
            isPlaying = isPlaying,
            isDimmedAod = isDimmedAod,
            auraColors = auraColors,
            externalMotionState = motionState
        )
    }
}

private data class SpaceDustParticle(
    val xRatio: Float,
    val yRatio: Float,
    val radius: Float,
    val orbitRadius: Float,
    val angularSpeed: Float,
    val pulseAngularSpeed: Float,
    val phaseOffset: Float,
    val colorIndex: Int
)

@Composable
fun SpaceDustSaver(
    primaryColor: Color,
    isDimmedAod: Boolean = false,
    modifier: Modifier = Modifier,
    externalMotionState: EffectMotionState? = null
) {
    val motionState = externalMotionState ?: rememberEffectMotionState(
        primaryColor = primaryColor,
        secondaryColor = primaryColor,
        isPlaying = true,
        isAodMode = isDimmedAod
    )

    val dustParticles = remember(isDimmedAod) {
        val rand = Random(303)
        List(if (isDimmedAod) 24 else 42) { idx ->
            SpaceDustParticle(
                xRatio = rand.nextFloat(),
                yRatio = rand.nextFloat(),
                radius = (if (isDimmedAod) 1.5f else 2.0f) + rand.nextFloat() * 3.5f,
                orbitRadius = 22f + rand.nextFloat() * 88f,
                angularSpeed = 0.25f + rand.nextFloat() * 0.45f,
                pulseAngularSpeed = 0.8f + rand.nextFloat() * 1.4f,
                phaseOffset = rand.nextFloat() * 2f * PI.toFloat(),
                colorIndex = idx
            )
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas

        val t = motionState.clockSeconds.value
        val energy = motionState.energyScale.value
        val pulse = motionState.linePulse.value

        dustParticles.forEach { p ->
            val angle = t * p.angularSpeed + p.phaseOffset
            val x = width * p.xRatio + sin(angle) * p.orbitRadius
            val y = height * p.yRatio + cos(angle * 0.85f) * p.orbitRadius

            // Smooth margin reflection/wrap fade so particles never snap across edges
            val finalX = ((x % width) + width) % width
            val finalY = ((y % height) + height) % height
            val marginFadeX = (minOf(finalX, width - finalX) / 36f).coerceIn(0f, 1f)
            val marginFadeY = (minOf(finalY, height - finalY) / 36f).coerceIn(0f, 1f)

            val shimmer = (sin(t * p.pulseAngularSpeed + p.phaseOffset) + 1f) * 0.5f
            val baseAlpha = (0.14f + shimmer * 0.42f) * energy * marginFadeX * marginFadeY * (1f + pulse * 0.25f)
            val opacity = (if (isDimmedAod) baseAlpha * 0.45f else baseAlpha).coerceIn(0f, 0.85f)

            if (opacity > 0.01f) {
                val tint = motionState.colorAt(p.colorIndex)
                val haloR = p.radius * 2.6f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            tint.copy(alpha = opacity),
                            tint.copy(alpha = opacity * 0.2f),
                            Color.Transparent
                        ),
                        center = Offset(finalX, finalY),
                        radius = haloR
                    ),
                    radius = haloR,
                    center = Offset(finalX, finalY),
                    blendMode = if (isDimmedAod) BlendMode.SrcOver else BlendMode.Screen
                )
            }
        }
    }
}

@Composable
fun AuroraWavesSaver(
    primaryColor: Color,
    secondaryColor: Color,
    isDimmedAod: Boolean = false,
    modifier: Modifier = Modifier,
    externalMotionState: EffectMotionState? = null
) {
    val motionState = externalMotionState ?: rememberEffectMotionState(
        primaryColor = primaryColor,
        secondaryColor = secondaryColor,
        isPlaying = true,
        isAodMode = isDimmedAod
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas

        val t = motionState.clockSeconds.value
        val energy = motionState.energyScale.value
        val pulse = motionState.linePulse.value

        val phase1 = phaseFromSeconds(t, 9.0f)
        val phase2 = phaseFromSeconds(t, 13.0f)
        val breath = (1.0f + 0.14f * sin(phaseFromSeconds(t, 4.5f))) * (1f + pulse * 0.16f)

        val segments = 24
        val layers = if (isDimmedAod) 2 else 3
        val yLevels = floatArrayOf(0.46f, 0.56f, 0.64f)

        for (layer in 0 until layers) {
            val baseY = height * yLevels[layer]
            val c1 = motionState.colorAt(layer)
            val c2 = motionState.colorAt(layer + 1)

            fun waveY(nx: Float): Float {
                val sign = if (layer % 2 == 0) 1f else -1f
                return baseY +
                    sin(nx * 3.1f + sign * phase1 + layer * 0.9f) * (72f * breath) +
                    cos(nx * 5.2f - sign * phase2 + layer * 0.5f) * (24f * breath)
            }

            val crestPath = Path()
            val curtainPath = Path()
            var px = 0f
            var py = waveY(0f)
            crestPath.moveTo(px, py)
            curtainPath.moveTo(px, py)

            for (s in 1..segments) {
                val nx = s.toFloat() / segments.toFloat()
                val cx = nx * width
                val cy = waveY(nx)
                val mx = (px + cx) * 0.5f
                val my = (py + cy) * 0.5f
                crestPath.quadraticTo(px, py, mx, my)
                curtainPath.quadraticTo(px, py, mx, my)
                px = cx
                py = cy
            }
            crestPath.lineTo(width, py)
            curtainPath.lineTo(width, py)
            curtainPath.lineTo(width, baseY + 180f)
            curtainPath.lineTo(0f, baseY + 180f)
            curtainPath.close()

            if (!isDimmedAod) {
                drawPath(
                    path = curtainPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            c1.copy(alpha = (0.20f * energy).coerceIn(0f, 1f)),
                            c2.copy(alpha = (0.10f * energy).coerceIn(0f, 1f)),
                            Color.Transparent
                        ),
                        startY = baseY - 90f,
                        endY = baseY + 180f
                    ),
                    blendMode = BlendMode.Screen
                )
            }

            drawPath(
                path = crestPath,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        c1.copy(alpha = ((if (isDimmedAod) 0.16f else 0.42f) * energy * (1f + pulse * 0.25f)).coerceIn(0f, 1f)),
                        c2.copy(alpha = ((if (isDimmedAod) 0.12f else 0.32f) * energy).coerceIn(0f, 1f)),
                        Color.Transparent
                    )
                ),
                style = Stroke(width = if (isDimmedAod) 2.5f else 5.0f, cap = StrokeCap.Round)
            )
        }
    }
}

private data class StarfieldStar(
    val dirX: Float,
    val dirY: Float,
    val cyclesPerSec: Float,
    val phaseOffset: Float,
    val colorIndex: Int
)

@Composable
fun StarfieldSaver(
    starColor: Color,
    isDimmedAod: Boolean = false,
    modifier: Modifier = Modifier,
    externalMotionState: EffectMotionState? = null
) {
    val motionState = externalMotionState ?: rememberEffectMotionState(
        primaryColor = starColor,
        secondaryColor = starColor,
        isPlaying = true,
        isAodMode = isDimmedAod
    )

    val stars = remember(isDimmedAod) {
        val rand = Random(512)
        List(if (isDimmedAod) 32 else 64) { idx ->
            StarfieldStar(
                dirX = rand.nextFloat() * 2f - 1f,
                dirY = rand.nextFloat() * 2f - 1f,
                cyclesPerSec = 0.045f + rand.nextFloat() * 0.065f,
                phaseOffset = rand.nextFloat(),
                colorIndex = idx
            )
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val cx = w / 2f
        val cy = h / 2f

        val t = motionState.clockSeconds.value
        val energy = motionState.energyScale.value
        val pulse = motionState.linePulse.value

        stars.forEach { star ->
            val d = (t * star.cyclesPerSec + star.phaseOffset) % 1f
            // Cubic depth acceleration gives natural 3D warp perspective
            val warp = d * d
            val prevWarp = ((d - 0.035f).coerceAtLeast(0f)).let { it * it }

            val px = cx + star.dirX * warp * w * 0.72f
            val py = cy + star.dirY * warp * h * 0.72f
            val tx = cx + star.dirX * prevWarp * w * 0.72f
            val ty = cy + star.dirY * prevWarp * h * 0.72f

            val fadeIn = (d / 0.15f).coerceIn(0f, 1f)
            val fadeOut = ((1f - d) / 0.12f).coerceIn(0f, 1f)
            val baseAlpha = fadeIn * fadeOut * (0.25f + d * 0.60f) * energy * (1f + pulse * 0.22f)
            val alpha = (if (isDimmedAod) baseAlpha * 0.38f else baseAlpha).coerceIn(0f, 0.9f)

            if (alpha > 0.01f && px in -20f..(w + 20f) && py in -20f..(h + 20f)) {
                val color = motionState.colorAt(star.colorIndex)
                val radius = 1.0f + warp * (if (isDimmedAod) 3.5f else 5.5f)
                if (!isDimmedAod && warp > 0.15f) {
                    drawLine(
                        color = color.copy(alpha = alpha * 0.45f),
                        start = Offset(tx, ty),
                        end = Offset(px, py),
                        strokeWidth = radius * 0.9f,
                        cap = StrokeCap.Round
                    )
                }
                drawCircle(
                    color = Color.White.copy(alpha = alpha),
                    radius = radius,
                    center = Offset(px, py)
                )
            }
        }
    }
}

private data class MatrixStream(
    val cyclesPerSec: Float,
    val phaseOffset: Float,
    val colorIndex: Int
)

@Composable
fun MatrixRainSaver(
    primaryColor: Color,
    isDimmedAod: Boolean = false,
    modifier: Modifier = Modifier,
    externalMotionState: EffectMotionState? = null
) {
    val motionState = externalMotionState ?: rememberEffectMotionState(
        primaryColor = primaryColor,
        secondaryColor = primaryColor,
        isPlaying = true,
        isAodMode = isDimmedAod
    )

    val columnsCount = if (isDimmedAod) 14 else 22
    val streams = remember(columnsCount) {
        val rand = Random(808)
        List(columnsCount) { idx ->
            MatrixStream(
                cyclesPerSec = 0.14f + rand.nextFloat() * 0.18f,
                phaseOffset = rand.nextFloat(),
                colorIndex = idx
            )
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas

        val t = motionState.clockSeconds.value
        val energy = motionState.energyScale.value
        val pulse = motionState.linePulse.value
        val trailSegments = if (isDimmedAod) 6 else 9

        streams.forEachIndexed { i, stream ->
            val x = (width / columnsCount) * i + (width / columnsCount * 0.5f)
            val progress = (t * stream.cyclesPerSec + stream.phaseOffset) % 1f
            val trailHeight = trailSegments * 26f
            val headY = progress * (height + trailHeight)
            val tint = motionState.colorAt(stream.colorIndex)

            for (segment in 0 until trailSegments) {
                val segY = headY - (segment * 26f)
                if (segY in -12f..(height + 12f)) {
                    val tailDecay = (trailSegments - segment).toFloat() / trailSegments
                    val alpha = tailDecay * tailDecay * (if (isDimmedAod) 0.22f else 0.48f) * energy * (1f + pulse * 0.20f)
                    val segColor = if (segment == 0) Color.White else tint
                    drawCircle(
                        color = segColor.copy(alpha = alpha.coerceIn(0f, 0.9f)),
                        radius = if (segment == 0) 4.2f else 2.6f,
                        center = Offset(x, segY)
                    )
                }
            }
        }
    }
}

private data class BokehParticle(
    val xRatio: Float,
    val phaseOffset: Float,
    val radius: Float,
    val cyclesPerSec: Float,
    val swayAmp: Float,
    val depth: Float,
    val colorIndex: Int,
    val opacity: Float
)

@Composable
fun BokehDriftSaver(
    primaryColor: Color,
    secondaryColor: Color,
    isDimmedAod: Boolean = false,
    modifier: Modifier = Modifier,
    externalMotionState: EffectMotionState? = null
) {
    val motionState = externalMotionState ?: rememberEffectMotionState(
        primaryColor = primaryColor,
        secondaryColor = secondaryColor,
        isPlaying = true,
        isAodMode = isDimmedAod
    )

    val particles = remember(isDimmedAod) {
        val rand = Random(404)
        List(if (isDimmedAod) 10 else 20) { idx ->
            val depth = 0.55f + (idx % 3) * 0.24f
            BokehParticle(
                xRatio = rand.nextFloat(),
                phaseOffset = rand.nextFloat(),
                radius = (26f + rand.nextFloat() * 56f) * depth,
                cyclesPerSec = (0.018f + rand.nextFloat() * 0.025f) * depth,
                swayAmp = 14f + rand.nextFloat() * 18f,
                depth = depth,
                colorIndex = idx,
                opacity = 0.14f + rand.nextFloat() * 0.22f
            )
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas

        val t = motionState.clockSeconds.value
        val energy = motionState.energyScale.value
        val pulse = motionState.linePulse.value

        particles.forEach { p ->
            val localProgress = (t * p.cyclesPerSec + p.phaseOffset) % 1f
            val r = (p.radius * (1f + pulse * 0.06f)).coerceAtLeast(1f)
            val yPos = (height + r * 2f) - localProgress * (height + r * 4f)
            val xPos = width * p.xRatio + sin(t * 0.45f + p.phaseOffset * 6.28f) * p.swayAmp

            val env = when {
                localProgress < 0.14f -> localProgress / 0.14f
                localProgress > 0.86f -> (1f - localProgress) / 0.14f
                else -> 1f
            }.coerceIn(0f, 1f)
            val alpha = p.opacity * env * energy * (if (isDimmedAod) 0.35f else 1.0f)

            if (alpha > 0.008f) {
                val tint = motionState.colorAt(p.colorIndex)
                val center = Offset(xPos, yPos)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            tint.copy(alpha = (alpha * 0.72f).coerceIn(0f, 1f)),
                            tint.copy(alpha = (alpha * 0.32f).coerceIn(0f, 1f)),
                            Color.Transparent
                        ),
                        center = center,
                        radius = r
                    ),
                    radius = r,
                    center = center,
                    blendMode = if (isDimmedAod) BlendMode.SrcOver else BlendMode.Screen
                )
            }
        }
    }
}
