package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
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
    auraColors: List<Color> = emptyList(),
    pixelShiftOffset: androidx.compose.ui.unit.IntOffset = androidx.compose.ui.unit.IntOffset.Zero,
    activeLineIndex: Int? = null
) {
    val cleanType = saverType.trim()
    if (cleanType.equals("None", ignoreCase = true) ||
        cleanType.equals("Off", ignoreCase = true) ||
        cleanType.equals("OLED Black", ignoreCase = true)
    ) return

    val shiftedModifier = if (isDimmedAod && pixelShiftOffset != androidx.compose.ui.unit.IntOffset.Zero) {
        modifier.offset { pixelShiftOffset }
    } else {
        modifier
    }

    val motionState = rememberEffectMotionState(
        primaryColor = theme.primaryColor,
        secondaryColor = theme.secondaryColor,
        auraColors = auraColors,
        isPlaying = isPlaying,
        isAodMode = isDimmedAod,
        activeLineIndex = activeLineIndex
    )

    val saverColorPrimary = theme.primaryColor
    val saverColorSecondary = theme.secondaryColor

    when {
        cleanType.equals("Neon Audio Waveform", ignoreCase = true) -> AudioWaveformVisualizer(
            modifier = shiftedModifier,
            visualizerStyle = WaveformVisualizerStyle.SPECTRUM_WAVE,
            theme = theme,
            isPlaying = isPlaying,
            isDimmedAod = isDimmedAod,
            auraColors = auraColors,
            externalMotionState = motionState
        )
        cleanType.equals("Radial Equalizer Pulse", ignoreCase = true) -> AudioWaveformVisualizer(
            modifier = shiftedModifier,
            visualizerStyle = WaveformVisualizerStyle.RADIAL_PULSE,
            theme = theme,
            isPlaying = isPlaying,
            isDimmedAod = isDimmedAod,
            auraColors = auraColors,
            externalMotionState = motionState
        )
        cleanType.equals("Symmetric Studio Bars", ignoreCase = true) -> AudioWaveformVisualizer(
            modifier = shiftedModifier,
            visualizerStyle = WaveformVisualizerStyle.SYMMETRIC_BARS,
            theme = theme,
            isPlaying = isPlaying,
            isDimmedAod = isDimmedAod,
            auraColors = auraColors,
            externalMotionState = motionState
        )
        cleanType.equals("Liquid Audio Plasma", ignoreCase = true) -> AudioWaveformVisualizer(
            modifier = shiftedModifier,
            visualizerStyle = WaveformVisualizerStyle.LIQUID_PLASMA,
            theme = theme,
            isPlaying = isPlaying,
            isDimmedAod = isDimmedAod,
            auraColors = auraColors,
            externalMotionState = motionState
        )
        cleanType.equals("Cyber Warp Grid", ignoreCase = true) -> AudioWaveformVisualizer(
            modifier = shiftedModifier,
            visualizerStyle = WaveformVisualizerStyle.CYBER_WARP_GRID,
            theme = theme,
            isPlaying = isPlaying,
            isDimmedAod = isDimmedAod,
            auraColors = auraColors,
            externalMotionState = motionState
        )
        cleanType.equals("Purple Aurora Waves", ignoreCase = true) -> AuroraWavesSaver(
            primaryColor = saverColorPrimary,
            secondaryColor = saverColorSecondary,
            isDimmedAod = isDimmedAod,
            modifier = shiftedModifier,
            externalMotionState = motionState
        )
        cleanType.equals("Retro Starfield", ignoreCase = true) -> StarfieldSaver(
            starColor = saverColorPrimary,
            isDimmedAod = isDimmedAod,
            modifier = shiftedModifier,
            externalMotionState = motionState
        )
        cleanType.equals("Cyberpunk Matrix Rain", ignoreCase = true) -> MatrixRainSaver(
            primaryColor = saverColorPrimary,
            isDimmedAod = isDimmedAod,
            modifier = shiftedModifier,
            externalMotionState = motionState
        )
        cleanType.equals("Bokeh Particle Drift", ignoreCase = true) -> BokehDriftSaver(
            primaryColor = saverColorPrimary,
            secondaryColor = saverColorSecondary,
            isDimmedAod = isDimmedAod,
            modifier = shiftedModifier,
            externalMotionState = motionState
        )
        cleanType.equals("Cosmic Space-Dust Particles", ignoreCase = true) -> SpaceDustSaver(
            primaryColor = saverColorPrimary,
            isDimmedAod = isDimmedAod,
            modifier = shiftedModifier,
            externalMotionState = motionState
        )
        cleanType.equals("Falling Celestial Comets", ignoreCase = true) || cleanType.equals("Comets", ignoreCase = true) -> FallingCometsAmbient(
            primaryColor = saverColorPrimary,
            secondaryColor = saverColorSecondary,
            isAodMode = isDimmedAod,
            modifier = shiftedModifier,
            isPlaying = isPlaying,
            auraColors = auraColors,
            externalMotionState = motionState
        )
        cleanType.equals("Iridescent Floating Bubbles", ignoreCase = true) || cleanType.equals("Bubbles", ignoreCase = true) -> FloatingBubblesAmbient(
            primaryColor = saverColorPrimary,
            secondaryColor = saverColorSecondary,
            isAodMode = isDimmedAod,
            modifier = shiftedModifier,
            isPlaying = isPlaying,
            auraColors = auraColors,
            externalMotionState = motionState
        )
        cleanType.equals("Cosmic Star Showers", ignoreCase = true) || cleanType.equals("Showers", ignoreCase = true) -> StarShowersAmbient(
            primaryColor = saverColorPrimary,
            secondaryColor = saverColorSecondary,
            isAodMode = isDimmedAod,
            modifier = shiftedModifier,
            isPlaying = isPlaying,
            auraColors = auraColors,
            externalMotionState = motionState
        )
        cleanType.equals("Wave", ignoreCase = true) -> HarmonicWaveVisualizerAmbient(
            primaryColor = saverColorPrimary,
            secondaryColor = saverColorSecondary,
            isAodMode = isDimmedAod,
            modifier = shiftedModifier,
            isPlaying = isPlaying,
            auraColors = auraColors,
            externalMotionState = motionState
        )
        cleanType.equals("Particles", ignoreCase = true) -> ParticlesConstellationAmbient(
            primaryColor = saverColorPrimary,
            secondaryColor = saverColorSecondary,
            isAodMode = isDimmedAod,
            modifier = shiftedModifier,
            isPlaying = isPlaying,
            auraColors = auraColors,
            externalMotionState = motionState
        )
        cleanType.equals("Embers", ignoreCase = true) -> StarEmbersAmbient(
            primaryColor = saverColorPrimary,
            secondaryColor = saverColorSecondary,
            isAodMode = isDimmedAod,
            modifier = shiftedModifier,
            isPlaying = isPlaying,
            auraColors = auraColors,
            externalMotionState = motionState
        )
        cleanType.equals("Pulse", ignoreCase = true) || cleanType.equals("Velvet Aura", ignoreCase = true) -> PulseVisualizerAmbient(
            primaryColor = saverColorPrimary,
            secondaryColor = saverColorSecondary,
            isAodMode = isDimmedAod,
            modifier = shiftedModifier,
            isPlaying = isPlaying,
            auraColors = auraColors,
            pixelShiftOffset = pixelShiftOffset,
            externalMotionState = motionState
        )
        else -> AudioWaveformVisualizer(
            modifier = shiftedModifier,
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
        List(if (isDimmedAod) 32 else 42) { idx ->
            SpaceDustParticle(
                xRatio = rand.nextFloat(),
                yRatio = rand.nextFloat(),
                radius = 2.2f + rand.nextFloat() * 3.6f,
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
            val baseAlpha = (0.28f + shimmer * 0.54f) * energy * marginFadeX * marginFadeY * (1f + pulse * 0.25f)
            val opacity = (if (isDimmedAod) baseAlpha * 0.94f else baseAlpha).coerceIn(0f, 0.92f)

            if (opacity > 0.01f) {
                val tint = motionState.colorAt(p.colorIndex)
                val haloR = p.radius * 3.2f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            tint.copy(alpha = opacity),
                            tint.copy(alpha = opacity * 0.34f),
                            Color.Transparent
                        ),
                        center = Offset(finalX, finalY),
                        radius = haloR
                    ),
                    radius = haloR,
                    center = Offset(finalX, finalY),
                    blendMode = BlendMode.Screen
                )
                if (p.colorIndex % 5 == 0) {
                    val sparkLen = p.radius * 2.0f
                    drawLine(
                        color = Color.White.copy(alpha = (opacity * 0.68f).coerceIn(0f, 1f)),
                        start = Offset(finalX - sparkLen, finalY),
                        end = Offset(finalX + sparkLen, finalY),
                        strokeWidth = 1.0f
                    )
                    drawLine(
                        color = Color.White.copy(alpha = (opacity * 0.68f).coerceIn(0f, 1f)),
                        start = Offset(finalX, finalY - sparkLen),
                        end = Offset(finalX, finalY + sparkLen),
                        strokeWidth = 1.0f
                    )
                }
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
        val layers = 3
        val yLevels = floatArrayOf(0.46f, 0.58f, 0.68f)

        // Luminous boreal vertical shimmer pillars above aurora crests
        val pillarCount = if (isDimmedAod) 8 else 10
        for (p in 0 until pillarCount) {
            val px = width * ((p + 0.5f) / pillarCount) + sin(t * 0.35f + p) * 24f
            val pyBase = height * 0.60f
            val pillarHeight = height * (0.28f + 0.12f * ((sin(t * 0.6f + p * 1.3f) + 1f) * 0.5f))
            val pColor = motionState.colorAt(p)
            val pAlpha = (if (isDimmedAod) 0.18f else 0.14f) * energy
            drawLine(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, pColor.copy(alpha = pAlpha), Color.Transparent),
                    startY = pyBase - pillarHeight,
                    endY = pyBase + 60f
                ),
                start = Offset(px, pyBase - pillarHeight),
                end = Offset(px, pyBase + 60f),
                strokeWidth = width / (pillarCount * 2.1f),
                blendMode = BlendMode.Screen
            )
        }

        for (layer in 0 until layers) {
            val baseY = height * yLevels[layer]
            val c1 = motionState.colorAt(layer)
            val c2 = motionState.colorAt(layer + 1)

            fun waveY(nx: Float): Float {
                val sign = if (layer % 2 == 0) 1f else -1f
                return baseY +
                    sin(nx * 3.1f + sign * phase1 + layer * 0.9f) * (68f * breath) +
                    cos(nx * 5.2f - sign * phase2 + layer * 0.5f) * (22f * breath)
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

            drawPath(
                path = curtainPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        c1.copy(alpha = ((if (isDimmedAod) 0.28f else 0.20f) * energy).coerceIn(0f, 1f)),
                        c2.copy(alpha = ((if (isDimmedAod) 0.14f else 0.10f) * energy).coerceIn(0f, 1f)),
                        Color.Transparent
                    ),
                    startY = baseY - 90f,
                    endY = baseY + 180f
                ),
                blendMode = BlendMode.Screen
            )

            drawPath(
                path = crestPath,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        c1.copy(alpha = ((if (isDimmedAod) 0.34f else 0.24f) * energy * (1f + pulse * 0.25f)).coerceIn(0f, 1f)),
                        c2.copy(alpha = ((if (isDimmedAod) 0.26f else 0.18f) * energy).coerceIn(0f, 1f)),
                        Color.Transparent
                    )
                ),
                style = Stroke(width = 14f, cap = StrokeCap.Round),
                blendMode = BlendMode.Screen
            )

            drawPath(
                path = crestPath,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        c1.copy(alpha = ((if (isDimmedAod) 0.72f else 0.56f) * energy * (1f + pulse * 0.25f)).coerceIn(0f, 1f)),
                        c2.copy(alpha = ((if (isDimmedAod) 0.58f else 0.46f) * energy).coerceIn(0f, 1f)),
                        Color.Transparent
                    )
                ),
                style = Stroke(width = if (isDimmedAod) 3.8f else 4.2f, cap = StrokeCap.Round)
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
        List(if (isDimmedAod) 46 else 64) { idx ->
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
            val prevWarp = ((d - 0.045f).coerceAtLeast(0f)).let { it * it }

            val px = cx + star.dirX * warp * w * 0.72f
            val py = cy + star.dirY * warp * h * 0.72f
            val tx = cx + star.dirX * prevWarp * w * 0.72f
            val ty = cy + star.dirY * prevWarp * h * 0.72f

            val fadeIn = (d / 0.15f).coerceIn(0f, 1f)
            val fadeOut = ((1f - d) / 0.12f).coerceIn(0f, 1f)
            val baseAlpha = fadeIn * fadeOut * (0.34f + d * 0.64f) * energy * (1f + pulse * 0.22f)
            val alpha = (if (isDimmedAod) baseAlpha * 0.92f else baseAlpha).coerceIn(0f, 0.95f)

            if (alpha > 0.01f && px in -20f..(w + 20f) && py in -20f..(h + 20f)) {
                val color = motionState.colorAt(star.colorIndex)
                val radius = 1.2f + warp * (if (isDimmedAod) 4.4f else 5.0f)
                if (warp > 0.14f) {
                    drawLine(
                        color = color.copy(alpha = (alpha * 0.34f).coerceIn(0f, 1f)),
                        start = Offset(tx, ty),
                        end = Offset(px, py),
                        strokeWidth = radius * 2.2f,
                        cap = StrokeCap.Round,
                        blendMode = BlendMode.Screen
                    )
                    drawLine(
                        color = color.copy(alpha = (alpha * 0.72f).coerceIn(0f, 1f)),
                        start = Offset(tx, ty),
                        end = Offset(px, py),
                        strokeWidth = radius * 0.85f,
                        cap = StrokeCap.Round
                    )
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = alpha), color.copy(alpha = alpha * 0.45f), Color.Transparent),
                        center = Offset(px, py),
                        radius = radius * 2.4f
                    ),
                    radius = radius * 2.4f,
                    center = Offset(px, py),
                    blendMode = BlendMode.Screen
                )
            }
        }
    }
}

private data class MatrixStream(
    val cyclesPerSec: Float,
    val phaseOffset: Float,
    val colorIndex: Int,
    val segmentLength: Float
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

    val columnsCount = if (isDimmedAod) 18 else 22
    val streams = remember(columnsCount) {
        val rand = Random(808)
        List(columnsCount) { idx ->
            MatrixStream(
                cyclesPerSec = 0.14f + rand.nextFloat() * 0.18f,
                phaseOffset = rand.nextFloat(),
                colorIndex = idx,
                segmentLength = 8f + rand.nextFloat() * 10f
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
        val trailSegments = if (isDimmedAod) 8 else 10

        streams.forEachIndexed { i, stream ->
            val x = (width / columnsCount) * i + (width / columnsCount * 0.5f)
            val progress = (t * stream.cyclesPerSec + stream.phaseOffset) % 1f
            val stepSpacing = 24f
            val trailHeight = trailSegments * stepSpacing
            val headY = progress * (height + trailHeight)
            val tint = motionState.colorAt(stream.colorIndex)

            for (segment in 0 until trailSegments) {
                val segY = headY - (segment * stepSpacing)
                if (segY in -20f..(height + 20f)) {
                    val tailDecay = (trailSegments - segment).toFloat() / trailSegments
                    val alpha = tailDecay * tailDecay * (if (isDimmedAod) 0.72f else 0.58f) * energy * (1f + pulse * 0.20f)
                    val segColor = if (segment == 0) Color.White else tint
                    // Crisp vertical digital glyph bars rather than plain dots
                    val segLen = if (segment == 0) stream.segmentLength * 1.15f else stream.segmentLength * (0.65f + tailDecay * 0.35f)
                    if (segment == 0) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(tint.copy(alpha = (alpha * 0.68f).coerceIn(0f, 1f)), Color.Transparent),
                                center = Offset(x, segY - segLen * 0.3f),
                                radius = 16f
                            ),
                            radius = 16f,
                            center = Offset(x, segY - segLen * 0.3f),
                            blendMode = BlendMode.Screen
                        )
                    }
                    drawLine(
                        color = segColor.copy(alpha = alpha.coerceIn(0f, 0.94f)),
                        start = Offset(x, segY - segLen),
                        end = Offset(x, segY),
                        strokeWidth = if (segment == 0) 3.6f else 2.6f,
                        cap = StrokeCap.Round
                    )
                    if (segment % 3 == 1) {
                        drawLine(
                            color = segColor.copy(alpha = (alpha * 0.72f).coerceIn(0f, 0.8f)),
                            start = Offset(x - 3f, segY - segLen * 0.5f),
                            end = Offset(x + 3f, segY - segLen * 0.5f),
                            strokeWidth = 1.5f,
                            cap = StrokeCap.Round
                        )
                    }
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
        List(if (isDimmedAod) 16 else 20) { idx ->
            val depth = 0.60f + (idx % 3) * 0.22f
            BokehParticle(
                xRatio = rand.nextFloat(),
                phaseOffset = rand.nextFloat(),
                radius = (28f + rand.nextFloat() * 52f) * depth,
                cyclesPerSec = (0.018f + rand.nextFloat() * 0.025f) * depth,
                swayAmp = 14f + rand.nextFloat() * 18f,
                depth = depth,
                colorIndex = idx,
                opacity = 0.26f + rand.nextFloat() * 0.26f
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
            val alpha = (p.opacity * env * energy * (if (isDimmedAod) 1.05f else 1.0f)).coerceIn(0f, 0.72f)

            if (alpha > 0.008f) {
                val tint = motionState.colorAt(p.colorIndex)
                val center = Offset(xPos, yPos)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = (alpha * 0.28f).coerceIn(0f, 1f)),
                            tint.copy(alpha = (alpha * 0.76f).coerceIn(0f, 1f)),
                            tint.copy(alpha = (alpha * 0.38f).coerceIn(0f, 1f)),
                            Color.Transparent
                        ),
                        center = center,
                        radius = r
                    ),
                    radius = r,
                    center = center,
                    blendMode = BlendMode.Screen
                )
                // Soft optical lens bokeh crescent reflection
                val arcR = r * 0.72f
                drawArc(
                    color = tint.copy(alpha = (alpha * 0.68f).coerceIn(0f, 1f)),
                    startAngle = 205f,
                    sweepAngle = 55f,
                    useCenter = false,
                    topLeft = Offset(center.x - arcR, center.y - arcR),
                    size = androidx.compose.ui.geometry.Size(arcR * 2f, arcR * 2f),
                    style = Stroke(width = 1.7f, cap = StrokeCap.Round)
                )
            }
        }
    }
}
