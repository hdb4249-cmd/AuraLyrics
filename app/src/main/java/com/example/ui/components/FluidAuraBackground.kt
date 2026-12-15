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
import androidx.compose.ui.graphics.lerp
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Clean-Room Harmonic Lissajous Atmospheric Shader Canvas.
 *
 * Renders an organic, multi-layered ambient colour field derived from the active
 * track's extracted palette using parametric Lissajous orbital equations:
 *   x(t) = cx + A * sin(a * t + delta)
 *   y(t) = cy + B * cos(b * t)
 *
 * Driven by [EffectMotionState] for seamless play/pause tempo inertia,
 * lyric-transition bloom pulses, and zero-pop continuous orbits.
 */
private val LISSAJOUS_ORBIT_PARAMS = floatArrayOf(
    // cxNorm, cyNorm, ampX, ampY, freqA, freqB, phaseRad, radiusFactor
    0.24f, 0.22f, 0.22f, 0.18f, 1.0f, 1.0f, 0.00f, 0.72f,
    0.76f, 0.28f, 0.20f, 0.24f, 1.0f, 2.0f, 1.05f, 0.68f,
    0.30f, 0.74f, 0.25f, 0.19f, 2.0f, 1.0f, 2.09f, 0.76f,
    0.72f, 0.78f, 0.18f, 0.22f, 1.0f, 1.0f, 3.14f, 0.64f,
    0.50f, 0.48f, 0.26f, 0.26f, 2.0f, 3.0f, 4.18f, 0.60f
)

private val DEFAULT_AURA_PALETTE = listOf(
    Color(0xFF102235), // Deep midnight ocean slate
    Color(0xFF0B1626), // Deep atmospheric navy
    Color(0xFF00F2FE), // Cyan accent orbital node
    Color(0xFF4FACFE), // Blue accent orbital node
    Color(0xFF7F00FF)  // Violet accent orbital node
)

@Composable
fun FluidAuraBackground(
    auraColors: List<Color>,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    darkOverlayAlpha: Float = 0.42f
) {
    val activePalette = remember(auraColors) {
        if (auraColors.size >= 5) auraColors else DEFAULT_AURA_PALETTE
    }

    val motionState = rememberEffectMotionState(
        primaryColor = activePalette[2],
        secondaryColor = activePalette[4],
        auraColors = activePalette,
        isPlaying = isPlaying,
        isAodMode = false
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val span = max(w, h)

        val t = motionState.clockSeconds.value
        val energy = motionState.energyScale.value
        val pulse = motionState.linePulse.value

        val masterAngle = phaseFromSeconds(t, 22f)
        val breathingEnvelope = (1.0f + 0.12f * sin(phaseFromSeconds(t, 4.0f))) * (1f + pulse * 0.06f)

        val node0 = motionState.colorAt(0)
        val node1 = motionState.colorAt(1)
        val node2 = motionState.colorAt(2)
        val node3 = motionState.colorAt(3)
        val node4 = motionState.colorAt(4)

        // 1. Deep atmospheric vertical gradient tinted directly by the current song's palette
        val obsidian = Color(0xFF070910)
        val topTint = lerp(obsidian, node0, 0.36f)
        val upperTint = lerp(obsidian, node3, 0.24f)
        val midTint = lerp(obsidian, node2, 0.16f)
        val lowerTint = lerp(obsidian, node4, 0.22f)
        val bottomTint = lerp(obsidian, node1, 0.34f)

        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    topTint,
                    upperTint,
                    midTint,
                    lowerTint,
                    bottomTint
                )
            ),
            size = size
        )

        // 2. Five Parametric Lissajous Harmonic Nodes
        val activeNodes = arrayOf(node2, node3, node4, node1, node2)
        val alphaScale = 0.60f * energy * (1f + pulse * 0.16f)
        val alphas = floatArrayOf(0.46f * alphaScale, 0.40f * alphaScale, 0.36f * alphaScale, 0.42f * alphaScale, 0.28f * alphaScale)

        for (idx in 0 until 5) {
            val base = idx * 8
            val cxNorm = LISSAJOUS_ORBIT_PARAMS[base]
            val cyNorm = LISSAJOUS_ORBIT_PARAMS[base + 1]
            val ampX = LISSAJOUS_ORBIT_PARAMS[base + 2]
            val ampY = LISSAJOUS_ORBIT_PARAMS[base + 3]
            val freqA = LISSAJOUS_ORBIT_PARAMS[base + 4]
            val freqB = LISSAJOUS_ORBIT_PARAMS[base + 5]
            val phase = LISSAJOUS_ORBIT_PARAMS[base + 6]
            val radFactor = LISSAJOUS_ORBIT_PARAMS[base + 7]

            val x = w * (cxNorm + ampX * sin(freqA * masterAngle + phase))
            val y = h * (cyNorm + ampY * cos(freqB * masterAngle + phase * 0.5f))
            val radius = span * radFactor * (if (idx % 2 == 0) breathingEnvelope else (2.02f - breathingEnvelope))
            val safeRadius = radius.coerceAtLeast(1f)
            val tint = activeNodes[idx]
            val peakAlpha = alphas[idx].coerceIn(0f, 0.9f)

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        tint.copy(alpha = peakAlpha),
                        tint.copy(alpha = peakAlpha * 0.35f),
                        Color.Transparent
                    ),
                    center = Offset(x, y),
                    radius = safeRadius
                ),
                radius = safeRadius,
                center = Offset(x, y),
                blendMode = BlendMode.Screen
            )
        }

        // 3. Contrast-preserving acoustic scrim for crisp lyric legibility
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Black.copy(alpha = darkOverlayAlpha * 0.82f),
                    Color.Black.copy(alpha = darkOverlayAlpha * 0.62f),
                    Color.Black.copy(alpha = (darkOverlayAlpha * 1.15f).coerceIn(0f, 0.92f))
                )
            ),
            size = size
        )
    }
}
