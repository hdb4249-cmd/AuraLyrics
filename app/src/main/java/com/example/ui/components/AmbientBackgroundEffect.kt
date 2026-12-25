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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntOffset
import com.example.service.MediaStateHolder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * High-craft, musically synchronized ambient background visualizer engine
 * for Always-On Display (AOD) and the in-app lyrics stage.
 *
 * All particle and wave presets run on a monotonic frame-delta clock with
 * play/pause inertia, lyric-transition micro-pulses, 5-stop album palette
 * cross-fading, and depth-sorted optical layering.
 */
@Composable
fun AmbientBackgroundEffect(
    effectName: String,
    primaryColor: Color,
    secondaryColor: Color = Color(0xFF6C63FF),
    isAodMode: Boolean = false,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = MediaStateHolder.isPlaying.collectAsState().value,
    auraColors: List<Color> = emptyList(),
    pixelShiftOffset: IntOffset = IntOffset.Zero,
    activeLineIndex: Int? = null
) {
    val cleanName = effectName.trim().lowercase()
    if (cleanName == "none" || cleanName == "off" || cleanName == "pure oled black" || cleanName == "oled black") {
        return
    }

    val shiftedModifier = if (isAodMode && pixelShiftOffset != IntOffset.Zero) {
        modifier.offset { pixelShiftOffset }
    } else {
        modifier
    }

    val motionState = rememberEffectMotionState(
        primaryColor = primaryColor,
        secondaryColor = secondaryColor,
        auraColors = auraColors,
        isPlaying = isPlaying,
        isAodMode = isAodMode,
        activeLineIndex = activeLineIndex
    )

    val synthTheme = remember(primaryColor, secondaryColor) {
        com.example.ui.theme.VisualThemePreset(
            name = "Dynamic",
            backgroundColor = Color.Black,
            primaryColor = primaryColor,
            secondaryColor = secondaryColor,
            highlightColor = primaryColor,
            textMutedColor = Color.White.copy(alpha = 0.6f),
            isOledBlack = isAodMode
        )
    }

    when {
        cleanName.contains("waveform") -> {
            AudioWaveformVisualizer(
                modifier = shiftedModifier,
                visualizerStyle = WaveformVisualizerStyle.SPECTRUM_WAVE,
                theme = synthTheme,
                isPlaying = isPlaying,
                isDimmedAod = isAodMode,
                auraColors = auraColors,
                externalMotionState = motionState
            )
        }
        cleanName.contains("radial") -> {
            AudioWaveformVisualizer(
                modifier = shiftedModifier,
                visualizerStyle = WaveformVisualizerStyle.RADIAL_PULSE,
                theme = synthTheme,
                isPlaying = isPlaying,
                isDimmedAod = isAodMode,
                auraColors = auraColors,
                externalMotionState = motionState
            )
        }
        cleanName.contains("bar") -> {
            AudioWaveformVisualizer(
                modifier = shiftedModifier,
                visualizerStyle = WaveformVisualizerStyle.SYMMETRIC_BARS,
                theme = synthTheme,
                isPlaying = isPlaying,
                isDimmedAod = isAodMode,
                auraColors = auraColors,
                externalMotionState = motionState
            )
        }
        cleanName.contains("plasma") || cleanName.contains("liquid") -> {
            AudioWaveformVisualizer(
                modifier = shiftedModifier,
                visualizerStyle = WaveformVisualizerStyle.LIQUID_PLASMA,
                theme = synthTheme,
                isPlaying = isPlaying,
                isDimmedAod = isAodMode,
                auraColors = auraColors,
                externalMotionState = motionState
            )
        }
        cleanName.contains("grid") || cleanName.contains("warp") -> {
            AudioWaveformVisualizer(
                modifier = shiftedModifier,
                visualizerStyle = WaveformVisualizerStyle.CYBER_WARP_GRID,
                theme = synthTheme,
                isPlaying = isPlaying,
                isDimmedAod = isAodMode,
                auraColors = auraColors,
                externalMotionState = motionState
            )
        }
        cleanName.contains("purple aurora") -> {
            AuroraWavesSaver(
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                isDimmedAod = isAodMode,
                modifier = shiftedModifier,
                externalMotionState = motionState
            )
        }
        cleanName.contains("starfield") -> {
            StarfieldSaver(
                starColor = primaryColor,
                isDimmedAod = isAodMode,
                modifier = shiftedModifier,
                externalMotionState = motionState
            )
        }
        cleanName.contains("matrix") -> {
            MatrixRainSaver(
                primaryColor = primaryColor,
                isDimmedAod = isAodMode,
                modifier = shiftedModifier,
                externalMotionState = motionState
            )
        }
        cleanName.contains("bokeh") -> {
            BokehDriftSaver(
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                isDimmedAod = isAodMode,
                modifier = shiftedModifier,
                externalMotionState = motionState
            )
        }
        cleanName.contains("space-dust") || cleanName.contains("space dust") -> {
            SpaceDustSaver(
                primaryColor = primaryColor,
                isDimmedAod = isAodMode,
                modifier = shiftedModifier,
                externalMotionState = motionState
            )
        }
        cleanName.contains("comet") -> {
            FallingCometsAmbient(
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                isAodMode = isAodMode,
                modifier = shiftedModifier,
                isPlaying = isPlaying,
                auraColors = auraColors,
                externalMotionState = motionState
            )
        }
        cleanName.contains("bubble") -> {
            FloatingBubblesAmbient(
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                isAodMode = isAodMode,
                modifier = shiftedModifier,
                isPlaying = isPlaying,
                auraColors = auraColors,
                externalMotionState = motionState
            )
        }
        cleanName.contains("shower") || cleanName.contains("rain") -> {
            StarShowersAmbient(
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                isAodMode = isAodMode,
                modifier = shiftedModifier,
                isPlaying = isPlaying,
                auraColors = auraColors,
                externalMotionState = motionState
            )
        }
        cleanName.contains("ember") -> {
            StarEmbersAmbient(
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                isAodMode = isAodMode,
                modifier = shiftedModifier,
                isPlaying = isPlaying,
                auraColors = auraColors,
                externalMotionState = motionState
            )
        }
        cleanName.contains("wave") || cleanName.contains("aurora") -> {
            HarmonicWaveVisualizerAmbient(
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                isAodMode = isAodMode,
                modifier = shiftedModifier,
                isPlaying = isPlaying,
                auraColors = auraColors,
                externalMotionState = motionState
            )
        }
        cleanName.contains("particle") || cleanName.contains("constellation") || cleanName.contains("stardust") -> {
            ParticlesConstellationAmbient(
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                isAodMode = isAodMode,
                modifier = shiftedModifier,
                isPlaying = isPlaying,
                auraColors = auraColors,
                externalMotionState = motionState
            )
        }
        else -> {
            PulseVisualizerAmbient(
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                isAodMode = isAodMode,
                modifier = shiftedModifier,
                isPlaying = isPlaying,
                auraColors = auraColors,
                pixelShiftOffset = pixelShiftOffset,
                externalMotionState = motionState
            )
        }
    }
}

private fun smoothEdgeEnvelope(progress: Float, fadeInEnd: Float = 0.14f, fadeOutStart: Float = 0.84f): Float {
    val raw = when {
        progress < fadeInEnd -> (progress / fadeInEnd).coerceIn(0f, 1f)
        progress > fadeOutStart -> ((1f - progress) / (1f - fadeOutStart)).coerceIn(0f, 1f)
        else -> 1f
    }
    // Smoothstep S-curve for effortless entrance and disappearance
    return raw * raw * (3f - 2f * raw)
}

// ---------------------------------------------------------------------------
// PRESET 1: FALLING COMETS (Continuous Multi-Depth Diagonal Meteors)
// ---------------------------------------------------------------------------
private data class CometSpec(
    val startXRatio: Float,
    val cyclesPerSec: Float,
    val tailLengthRatio: Float,
    val headRadius: Float,
    val angleRad: Float,
    val phaseOffset: Float,
    val depth: Float,
    val colorIndex: Int
)

@Composable
fun FallingCometsAmbient(
    primaryColor: Color,
    secondaryColor: Color,
    isAodMode: Boolean,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    auraColors: List<Color> = emptyList(),
    externalMotionState: EffectMotionState? = null
) {
    val motionState = externalMotionState ?: rememberEffectMotionState(
        primaryColor = primaryColor,
        secondaryColor = secondaryColor,
        auraColors = auraColors,
        isPlaying = isPlaying,
        isAodMode = isAodMode
    )

    val cometCount = if (isAodMode) 7 else 9
    val maxAlpha = if (isAodMode) 0.82f else 0.72f
    val baseCycleSec = if (isAodMode) 11.5f else 9.0f

    val comets = remember(cometCount, isAodMode) {
        val rand = Random(42)
        List(cometCount) { idx ->
            val depth = 0.60f + (idx % 3) * 0.22f
            CometSpec(
                startXRatio = rand.nextFloat() * 1.15f - 0.18f,
                cyclesPerSec = (0.72f + rand.nextFloat() * 0.42f) * depth / baseCycleSec,
                tailLengthRatio = (0.16f + rand.nextFloat() * 0.14f) * depth,
                headRadius = (if (isAodMode) 2.6f else 2.6f) * depth + rand.nextFloat() * 0.9f,
                angleRad = (PI.toFloat() / 5.2f) + (rand.nextFloat() * 0.14f - 0.07f),
                phaseOffset = idx.toFloat() / cometCount.toFloat() + rand.nextFloat() * 0.06f,
                depth = depth,
                colorIndex = idx
            )
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val diagonal = sqrt(w * w + h * h)
        val t = motionState.clockSeconds.value
        val energy = motionState.energyScale.value
        val pulse = motionState.linePulse.value

        comets.forEach { comet ->
            // Monotonic phase modulus only wraps individually off-screen where envelope == 0
            val localProgress = (t * comet.cyclesPerSec + comet.phaseOffset) % 1f
            val travelDistance = diagonal * 1.42f
            val currentDist = (localProgress * travelDistance) - (diagonal * 0.21f)

            val cosA = cos(comet.angleRad)
            val sinA = sin(comet.angleRad)
            val headX = (w * comet.startXRatio) + cosA * currentDist
            val headY = sinA * currentDist

            val tailDist = diagonal * comet.tailLengthRatio * (1f + pulse * 0.12f)
            val tailX = headX - cosA * tailDist
            val tailY = headY - sinA * tailDist

            val lifecycleAlpha = smoothEdgeEnvelope(localProgress, 0.16f, 0.82f) *
                maxAlpha * energy * (0.78f + 0.22f * comet.depth) * (1f + pulse * 0.18f)

            if (lifecycleAlpha > 0.008f && headX in -140f..(w + 140f) && headY in -140f..(h + 140f)) {
                val cometColor = motionState.colorAt(comet.colorIndex)

                // Soft outer glowing ion wake (enabled in both normal and AOD for unmistakable clarity)
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            cometColor.copy(alpha = (lifecycleAlpha * 0.34f).coerceIn(0f, 1f)),
                            cometColor.copy(alpha = (lifecycleAlpha * 0.56f).coerceIn(0f, 1f))
                        ),
                        start = Offset(tailX, tailY),
                        end = Offset(headX, headY)
                    ),
                    start = Offset(tailX, tailY),
                    end = Offset(headX, headY),
                    strokeWidth = 7.2f * comet.depth,
                    cap = StrokeCap.Round,
                    blendMode = BlendMode.Screen
                )

                // Tapered bright ion tail
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            cometColor.copy(alpha = (lifecycleAlpha * 0.58f).coerceIn(0f, 1f)),
                            Color.White.copy(alpha = (lifecycleAlpha * 0.94f).coerceIn(0f, 1f))
                        ),
                        start = Offset(tailX, tailY),
                        end = Offset(headX, headY)
                    ),
                    start = Offset(tailX, tailY),
                    end = Offset(headX, headY),
                    strokeWidth = 2.4f * comet.depth,
                    cap = StrokeCap.Round
                )

                // Soft radial outer atmospheric bloom
                val haloRadius = comet.headRadius * 4.8f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            cometColor.copy(alpha = (lifecycleAlpha * 0.68f).coerceIn(0f, 1f)),
                            cometColor.copy(alpha = (lifecycleAlpha * 0.24f).coerceIn(0f, 1f)),
                            Color.Transparent
                        ),
                        center = Offset(headX, headY),
                        radius = haloRadius
                    ),
                    radius = haloRadius,
                    center = Offset(headX, headY),
                    blendMode = BlendMode.Screen
                )

                // Brilliant core
                drawCircle(
                    color = Color.White.copy(alpha = (lifecycleAlpha * 0.96f).coerceIn(0f, 1f)),
                    radius = comet.headRadius * (1f + pulse * 0.15f),
                    center = Offset(headX, headY)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// PRESET 2: FLOATING BUBBLES (Parallax Iridescent Spheres with Specular Arcs)
// ---------------------------------------------------------------------------
private data class BubbleSpec(
    val xRatio: Float,
    val radius: Float,
    val cyclesPerSec: Float,
    val wobbleAmp: Float,
    val wobbleAngularFreq: Float,
    val phaseOffset: Float,
    val depth: Float,
    val colorIndex: Int
)

@Composable
fun FloatingBubblesAmbient(
    primaryColor: Color,
    secondaryColor: Color,
    isAodMode: Boolean,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    auraColors: List<Color> = emptyList(),
    externalMotionState: EffectMotionState? = null
) {
    val motionState = externalMotionState ?: rememberEffectMotionState(
        primaryColor = primaryColor,
        secondaryColor = secondaryColor,
        auraColors = auraColors,
        isPlaying = isPlaying,
        isAodMode = isAodMode
    )

    val bubbleCount = if (isAodMode) 16 else 22
    val maxAlpha = if (isAodMode) 0.72f else 0.60f
    val baseCycleSec = if (isAodMode) 14.0f else 11.5f

    val bubbles = remember(bubbleCount, isAodMode) {
        val rand = Random(101)
        List(bubbleCount) { idx ->
            val depth = 0.60f + (idx % 3) * 0.22f
            BubbleSpec(
                xRatio = rand.nextFloat(),
                radius = (13f + rand.nextFloat() * 19f) * depth,
                cyclesPerSec = (0.75f + rand.nextFloat() * 0.40f) * depth / baseCycleSec,
                wobbleAmp = (10f + rand.nextFloat() * 16f) * depth,
                wobbleAngularFreq = 1.1f + rand.nextFloat() * 1.1f,
                phaseOffset = idx.toFloat() / bubbleCount.toFloat() + rand.nextFloat() * 0.04f,
                depth = depth,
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
        val pulse = motionState.linePulse.value

        bubbles.forEach { b ->
            val localProgress = (t * b.cyclesPerSec + b.phaseOffset) % 1f
            val r = b.radius * (1f + pulse * 0.07f * b.depth)
            val rawY = (h + r * 2.4f) - (localProgress * (h + r * 4.8f))

            val wobbleX = sin(t * b.wobbleAngularFreq + b.phaseOffset * 2f * PI.toFloat()) * b.wobbleAmp
            val realX = ((w * b.xRatio) + wobbleX).coerceIn(r + 4f, (w - r - 4f).coerceAtLeast(r + 4f))

            val alpha = smoothEdgeEnvelope(localProgress, 0.14f, 0.86f) *
                maxAlpha * energy * (0.65f + 0.35f * b.depth)

            if (alpha > 0.008f) {
                val mainColor = motionState.colorAt(b.colorIndex)
                val rimShiftColor = motionState.colorAt(b.colorIndex + 1)
                val center = Offset(realX, rawY)

                // Optical caustic inner shading (visible on OLED black in AOD too)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.Transparent,
                            mainColor.copy(alpha = (alpha * 0.16f).coerceIn(0f, 1f)),
                            rimShiftColor.copy(alpha = (alpha * 0.34f).coerceIn(0f, 1f))
                        ),
                        center = center,
                        radius = r
                    ),
                    radius = r,
                    center = center,
                    blendMode = BlendMode.Screen
                )

                // Iridescent rim stroke
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = (alpha * 0.80f).coerceIn(0f, 1f)),
                            mainColor.copy(alpha = (alpha * 0.88f).coerceIn(0f, 1f)),
                            rimShiftColor.copy(alpha = (alpha * 0.62f).coerceIn(0f, 1f))
                        ),
                        start = Offset(realX - r, rawY - r),
                        end = Offset(realX + r, rawY + r)
                    ),
                    radius = r,
                    center = center,
                    style = Stroke(width = 1.9f * b.depth)
                )

                // Curved glass specular crescent reflection
                val arcRadius = r * 0.72f
                drawArc(
                    color = Color.White.copy(alpha = (alpha * 0.82f).coerceIn(0f, 1f)),
                    startAngle = 205f,
                    sweepAngle = 52f,
                    useCenter = false,
                    topLeft = Offset(realX - arcRadius, rawY - arcRadius),
                    size = Size(arcRadius * 2f, arcRadius * 2f),
                    style = Stroke(width = 1.7f * b.depth, cap = StrokeCap.Round)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// PRESET 3: STAR SHOWERS (Cascading Light Streaks on 3 Depth Planes)
// ---------------------------------------------------------------------------
private data class StarShowerSpec(
    val xRatio: Float,
    val cyclesPerSec: Float,
    val lengthRatio: Float,
    val strokeWidth: Float,
    val phaseOffset: Float,
    val depth: Float,
    val colorIndex: Int
)

@Composable
fun StarShowersAmbient(
    primaryColor: Color,
    secondaryColor: Color,
    isAodMode: Boolean,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    auraColors: List<Color> = emptyList(),
    externalMotionState: EffectMotionState? = null
) {
    val motionState = externalMotionState ?: rememberEffectMotionState(
        primaryColor = primaryColor,
        secondaryColor = secondaryColor,
        auraColors = auraColors,
        isPlaying = isPlaying,
        isAodMode = isAodMode
    )

    val streakCount = if (isAodMode) 20 else 28
    val maxAlpha = if (isAodMode) 0.76f else 0.58f
    val baseCycleSec = if (isAodMode) 7.5f else 6.0f

    val streaks = remember(streakCount, isAodMode) {
        val rand = Random(777)
        List(streakCount) { idx ->
            val depth = 0.60f + (idx % 3) * 0.22f
            StarShowerSpec(
                xRatio = rand.nextFloat(),
                cyclesPerSec = (0.75f + rand.nextFloat() * 0.42f) * depth / baseCycleSec,
                lengthRatio = (0.06f + rand.nextFloat() * 0.08f) * depth,
                strokeWidth = 1.7f * depth,
                phaseOffset = idx.toFloat() / streakCount.toFloat() + rand.nextFloat() * 0.04f,
                depth = depth,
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
        val pulse = motionState.linePulse.value
        val driftX = 48f

        streaks.forEach { s ->
            val localProgress = (t * s.cyclesPerSec + s.phaseOffset) % 1f
            val streakLength = h * s.lengthRatio * (1f + pulse * 0.14f)
            val startY = (localProgress * (h + streakLength * 2.2f)) - streakLength * 1.1f
            val endY = startY + streakLength

            val startX = (w * s.xRatio) + (localProgress * driftX * s.depth)
            val endX = startX + (s.lengthRatio * driftX * s.depth)

            val twinkle = 0.80f + 0.20f * sin(t * 3.5f + s.phaseOffset * 18f)
            val alpha = smoothEdgeEnvelope(localProgress, 0.15f, 0.85f) *
                maxAlpha * energy * twinkle * (0.65f + 0.35f * s.depth) * (1f + pulse * 0.18f)

            if (alpha > 0.008f && endY >= 0f && startY <= h) {
                val streakColor = motionState.colorAt(s.colorIndex)
                drawLine(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            streakColor.copy(alpha = (alpha * 0.42f).coerceIn(0f, 1f)),
                            streakColor.copy(alpha = (alpha * 0.62f).coerceIn(0f, 1f))
                        ),
                        startY = startY,
                        endY = endY
                    ),
                    start = Offset(startX, startY),
                    end = Offset(endX, endY),
                    strokeWidth = s.strokeWidth * 3.0f,
                    cap = StrokeCap.Round,
                    blendMode = BlendMode.Screen
                )
                drawLine(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            streakColor.copy(alpha = (alpha * 0.66f).coerceIn(0f, 1f)),
                            Color.White.copy(alpha = (alpha * 0.94f).coerceIn(0f, 1f))
                        ),
                        startY = startY,
                        endY = endY
                    ),
                    start = Offset(startX, startY),
                    end = Offset(endX, endY),
                    strokeWidth = s.strokeWidth,
                    cap = StrokeCap.Round
                )

                if (s.depth > 0.78f) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = (alpha * 0.78f).coerceIn(0f, 1f)),
                                streakColor.copy(alpha = (alpha * 0.40f).coerceIn(0f, 1f)),
                                Color.Transparent
                            ),
                            center = Offset(endX, endY),
                            radius = s.strokeWidth * 3.4f
                        ),
                        radius = s.strokeWidth * 3.4f,
                        center = Offset(endX, endY),
                        blendMode = BlendMode.Screen
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// PRESET 4: VELVET ACOUSTIC AURA (Soft Dual-Nebula Glow + Perimeter Motes)
// Legacy "Pulse" name also maps here cleanly without harsh concentric wire rings.
// ---------------------------------------------------------------------------
@Composable
fun PulseVisualizerAmbient(
    primaryColor: Color,
    secondaryColor: Color,
    isAodMode: Boolean,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    auraColors: List<Color> = emptyList(),
    pixelShiftOffset: IntOffset = IntOffset.Zero,
    externalMotionState: EffectMotionState? = null
) {
    val motionState = externalMotionState ?: rememberEffectMotionState(
        primaryColor = primaryColor,
        secondaryColor = secondaryColor,
        auraColors = auraColors,
        isPlaying = isPlaying,
        isAodMode = isAodMode
    )

    val maxAlphaScale = if (isAodMode) 0.82f else 0.56f
    val moteCount = if (isAodMode) 15 else 18
    val motes = remember(moteCount) {
        val rand = Random(4242)
        List(moteCount) { idx ->
            val edgeBand = if (idx % 2 == 0) 0.08f + rand.nextFloat() * 0.18f else 0.74f + rand.nextFloat() * 0.18f
            Pair(
                Offset(rand.nextFloat() * 0.88f + 0.06f, edgeBand),
                1.9f + rand.nextFloat() * 2.5f
            )
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val minDim = minOf(w, h)
        val t = motionState.clockSeconds.value
        val energy = motionState.energyScale.value
        val pulse = motionState.linePulse.value

        val orbit1 = phaseFromSeconds(t, if (isAodMode) 20f else 16f)
        val orbit2 = phaseFromSeconds(t, if (isAodMode) 24f else 20f)
        val breath = 0.94f + 0.06f * sin(phaseFromSeconds(t, 4.4f))

        val c0 = motionState.colorAt(0)
        val c1 = motionState.colorAt(1)
        val c2 = motionState.colorAt(2)

        // Orb 1: Luminous upper nebula cloud
        val orb1Center = Offset(
            w * 0.28f + sin(orbit1) * (w * 0.14f),
            h * 0.24f + cos(orbit2 * 0.8f) * (h * 0.08f)
        )
        val orb1Radius = (minDim * 0.76f * breath * (1f + pulse * 0.08f)).coerceAtLeast(1f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    c0.copy(alpha = (0.58f * maxAlphaScale * energy * (1f + pulse * 0.24f)).coerceIn(0f, 0.56f)),
                    c2.copy(alpha = (0.28f * maxAlphaScale * energy).coerceIn(0f, 0.34f)),
                    Color.Transparent
                ),
                center = orb1Center,
                radius = orb1Radius
            ),
            radius = orb1Radius,
            center = orb1Center,
            blendMode = BlendMode.Screen
        )

        // Orb 2: Counter-orbiting lower nebula veil
        val orb2Center = Offset(
            w * 0.72f + cos(orbit2) * (w * 0.14f),
            h * 0.76f + sin(orbit1 * 0.9f) * (h * 0.08f)
        )
        val orb2Radius = (minDim * 0.72f * breath * (1f + pulse * 0.06f)).coerceAtLeast(1f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    c1.copy(alpha = (0.54f * maxAlphaScale * energy * (1f + pulse * 0.20f)).coerceIn(0f, 0.52f)),
                    c0.copy(alpha = (0.24f * maxAlphaScale * energy).coerceIn(0f, 0.30f)),
                    Color.Transparent
                ),
                center = orb2Center,
                radius = orb2Radius
            ),
            radius = orb2Radius,
            center = orb2Center,
            blendMode = BlendMode.Screen
        )

        // Glowing perimeter acoustic dust motes (top & bottom fringes, leaving center lyrics clean)
        motes.forEachIndexed { i, (posRatio, radius) ->
            val driftX = sin(t * 0.55f + i * 1.1f) * 14f
            val driftY = cos(t * 0.45f + i * 0.9f) * 8f
            val maxX = (w - 6f).coerceAtLeast(6f)
            val maxY = (h - 6f).coerceAtLeast(6f)
            val px = (w * posRatio.x + driftX).coerceIn(6f, maxX)
            val py = (h * posRatio.y + driftY).coerceIn(6f, maxY)
            val twinkle = 0.55f + 0.45f * ((sin(t * 1.6f + i * 1.7f) + 1f) * 0.5f)
            val moteAlpha = (twinkle * maxAlphaScale * 0.90f * energy * (1f + pulse * 0.28f)).coerceIn(0f, 0.88f)
            val moteColor = motionState.colorAt(i)
            val haloR = radius * 3.4f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        moteColor.copy(alpha = (moteAlpha * 0.72f).coerceIn(0f, 1f)),
                        Color.Transparent
                    ),
                    center = Offset(px, py),
                    radius = haloR
                ),
                radius = haloR,
                center = Offset(px, py),
                blendMode = BlendMode.Screen
            )
            drawCircle(
                color = Color.White.copy(alpha = (moteAlpha * 0.92f).coerceIn(0f, 1f)),
                radius = radius * (1f + pulse * 0.16f),
                center = Offset(px, py)
            )
        }
    }
}

// ---------------------------------------------------------------------------
// PRESET 5: WAVE (Smooth Bezier Aurora Ribbons with Feathered Curtains)
// ---------------------------------------------------------------------------
@Composable
fun HarmonicWaveVisualizerAmbient(
    primaryColor: Color,
    secondaryColor: Color,
    isAodMode: Boolean,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    auraColors: List<Color> = emptyList(),
    externalMotionState: EffectMotionState? = null
) {
    val motionState = externalMotionState ?: rememberEffectMotionState(
        primaryColor = primaryColor,
        secondaryColor = secondaryColor,
        auraColors = auraColors,
        isPlaying = isPlaying,
        isAodMode = isAodMode
    )

    val maxAlpha = if (isAodMode) 0.54f else 0.42f

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val t = motionState.clockSeconds.value
        val energy = motionState.energyScale.value
        val pulse = motionState.linePulse.value

        val phase1 = phaseFromSeconds(t, if (isAodMode) 16f else 12f)
        val phase2 = phaseFromSeconds(t, if (isAodMode) 12f else 9f)
        val ampBreath = (0.90f + 0.16f * sin(phaseFromSeconds(t, 4.2f))) * (1f + pulse * 0.18f)

        val segments = 24
        val ribbonCount = 3
        val yFractions = floatArrayOf(0.38f, 0.62f, 0.50f)

        for (rIdx in 0 until ribbonCount) {
            val yBase = h * yFractions[rIdx]
            val cMain = motionState.colorAt(rIdx)
            val cSec = motionState.colorAt(rIdx + 1)

            fun evalY(normX: Float): Float {
                val sign = if (rIdx % 2 == 0) 1f else -1f
                val w1 = sin(normX * 3.2f + sign * phase1 + rIdx * 1.1f) * (34f * ampBreath)
                val w2 = cos(normX * 1.9f - sign * phase2 * 0.8f + rIdx * 0.7f) * (18f * ampBreath)
                return yBase + w1 + w2
            }

            // Build smooth quadratic midpoint Bezier spline
            val crestPath = Path()
            val curtainPath = Path()
            var prevX = 0f
            var prevY = evalY(0f)
            crestPath.moveTo(prevX, prevY)
            curtainPath.moveTo(prevX, prevY)

            for (s in 1..segments) {
                val normX = s.toFloat() / segments.toFloat()
                val currX = normX * w
                val currY = evalY(normX)
                val midX = (prevX + currX) * 0.5f
                val midY = (prevY + currY) * 0.5f
                crestPath.quadraticTo(prevX, prevY, midX, midY)
                curtainPath.quadraticTo(prevX, prevY, midX, midY)
                prevX = currX
                prevY = currY
            }
            crestPath.lineTo(w, prevY)
            curtainPath.lineTo(w, prevY)
            curtainPath.lineTo(w, yBase + 130f)
            curtainPath.lineTo(0f, yBase + 130f)
            curtainPath.close()

            drawPath(
                path = curtainPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        cMain.copy(alpha = (maxAlpha * 0.62f * energy).coerceIn(0f, 0.44f)),
                        cSec.copy(alpha = (maxAlpha * 0.34f * energy).coerceIn(0f, 0.28f)),
                        Color.Transparent
                    ),
                    startY = yBase - 60f,
                    endY = yBase + 130f
                ),
                blendMode = BlendMode.Screen
            )
            drawPath(
                path = crestPath,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        cMain.copy(alpha = (maxAlpha * 0.68f * energy).coerceIn(0f, 0.55f)),
                        cSec.copy(alpha = (maxAlpha * 0.58f * energy).coerceIn(0f, 0.48f)),
                        Color.Transparent
                    )
                ),
                style = Stroke(width = 9.0f, cap = StrokeCap.Round),
                blendMode = BlendMode.Screen
            )

            drawPath(
                path = crestPath,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        cMain.copy(alpha = (maxAlpha * 1.55f * energy * (1f + pulse * 0.25f)).coerceIn(0f, 0.92f)),
                        cSec.copy(alpha = (maxAlpha * 1.45f * energy).coerceIn(0f, 0.88f)),
                        Color.Transparent
                    )
                ),
                style = Stroke(width = 2.6f, cap = StrokeCap.Round)
            )
        }
    }
}

// ---------------------------------------------------------------------------
// PRESET 6: PARTICLES CONSTELLATION (Continuous Drift + Filaments)
// ---------------------------------------------------------------------------
private data class ConstellationNode(
    val initialXRatio: Float,
    val initialYRatio: Float,
    val cyclesPerSec: Float,
    val driftAngle: Float,
    val radius: Float,
    val baseAlpha: Float,
    val colorIndex: Int,
    val twinkleAngularFreq: Float,
    val depth: Float
)

@Composable
fun ParticlesConstellationAmbient(
    primaryColor: Color,
    secondaryColor: Color,
    isAodMode: Boolean,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    auraColors: List<Color> = emptyList(),
    externalMotionState: EffectMotionState? = null
) {
    val motionState = externalMotionState ?: rememberEffectMotionState(
        primaryColor = primaryColor,
        secondaryColor = secondaryColor,
        auraColors = auraColors,
        isPlaying = isPlaying,
        isAodMode = isAodMode
    )

    val maxAlphaScale = if (isAodMode) 0.86f else 0.68f
    val particleCount = if (isAodMode) 22 else 28
    val proximityThreshold = if (isAodMode) 145f else 155f
    val baseCycleSec = if (isAodMode) 24f else 20f

    val nodes = remember(particleCount, isAodMode) {
        val rand = Random(2026)
        List(particleCount) { idx ->
            val depth = 0.62f + (idx % 3) * 0.20f
            ConstellationNode(
                initialXRatio = rand.nextFloat(),
                initialYRatio = rand.nextFloat(),
                cyclesPerSec = (0.45f + rand.nextFloat() * 0.35f) * depth / baseCycleSec,
                driftAngle = rand.nextFloat() * 2f * PI.toFloat(),
                radius = (2.1f + rand.nextFloat() * 2.8f) * depth,
                baseAlpha = 0.45f + rand.nextFloat() * 0.40f,
                colorIndex = idx,
                twinkleAngularFreq = 1.8f + rand.nextFloat() * 2.6f,
                depth = depth
            )
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val t = motionState.clockSeconds.value
        val energy = motionState.energyScale.value
        val pulse = motionState.linePulse.value

        val positions = ArrayList<Offset>(particleCount)
        val alphas = FloatArray(particleCount)
        val colors = ArrayList<Color>(particleCount)

        nodes.forEachIndexed { i, node ->
            val yProgress = (1f - node.initialYRatio + (t * node.cyclesPerSec)) % 1f
            val realY = (h + 24f) - yProgress * (h + 48f)

            val waveX = sin(t * 0.65f + node.driftAngle) * 18f * node.depth
            val realX = ((w * node.initialXRatio) + waveX).coerceIn(6f, (w - 6f).coerceAtLeast(6f))

            val twinkle = (sin(t * node.twinkleAngularFreq + node.initialXRatio * 15f) + 1f) * 0.5f
            val edgeEnv = smoothEdgeEnvelope(yProgress, 0.10f, 0.90f)
            val alpha = (node.baseAlpha * (0.65f + twinkle * 0.35f) * edgeEnv * maxAlphaScale * energy * (1f + pulse * 0.22f))
                .coerceIn(0f, 0.92f)

            positions.add(Offset(realX, realY))
            alphas[i] = alpha
            colors.add(motionState.colorAt(node.colorIndex))
        }

        val maxPairs = if (isAodMode) 30 else 42
        var pairsDrawn = 0
        for (i in 0 until positions.size) {
            val p1 = positions[i]
            if (alphas[i] < 0.02f) continue
            for (j in i + 1 until positions.size) {
                if (alphas[j] < 0.02f) continue
                val p2 = positions[j]
                val dx = p1.x - p2.x
                val dy = p1.y - p2.y
                val dist = sqrt(dx * dx + dy * dy)
                if (dist < proximityThreshold && pairsDrawn < maxPairs) {
                    val ratio = (1f - dist / proximityThreshold).coerceIn(0f, 1f)
                    val smoothRatio = ratio * ratio * (3f - 2f * ratio)
                    val filamentAlpha = (smoothRatio * 0.48f * maxAlphaScale * energy * (1f + pulse * 0.2f))
                        .coerceIn(0f, 0.50f)
                    if (filamentAlpha > 0.01f) {
                        drawLine(
                            color = colors[i].copy(alpha = filamentAlpha),
                            start = p1,
                            end = p2,
                            strokeWidth = 1.3f
                        )
                        pairsDrawn++
                    }
                }
            }
        }

        nodes.forEachIndexed { i, node ->
            val pos = positions[i]
            val alpha = alphas[i]
            if (alpha <= 0.01f) return@forEachIndexed
            val color = colors[i]
            val haloRadius = node.radius * 3.4f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        color.copy(alpha = (alpha * 0.68f).coerceIn(0f, 1f)),
                        Color.Transparent
                    ),
                    center = pos,
                    radius = haloRadius
                ),
                radius = haloRadius,
                center = pos,
                blendMode = BlendMode.Screen
            )
            drawCircle(
                color = Color.White.copy(alpha = (alpha * 0.94f).coerceIn(0f, 1f)),
                radius = node.radius * (1f + pulse * 0.14f),
                center = pos
            )
        }
    }
}

// ---------------------------------------------------------------------------
// PRESET 7: STAR EMBERS (Warm Thermal Curl Rising Gently)
// ---------------------------------------------------------------------------
private data class EmberSpec(
    val xRatio: Float,
    val cyclesPerSec: Float,
    val radius: Float,
    val swayAmp: Float,
    val phaseOffset: Float,
    val depth: Float,
    val isGold: Boolean,
    val colorIndex: Int
)

@Composable
fun StarEmbersAmbient(
    primaryColor: Color,
    secondaryColor: Color,
    isAodMode: Boolean,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    auraColors: List<Color> = emptyList(),
    externalMotionState: EffectMotionState? = null
) {
    val motionState = externalMotionState ?: rememberEffectMotionState(
        primaryColor = primaryColor,
        secondaryColor = secondaryColor,
        auraColors = auraColors,
        isPlaying = isPlaying,
        isAodMode = isAodMode
    )

    val emberCount = if (isAodMode) 26 else 34
    val maxAlpha = if (isAodMode) 0.82f else 0.68f
    val baseCycleSec = if (isAodMode) 14f else 11.5f

    val embers = remember(emberCount, isAodMode) {
        val rand = Random(999)
        List(emberCount) { idx ->
            val depth = 0.60f + (idx % 3) * 0.22f
            EmberSpec(
                xRatio = rand.nextFloat(),
                cyclesPerSec = (0.70f + rand.nextFloat() * 0.42f) * depth / baseCycleSec,
                radius = (2.0f + rand.nextFloat() * 2.6f) * depth,
                swayAmp = (8f + rand.nextFloat() * 14f) * depth,
                phaseOffset = idx.toFloat() / emberCount.toFloat() + rand.nextFloat() * 0.03f,
                depth = depth,
                isGold = idx % 3 != 0,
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
        val pulse = motionState.linePulse.value

        embers.forEach { emb ->
            val localProgress = (t * emb.cyclesPerSec + emb.phaseOffset) % 1f
            val rawY = (h + 24f) - (localProgress * (h + 48f))
            val pRad = emb.phaseOffset * 2f * PI.toFloat()
            val swayX = sin(t * 1.1f + pRad) * emb.swayAmp + cos(t * 0.55f - pRad * 0.7f) * (emb.swayAmp * 0.45f)
            val realX = ((w * emb.xRatio) + swayX).coerceIn(6f, (w - 6f).coerceAtLeast(6f))

            val shimmer = 0.78f + 0.22f * sin(t * 4.0f + pRad)
            val alpha = smoothEdgeEnvelope(localProgress, 0.14f, 0.85f) *
                maxAlpha * energy * shimmer * (1f + pulse * 0.22f)

            if (alpha > 0.008f && rawY in -20f..(h + 20f)) {
                // Strictly use the active user-selected or album-synced color palette
                val emberColor = motionState.colorAt(emb.colorIndex)
                val haloRadius = emb.radius * 3.6f

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            emberColor.copy(alpha = (alpha * 0.72f).coerceIn(0f, 1f)),
                            emberColor.copy(alpha = (alpha * 0.28f).coerceIn(0f, 1f)),
                            Color.Transparent
                        ),
                        center = Offset(realX, rawY),
                        radius = haloRadius
                    ),
                    radius = haloRadius,
                    center = Offset(realX, rawY),
                    blendMode = BlendMode.Screen
                )
                drawCircle(
                    color = Color.White.copy(alpha = (alpha * 0.94f).coerceIn(0f, 1f)),
                    radius = emb.radius * (1f + pulse * 0.14f),
                    center = Offset(realX, rawY)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// BACKWARD COMPATIBILITY ALIAS
// ---------------------------------------------------------------------------
@Composable
fun AuroraWavesAmbient(
    primaryColor: Color,
    secondaryColor: Color,
    isAodMode: Boolean,
    modifier: Modifier = Modifier
) {
    HarmonicWaveVisualizerAmbient(
        primaryColor = primaryColor,
        secondaryColor = secondaryColor,
        isAodMode = isAodMode,
        modifier = modifier
    )
}
