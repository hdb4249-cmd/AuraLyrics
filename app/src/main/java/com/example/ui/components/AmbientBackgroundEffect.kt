package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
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
    auraColors: List<Color> = MediaStateHolder.auraColors.collectAsState().value,
    pixelShiftOffset: IntOffset = IntOffset.Zero,
    activeLineIndex: Int? = null
) {
    val cleanName = effectName.trim().lowercase()
    if (cleanName == "none" || cleanName == "off" || cleanName == "pure oled black" || cleanName == "oled black") {
        return
    }

    val motionState = rememberEffectMotionState(
        primaryColor = primaryColor,
        secondaryColor = secondaryColor,
        auraColors = auraColors,
        isPlaying = isPlaying,
        isAodMode = isAodMode,
        activeLineIndex = activeLineIndex
    )

    when {
        cleanName.contains("comet") -> {
            FallingCometsAmbient(
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                isAodMode = isAodMode,
                modifier = modifier,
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
                modifier = modifier,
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
                modifier = modifier,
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
                modifier = modifier,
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
                modifier = modifier,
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
                modifier = modifier,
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
                modifier = modifier,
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

    val cometCount = if (isAodMode) 5 else 9
    val maxAlpha = if (isAodMode) 0.28f else 0.68f
    val baseCycleSec = if (isAodMode) 15.0f else 9.0f

    val comets = remember(cometCount, isAodMode) {
        val rand = Random(42)
        List(cometCount) { idx ->
            val depth = 0.55f + (idx % 3) * 0.22f
            CometSpec(
                startXRatio = rand.nextFloat() * 1.15f - 0.18f,
                cyclesPerSec = (0.72f + rand.nextFloat() * 0.42f) * depth / baseCycleSec,
                tailLengthRatio = (0.14f + rand.nextFloat() * 0.14f) * depth,
                headRadius = (if (isAodMode) 1.8f else 2.6f) * depth + rand.nextFloat() * 0.8f,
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

                // Tapered ion tail
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            cometColor.copy(alpha = (lifecycleAlpha * 0.32f).coerceIn(0f, 1f)),
                            Color.White.copy(alpha = (lifecycleAlpha * 0.85f).coerceIn(0f, 1f))
                        ),
                        start = Offset(tailX, tailY),
                        end = Offset(headX, headY)
                    ),
                    start = Offset(tailX, tailY),
                    end = Offset(headX, headY),
                    strokeWidth = (if (isAodMode) 1.4f else 2.4f) * comet.depth,
                    cap = StrokeCap.Round
                )

                // Soft radial outer atmospheric bloom
                val haloRadius = comet.headRadius * (if (isAodMode) 3.0f else 4.2f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            cometColor.copy(alpha = (lifecycleAlpha * 0.48f).coerceIn(0f, 1f)),
                            cometColor.copy(alpha = (lifecycleAlpha * 0.14f).coerceIn(0f, 1f)),
                            Color.Transparent
                        ),
                        center = Offset(headX, headY),
                        radius = haloRadius
                    ),
                    radius = haloRadius,
                    center = Offset(headX, headY),
                    blendMode = if (isAodMode) BlendMode.SrcOver else BlendMode.Screen
                )

                // Brilliant core
                drawCircle(
                    color = Color.White.copy(alpha = (lifecycleAlpha * 0.95f).coerceIn(0f, 1f)),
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

    val bubbleCount = if (isAodMode) 11 else 22
    val maxAlpha = if (isAodMode) 0.24f else 0.54f
    val baseCycleSec = if (isAodMode) 18.0f else 11.5f

    val bubbles = remember(bubbleCount, isAodMode) {
        val rand = Random(101)
        List(bubbleCount) { idx ->
            val depth = 0.55f + (idx % 3) * 0.23f
            BubbleSpec(
                xRatio = rand.nextFloat(),
                radius = (if (isAodMode) 10f + rand.nextFloat() * 11f else 13f + rand.nextFloat() * 21f) * depth,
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

                if (!isAodMode) {
                    // Subtle optical caustic inner shading
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.Transparent,
                                mainColor.copy(alpha = (alpha * 0.08f).coerceIn(0f, 1f)),
                                rimShiftColor.copy(alpha = (alpha * 0.22f).coerceIn(0f, 1f))
                            ),
                            center = center,
                            radius = r
                        ),
                        radius = r,
                        center = center
                    )
                }

                // Iridescent rim stroke
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = (alpha * 0.72f).coerceIn(0f, 1f)),
                            mainColor.copy(alpha = (alpha * 0.78f).coerceIn(0f, 1f)),
                            rimShiftColor.copy(alpha = (alpha * 0.45f).coerceIn(0f, 1f))
                        ),
                        start = Offset(realX - r, rawY - r),
                        end = Offset(realX + r, rawY + r)
                    ),
                    radius = r,
                    center = center,
                    style = Stroke(width = (if (isAodMode) 1.1f else 1.7f) * b.depth)
                )

                // Curved glass specular crescent reflection
                val arcRadius = r * 0.72f
                drawArc(
                    color = Color.White.copy(alpha = (alpha * 0.75f).coerceIn(0f, 1f)),
                    startAngle = 205f,
                    sweepAngle = 52f,
                    useCenter = false,
                    topLeft = Offset(realX - arcRadius, rawY - arcRadius),
                    size = Size(arcRadius * 2f, arcRadius * 2f),
                    style = Stroke(width = (if (isAodMode) 1.0f else 1.6f) * b.depth, cap = StrokeCap.Round)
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

    val streakCount = if (isAodMode) 14 else 28
    val maxAlpha = if (isAodMode) 0.24f else 0.52f
    val baseCycleSec = if (isAodMode) 9.5f else 6.0f

    val streaks = remember(streakCount, isAodMode) {
        val rand = Random(777)
        List(streakCount) { idx ->
            val depth = 0.55f + (idx % 3) * 0.23f
            StarShowerSpec(
                xRatio = rand.nextFloat(),
                cyclesPerSec = (0.75f + rand.nextFloat() * 0.42f) * depth / baseCycleSec,
                lengthRatio = (0.05f + rand.nextFloat() * 0.08f) * depth,
                strokeWidth = (if (isAodMode) 1.0f else 1.5f) * depth,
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
                            streakColor.copy(alpha = (alpha * 0.48f).coerceIn(0f, 1f)),
                            Color.White.copy(alpha = (alpha * 0.90f).coerceIn(0f, 1f))
                        ),
                        startY = startY,
                        endY = endY
                    ),
                    start = Offset(startX, startY),
                    end = Offset(endX, endY),
                    strokeWidth = s.strokeWidth,
                    cap = StrokeCap.Round
                )

                if (!isAodMode && s.depth > 0.9f) {
                    drawCircle(
                        color = Color.White.copy(alpha = (alpha * 0.65f).coerceIn(0f, 1f)),
                        radius = s.strokeWidth * 1.35f,
                        center = Offset(endX, endY)
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// PRESET 4: PULSE (Concentric Acoustic Ripples + Lyric-Change Surge)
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

    val maxAlphaScale = if (isAodMode) 0.18f else 0.46f
    val ringCount = if (isAodMode) 3 else 4
    val cyclePeriodSec = if (isAodMode) 7.6f else 4.8f

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val maxDimension = sqrt(w * w + h * h) / 2f
        val t = motionState.clockSeconds.value
        val energy = motionState.energyScale.value
        val pulse = motionState.linePulse.value

        val orbitPhase = phaseFromSeconds(t, 18f)
        val driftPhase = phaseFromSeconds(t, 14f)
        val breath = 0.93f + 0.07f * sin(phaseFromSeconds(t, 3.6f))

        val centerDriftX = if (isAodMode) sin(driftPhase) * 14f + pixelShiftOffset.x * 0.5f else sin(driftPhase) * 8f
        val centerDriftY = if (isAodMode) cos(driftPhase * 0.5f) * 10f + pixelShiftOffset.y * 0.5f else cos(driftPhase) * 6f
        val focalCenter = Offset(w * 0.5f + centerDriftX, h * 0.48f + centerDriftY)

        if (!isAodMode) {
            val coreBloomRadius = (maxDimension * 0.58f * breath * (1f + pulse * 0.08f)).coerceAtLeast(1f)
            val bloom0 = motionState.colorAt(0)
            val bloom1 = motionState.colorAt(1)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        bloom0.copy(alpha = (0.18f * maxAlphaScale * energy * (1f + pulse * 0.35f)).coerceIn(0f, 1f)),
                        bloom1.copy(alpha = (0.09f * maxAlphaScale * energy).coerceIn(0f, 1f)),
                        Color.Transparent
                    ),
                    center = focalCenter,
                    radius = coreBloomRadius
                ),
                radius = coreBloomRadius,
                center = focalCenter,
                blendMode = BlendMode.Screen
            )
        }

        val phaseFraction = t / cyclePeriodSec
        for (i in 0 until ringCount) {
            val ringProgress = (phaseFraction + (i.toFloat() / ringCount)) % 1f
            val ringRadius = (maxDimension * ringProgress * breath).coerceAtLeast(10f)

            val env = sin(ringProgress * PI.toFloat()).coerceIn(0f, 1f)
            val ringAlpha = (env * maxAlphaScale * energy).coerceIn(0.01f, 0.52f)
            val strokeWidth = if (isAodMode) 1.15f else (2.2f * (1f - ringProgress * 0.45f))
            val ringColor = motionState.colorAt(i)

            drawCircle(
                color = ringColor.copy(alpha = ringAlpha),
                radius = ringRadius,
                center = focalCenter,
                style = Stroke(width = strokeWidth)
            )

            if (!isAodMode || i == 1) {
                val nodeAngle = orbitPhase * (if (i % 2 == 0) 1f else -1.15f) + (i * 1.57f)
                val nodeX = focalCenter.x + cos(nodeAngle) * ringRadius
                val nodeY = focalCenter.y + sin(nodeAngle) * ringRadius

                if (nodeX in 0f..w && nodeY in 0f..h) {
                    val nodeRadius = (if (isAodMode) 2.2f else 4.2f) * (1f + pulse * 0.25f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                ringColor.copy(alpha = (ringAlpha * 0.65f).coerceIn(0f, 1f)),
                                Color.Transparent
                            ),
                            center = Offset(nodeX, nodeY),
                            radius = nodeRadius * 2.8f
                        ),
                        radius = nodeRadius * 2.8f,
                        center = Offset(nodeX, nodeY)
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = (ringAlpha * 0.92f).coerceIn(0f, 1f)),
                        radius = nodeRadius,
                        center = Offset(nodeX, nodeY)
                    )
                }
            }
        }

        // Extra lyric-line transition shockwave ripple
        if (pulse > 0.02f) {
            val surgeProgress = 1f - pulse
            val surgeRadius = (maxDimension * (0.18f + surgeProgress * 0.72f)).coerceAtLeast(12f)
            val surgeAlpha = (pulse * maxAlphaScale * (if (isAodMode) 0.55f else 0.85f)).coerceIn(0f, 0.55f)
            drawCircle(
                color = motionState.colorAt(2).copy(alpha = surgeAlpha),
                radius = surgeRadius,
                center = focalCenter,
                style = Stroke(width = if (isAodMode) 1.3f else 2.6f)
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

    val maxAlpha = if (isAodMode) 0.13f else 0.30f

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val t = motionState.clockSeconds.value
        val energy = motionState.energyScale.value
        val pulse = motionState.linePulse.value

        val phase1 = phaseFromSeconds(t, if (isAodMode) 22f else 12f)
        val phase2 = phaseFromSeconds(t, if (isAodMode) 17f else 9f)
        val ampBreath = (0.90f + 0.16f * sin(phaseFromSeconds(t, 4.2f))) * (1f + pulse * 0.18f)

        val segments = 24
        val ribbonCount = if (isAodMode) 2 else 3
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

            if (!isAodMode) {
                drawPath(
                    path = curtainPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            cMain.copy(alpha = (maxAlpha * 0.75f * energy).coerceIn(0f, 1f)),
                            cSec.copy(alpha = (maxAlpha * 0.35f * energy).coerceIn(0f, 1f)),
                            Color.Transparent
                        ),
                        startY = yBase - 60f,
                        endY = yBase + 130f
                    ),
                    blendMode = BlendMode.Screen
                )
            }

            drawPath(
                path = crestPath,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        cMain.copy(alpha = (maxAlpha * (if (isAodMode) 1.0f else 1.45f) * energy * (1f + pulse * 0.25f)).coerceIn(0f, 1f)),
                        cSec.copy(alpha = (maxAlpha * (if (isAodMode) 0.85f else 1.35f) * energy).coerceIn(0f, 1f)),
                        Color.Transparent
                    )
                ),
                style = Stroke(width = if (isAodMode) 1.25f else 2.2f, cap = StrokeCap.Round)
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

    val maxAlphaScale = if (isAodMode) 0.22f else 0.56f
    val particleCount = if (isAodMode) 14 else 28
    val proximityThreshold = if (isAodMode) 115f else 150f
    val baseCycleSec = if (isAodMode) 30f else 20f

    val nodes = remember(particleCount, isAodMode) {
        val rand = Random(2026)
        List(particleCount) { idx ->
            val depth = 0.6f + (idx % 3) * 0.2f
            ConstellationNode(
                initialXRatio = rand.nextFloat(),
                initialYRatio = rand.nextFloat(),
                cyclesPerSec = (0.45f + rand.nextFloat() * 0.35f) * depth / baseCycleSec,
                driftAngle = rand.nextFloat() * 2f * PI.toFloat(),
                radius = (if (isAodMode) 1.4f + rand.nextFloat() * 1.8f else 2.0f + rand.nextFloat() * 3.0f) * depth,
                baseAlpha = 0.28f + rand.nextFloat() * 0.35f,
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
            val alpha = (node.baseAlpha * (0.62f + twinkle * 0.38f) * edgeEnv * maxAlphaScale * energy * (1f + pulse * 0.22f))
                .coerceIn(0f, 0.85f)

            positions.add(Offset(realX, realY))
            alphas[i] = alpha
            colors.add(motionState.colorAt(node.colorIndex))
        }

        val maxPairs = if (isAodMode) 18 else 42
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
                    val filamentAlpha = (smoothRatio * 0.26f * maxAlphaScale * energy * (1f + pulse * 0.2f))
                        .coerceIn(0f, 0.28f)
                    if (filamentAlpha > 0.008f) {
                        drawLine(
                            color = colors[i].copy(alpha = filamentAlpha),
                            start = p1,
                            end = p2,
                            strokeWidth = if (isAodMode) 0.85f else 1.25f
                        )
                        pairsDrawn++
                    }
                }
            }
        }

        nodes.forEachIndexed { i, node ->
            val pos = positions[i]
            val alpha = alphas[i]
            if (alpha <= 0.008f) return@forEachIndexed
            val color = colors[i]
            val haloRadius = node.radius * 3.0f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        color.copy(alpha = (alpha * 0.42f).coerceIn(0f, 1f)),
                        Color.Transparent
                    ),
                    center = pos,
                    radius = haloRadius
                ),
                radius = haloRadius,
                center = pos,
                blendMode = if (isAodMode) BlendMode.SrcOver else BlendMode.Screen
            )
            drawCircle(
                color = Color.White.copy(alpha = (alpha * 0.92f).coerceIn(0f, 1f)),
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

    val emberCount = if (isAodMode) 16 else 34
    val maxAlpha = if (isAodMode) 0.25f else 0.62f
    val baseCycleSec = if (isAodMode) 18f else 11.5f

    val embers = remember(emberCount, isAodMode) {
        val rand = Random(999)
        List(emberCount) { idx ->
            val depth = 0.55f + (idx % 3) * 0.23f
            EmberSpec(
                xRatio = rand.nextFloat(),
                cyclesPerSec = (0.70f + rand.nextFloat() * 0.42f) * depth / baseCycleSec,
                radius = (if (isAodMode) 1.3f + rand.nextFloat() * 1.6f else 1.8f + rand.nextFloat() * 2.8f) * depth,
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
                val emberColor = if (emb.isGold) Color(0xFFFFB300) else motionState.colorAt(emb.colorIndex)
                val haloRadius = emb.radius * 3.0f

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            emberColor.copy(alpha = (alpha * 0.52f).coerceIn(0f, 1f)),
                            emberColor.copy(alpha = (alpha * 0.15f).coerceIn(0f, 1f)),
                            Color.Transparent
                        ),
                        center = Offset(realX, rawY),
                        radius = haloRadius
                    ),
                    radius = haloRadius,
                    center = Offset(realX, rawY),
                    blendMode = if (isAodMode) BlendMode.SrcOver else BlendMode.Screen
                )
                drawCircle(
                    color = Color.White.copy(alpha = (alpha * 0.92f).coerceIn(0f, 1f)),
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
