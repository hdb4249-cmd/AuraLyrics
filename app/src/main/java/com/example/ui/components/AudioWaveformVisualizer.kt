package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.ui.theme.VisualThemePreset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Visualizer presentation styles for audio waveform rendering.
 */
enum class WaveformVisualizerStyle {
    SPECTRUM_WAVE,      // Flowing dual-wave cubic Bezier spline with glowing gradient aura
    RADIAL_PULSE,       // 360-degree circular audio spectrum equalizer with particle sparks
    SYMMETRIC_BARS,     // Floating vertical frequency spectrum bars with falling peak hold caps
    LIQUID_PLASMA,      // Audio-distorted organic metaball fluid mesh
    CYBER_WARP_GRID     // Perspective audio-reactive futuristic grid terrain
}

/**
 * A custom Compose Canvas component that uses audio waveform data (or synthesizes
 * dynamic multi-band harmonic audio spectra in real-time) to render animated background visuals
 * with refresh-rate-independent smoothing, monotonic motion, and lyric-line energy pulses.
 */
@Composable
fun AudioWaveformVisualizer(
    modifier: Modifier = Modifier,
    waveformAmplitudes: List<Float>? = null,
    visualizerStyle: WaveformVisualizerStyle = WaveformVisualizerStyle.SPECTRUM_WAVE,
    theme: VisualThemePreset,
    isPlaying: Boolean = true,
    isDimmedAod: Boolean = false,
    smoothingFactor: Float = 0.85f,
    auraColors: List<Color> = emptyList(),
    externalMotionState: EffectMotionState? = null
) {
    val motionState = externalMotionState ?: rememberEffectMotionState(
        primaryColor = theme.primaryColor,
        secondaryColor = theme.secondaryColor,
        auraColors = auraColors,
        isPlaying = isPlaying,
        isAodMode = isDimmedAod
    )

    val barCount = 32
    val peakHolds = remember { FloatArray(barCount) { 0f } }
    val currentValues = remember { FloatArray(barCount) { 0f } }

    val sparkParticles = remember {
        List(28) {
            VisualizerSpark(
                angle = (it.toFloat() / 28f) * (2f * PI.toFloat()),
                speed = Random.nextFloat() * 1.4f + 0.6f,
                baseDistance = Random.nextFloat() * 30f + 50f,
                radius = Random.nextFloat() * 2.8f + 1.5f
            )
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas

        val t = motionState.clockSeconds.value
        val dt = motionState.frameDt.value
        val energy = motionState.energyScale.value
        val linePulse = motionState.linePulse.value

        val phase = phaseFromSeconds(t, 5.2f)
        val harmonicPhase = phaseFromSeconds(t, 3.7f)

        val basePrimary = motionState.colorAt(0)
        val baseSecondary = motionState.colorAt(1)
        val primaryColor = if (isDimmedAod) basePrimary.copy(alpha = 0.28f * energy) else basePrimary.copy(alpha = energy)
        val secondaryColor = if (isDimmedAod) baseSecondary.copy(alpha = 0.16f * energy) else baseSecondary.copy(alpha = energy)

        val activeAmplitudes = computeFrequencyBands(
            waveformAmplitudes = waveformAmplitudes,
            bandCount = barCount,
            phase = phase,
            harmonicPhase = harmonicPhase,
            isPlaying = isPlaying,
            linePulse = linePulse,
            dt = dt,
            currentValues = currentValues,
            peakHolds = peakHolds,
            smoothing = smoothingFactor
        )

        when (visualizerStyle) {
            WaveformVisualizerStyle.SPECTRUM_WAVE -> {
                drawSpectrumWaves(
                    width = width,
                    height = height,
                    amplitudes = activeAmplitudes,
                    phase = phase,
                    harmonicPhase = harmonicPhase,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    isDimmedAod = isDimmedAod
                )
            }
            WaveformVisualizerStyle.RADIAL_PULSE -> {
                drawRadialPulse(
                    width = width,
                    height = height,
                    amplitudes = activeAmplitudes,
                    phase = phase,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    sparks = sparkParticles,
                    isDimmedAod = isDimmedAod
                )
            }
            WaveformVisualizerStyle.SYMMETRIC_BARS -> {
                drawSymmetricEqualizerBars(
                    width = width,
                    height = height,
                    amplitudes = activeAmplitudes,
                    peakHolds = peakHolds,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    isDimmedAod = isDimmedAod
                )
            }
            WaveformVisualizerStyle.LIQUID_PLASMA -> {
                drawLiquidPlasmaBlob(
                    width = width,
                    height = height,
                    amplitudes = activeAmplitudes,
                    phase = phase,
                    harmonicPhase = harmonicPhase,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    isDimmedAod = isDimmedAod
                )
            }
            WaveformVisualizerStyle.CYBER_WARP_GRID -> {
                drawCyberWarpGrid(
                    width = width,
                    height = height,
                    amplitudes = activeAmplitudes,
                    scrollPhase = t * 0.42f,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    isDimmedAod = isDimmedAod
                )
            }
        }
    }
}

/**
 * Computes refresh-rate-independent smoothed frequency bands and peak-hold gravity.
 */
private fun computeFrequencyBands(
    waveformAmplitudes: List<Float>?,
    bandCount: Int,
    phase: Float,
    harmonicPhase: Float,
    isPlaying: Boolean,
    linePulse: Float,
    dt: Float,
    currentValues: FloatArray,
    peakHolds: FloatArray,
    smoothing: Float
): FloatArray {
    val results = FloatArray(bandCount)
    val hasLiveData = !waveformAmplitudes.isNullOrEmpty()

    // Normalize 60fps reference smoothing constant across arbitrary frame rates (60/90/120Hz)
    val frameScaledSmoothing = smoothing.toDouble().pow((dt * 60.0).coerceIn(0.1, 3.0)).toFloat()
    val peakDecay = 0.72f * dt

    for (i in 0 until bandCount) {
        val rawTarget = if (hasLiveData) {
            val sampleIndex = ((i.toFloat() / bandCount) * waveformAmplitudes!!.size).toInt().coerceIn(0, waveformAmplitudes.size - 1)
            waveformAmplitudes[sampleIndex].coerceIn(0f, 1f)
        } else {
            if (isPlaying) {
                val freqRatio = i.toFloat() / bandCount
                val bassPulse = (sin(phase * 1.4f) + 1f) * 0.5f * (1f - freqRatio * 0.68f)
                val midPulse = (sin(phase * 2.4f + i * 0.3f) + 1f) * 0.5f * 0.58f
                val trebleShimmer = (sin(harmonicPhase * 3.8f + i * 0.75f) + 1f) * 0.5f * 0.38f * (0.3f + freqRatio * 0.7f)
                val accent = linePulse * 0.24f * (1f - freqRatio * 0.4f)
                (bassPulse * 0.45f + midPulse * 0.30f + trebleShimmer * 0.20f + accent).coerceIn(0.06f, 1f)
            } else {
                ((sin(phase * 0.5f + i * 0.22f) + 1f) * 0.5f * 0.12f + 0.04f).coerceIn(0.02f, 0.2f)
            }
        }

        currentValues[i] = currentValues[i] * frameScaledSmoothing + rawTarget * (1f - frameScaledSmoothing)
        results[i] = currentValues[i]

        if (currentValues[i] > peakHolds[i]) {
            peakHolds[i] = currentValues[i]
        } else {
            peakHolds[i] = (peakHolds[i] - peakDecay).coerceAtLeast(0f)
        }
    }
    return results
}

private fun DrawScope.drawSpectrumWaves(
    width: Float,
    height: Float,
    amplitudes: FloatArray,
    phase: Float,
    harmonicPhase: Float,
    primaryColor: Color,
    secondaryColor: Color,
    isDimmedAod: Boolean
) {
    val centerY = height * 0.65f
    val baseWaveHeight = if (isDimmedAod) height * 0.08f else height * 0.18f

    val fillPath = Path().apply {
        moveTo(0f, height)
        lineTo(0f, centerY)

        val stepCount = amplitudes.size
        val stepX = width / (stepCount - 1)

        for (i in 0 until stepCount - 1) {
            val x1 = i * stepX
            val amp1 = amplitudes[i]
            val y1 = centerY - (amp1 * baseWaveHeight) + sin(phase + i * 0.4f) * 18f

            val x2 = (i + 1) * stepX
            val amp2 = amplitudes[i + 1]
            val y2 = centerY - (amp2 * baseWaveHeight) + sin(phase + (i + 1) * 0.4f) * 18f

            val cx = (x1 + x2) / 2f
            val cy = (y1 + y2) / 2f
            quadraticTo(x1, y1, cx, cy)
        }
        lineTo(width, centerY)
        lineTo(width, height)
        close()
    }

    drawPath(
        path = fillPath,
        brush = Brush.verticalGradient(
            colors = listOf(
                primaryColor.copy(alpha = if (isDimmedAod) 0.10f else 0.34f),
                secondaryColor.copy(alpha = if (isDimmedAod) 0.04f else 0.16f),
                Color.Transparent
            ),
            startY = centerY - baseWaveHeight,
            endY = height
        ),
        blendMode = if (isDimmedAod) BlendMode.SrcOver else BlendMode.Screen
    )

    val strokePath1 = Path().apply {
        val stepCount = amplitudes.size
        val stepX = width / (stepCount - 1)
        moveTo(0f, centerY - (amplitudes[0] * baseWaveHeight))

        for (i in 0 until stepCount - 1) {
            val x1 = i * stepX
            val y1 = centerY - (amplitudes[i] * baseWaveHeight) + sin(phase + i * 0.4f) * 18f
            val x2 = (i + 1) * stepX
            val y2 = centerY - (amplitudes[i + 1] * baseWaveHeight) + sin(phase + (i + 1) * 0.4f) * 18f
            quadraticTo(x1, y1, (x1 + x2) / 2f, (y1 + y2) / 2f)
        }
    }

    drawPath(
        path = strokePath1,
        brush = Brush.horizontalGradient(
            listOf(primaryColor.copy(alpha = 0.85f), secondaryColor.copy(alpha = 0.95f), primaryColor.copy(alpha = 0.85f))
        ),
        style = Stroke(width = if (isDimmedAod) 2.5f else 5.5f, cap = StrokeCap.Round)
    )

    val strokePath2 = Path().apply {
        val stepCount = amplitudes.size
        val stepX = width / (stepCount - 1)
        moveTo(0f, centerY + (amplitudes[0] * baseWaveHeight * 0.55f))

        for (i in 0 until stepCount - 1) {
            val x1 = i * stepX
            val amp1 = amplitudes[(stepCount - 1) - i]
            val y1 = centerY + (amp1 * baseWaveHeight * 0.5f) + sin(harmonicPhase + i * 0.5f) * 14f

            val x2 = (i + 1) * stepX
            val amp2 = amplitudes[(stepCount - 1) - (i + 1)]
            val y2 = centerY + (amp2 * baseWaveHeight * 0.5f) + sin(harmonicPhase + (i + 1) * 0.5f) * 14f
            quadraticTo(x1, y1, (x1 + x2) / 2f, (y1 + y2) / 2f)
        }
    }

    drawPath(
        path = strokePath2,
        brush = Brush.horizontalGradient(
            listOf(secondaryColor.copy(alpha = 0.4f), primaryColor.copy(alpha = 0.55f), secondaryColor.copy(alpha = 0.4f))
        ),
        style = Stroke(width = if (isDimmedAod) 1.8f else 3.8f, cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawRadialPulse(
    width: Float,
    height: Float,
    amplitudes: FloatArray,
    phase: Float,
    primaryColor: Color,
    secondaryColor: Color,
    sparks: List<VisualizerSpark>,
    isDimmedAod: Boolean
) {
    val cx = width / 2f
    val cy = height * 0.45f
    val baseRadius = min(width, height) * 0.22f
    val maxBarLength = min(width, height) * 0.16f

    val avgEnergy = amplitudes.average().toFloat()
    val glowRadius = (baseRadius * (1f + avgEnergy * 0.28f)).coerceAtLeast(1f)

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                primaryColor.copy(alpha = if (isDimmedAod) 0.10f else 0.30f),
                secondaryColor.copy(alpha = if (isDimmedAod) 0.03f else 0.10f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = glowRadius * 1.6f
        ),
        radius = glowRadius * 1.6f,
        center = Offset(cx, cy),
        blendMode = if (isDimmedAod) BlendMode.SrcOver else BlendMode.Screen
    )

    drawCircle(
        color = primaryColor.copy(alpha = if (isDimmedAod) 0.2f else 0.5f),
        radius = baseRadius,
        center = Offset(cx, cy),
        style = Stroke(width = 2.8f)
    )

    val barCount = amplitudes.size
    val angleStep = (2f * PI / barCount).toFloat()

    for (i in 0 until barCount) {
        val angle = i * angleStep + (phase * 0.08f)
        val amp = amplitudes[i]
        val barLength = maxBarLength * amp

        val startX = cx + cos(angle) * (baseRadius + 6f)
        val startY = cy + sin(angle) * (baseRadius + 6f)
        val endX = cx + cos(angle) * (baseRadius + 6f + barLength)
        val endY = cy + sin(angle) * (baseRadius + 6f + barLength)

        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(primaryColor.copy(alpha = 0.9f), secondaryColor.copy(alpha = 0.7f)),
                start = Offset(startX, startY),
                end = Offset(endX, endY)
            ),
            start = Offset(startX, startY),
            end = Offset(endX, endY),
            strokeWidth = if (isDimmedAod) 3f else 5.2f,
            cap = StrokeCap.Round
        )
    }

    if (!isDimmedAod) {
        sparks.forEach { spark ->
            val dynamicDistance = baseRadius + maxBarLength + (spark.baseDistance + sin(phase * spark.speed) * 20f)
            val px = cx + cos(spark.angle + phase * 0.12f) * dynamicDistance
            val py = cy + sin(spark.angle + phase * 0.12f) * dynamicDistance

            val alpha = ((sin(phase * spark.speed) + 1f) * 0.5f * 0.55f + 0.20f).coerceIn(0f, 1f)
            drawCircle(
                color = primaryColor.copy(alpha = alpha),
                radius = spark.radius * (1f + avgEnergy * 0.5f),
                center = Offset(px, py)
            )
        }
    }
}

private fun DrawScope.drawSymmetricEqualizerBars(
    width: Float,
    height: Float,
    amplitudes: FloatArray,
    peakHolds: FloatArray,
    primaryColor: Color,
    secondaryColor: Color,
    isDimmedAod: Boolean
) {
    val barCount = amplitudes.size
    val totalAvailableWidth = width * 0.88f
    val barSpacing = totalAvailableWidth / barCount
    val barWidth = barSpacing * 0.62f
    val startX = (width - totalAvailableWidth) / 2f
    val centerY = height * 0.7f
    val maxHeight = height * 0.28f

    for (i in 0 until barCount) {
        val x = startX + i * barSpacing + (barSpacing - barWidth) / 2f
        val amp = amplitudes[i]
        val barH = (amp * maxHeight).coerceAtLeast(6f)

        val barTop = centerY - (barH / 2f)
        val barRect = Rect(
            left = x,
            top = barTop,
            right = x + barWidth,
            bottom = centerY + (barH / 2f)
        )

        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    primaryColor.copy(alpha = if (isDimmedAod) 0.5f else 0.92f),
                    secondaryColor.copy(alpha = if (isDimmedAod) 0.3f else 0.78f),
                    primaryColor.copy(alpha = if (isDimmedAod) 0.5f else 0.92f)
                ),
                startY = barTop,
                endY = centerY + (barH / 2f)
            ),
            topLeft = Offset(barRect.left, barRect.top),
            size = Size(barRect.width, barRect.height),
            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
        )

        val peakAmp = peakHolds[i]
        val peakH = (peakAmp * maxHeight).coerceAtLeast(6f)
        val peakY = centerY - (peakH / 2f) - 6f

        drawRoundRect(
            color = Color.White.copy(alpha = if (isDimmedAod) 0.4f else 0.85f),
            topLeft = Offset(x, peakY),
            size = Size(barWidth, 3f),
            cornerRadius = CornerRadius(1.5f, 1.5f)
        )
    }
}

private fun DrawScope.drawLiquidPlasmaBlob(
    width: Float,
    height: Float,
    amplitudes: FloatArray,
    phase: Float,
    harmonicPhase: Float,
    primaryColor: Color,
    secondaryColor: Color,
    isDimmedAod: Boolean
) {
    val cx = width / 2f
    val cy = height * 0.5f
    val baseRadius = min(width, height) * 0.28f
    val pointCount = 16
    val angleStep = (2f * PI / pointCount).toFloat()

    val path = Path()
    val points = ArrayList<Offset>(pointCount)

    for (i in 0 until pointCount) {
        val angle = i * angleStep
        val ampIndex = (i * 2) % amplitudes.size
        val amp = amplitudes[ampIndex]

        val distortion = sin(phase * 1.3f + i * 1.2f) * 24f + cos(harmonicPhase * 1.8f + i * 0.8f) * 14f
        val r = baseRadius + (amp * 58f) + distortion
        val px = cx + cos(angle) * r
        val py = cy + sin(angle) * r
        points.add(Offset(px, py))
    }

    val startMidX = (points.last().x + points[0].x) * 0.5f
    val startMidY = (points.last().y + points[0].y) * 0.5f
    path.moveTo(startMidX, startMidY)
    for (i in 0 until pointCount) {
        val current = points[i]
        val next = points[(i + 1) % pointCount]
        path.quadraticTo(current.x, current.y, (current.x + next.x) * 0.5f, (current.y + next.y) * 0.5f)
    }
    path.close()

    drawPath(
        path = path,
        brush = Brush.radialGradient(
            colors = listOf(
                primaryColor.copy(alpha = if (isDimmedAod) 0.15f else 0.45f),
                secondaryColor.copy(alpha = if (isDimmedAod) 0.08f else 0.25f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = baseRadius * 1.85f
        ),
        blendMode = if (isDimmedAod) BlendMode.SrcOver else BlendMode.Screen
    )

    drawPath(
        path = path,
        brush = Brush.sweepGradient(
            colors = listOf(primaryColor, secondaryColor, primaryColor),
            center = Offset(cx, cy)
        ),
        style = Stroke(width = if (isDimmedAod) 2.2f else 4.5f)
    )
}

private fun DrawScope.drawCyberWarpGrid(
    width: Float,
    height: Float,
    amplitudes: FloatArray,
    scrollPhase: Float,
    primaryColor: Color,
    secondaryColor: Color,
    isDimmedAod: Boolean
) {
    val horizonY = height * 0.52f
    val gridLines = 14
    val columns = 16

    // Continuously receding horizontal grid lines flowing toward camera
    for (i in 0 until gridLines) {
        val progress = ((i.toFloat() / gridLines) + scrollPhase) % 1f
        val curvedProgress = progress * progress
        val y = horizonY + curvedProgress * (height - horizonY)
        val alpha = (sin(progress * PI.toFloat()) * 0.75f).coerceIn(0.02f, 0.80f)

        val ampIndex = (i * 2) % amplitudes.size
        val amp = amplitudes[ampIndex]

        drawLine(
            brush = Brush.horizontalGradient(
                listOf(Color.Transparent, primaryColor.copy(alpha = alpha), secondaryColor.copy(alpha = alpha), Color.Transparent)
            ),
            start = Offset(0f, y - amp * 18f * curvedProgress),
            end = Offset(width, y - amp * 18f * curvedProgress),
            strokeWidth = if (isDimmedAod) 1.3f else 1.8f + curvedProgress * 2f
        )
    }

    val vanishX = width / 2f
    for (i in 0..columns) {
        val bottomX = (i.toFloat() / columns) * width
        val ampIndex = i % amplitudes.size
        val amp = amplitudes[ampIndex]

        drawLine(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, primaryColor.copy(alpha = 0.4f), secondaryColor.copy(alpha = 0.8f)),
                startY = horizonY,
                endY = height
            ),
            start = Offset(vanishX, horizonY),
            end = Offset(bottomX, height - amp * 28f),
            strokeWidth = if (isDimmedAod) 1.3f else 2.2f
        )
    }
}

private data class VisualizerSpark(
    val angle: Float,
    val speed: Float,
    val baseDistance: Float,
    val radius: Float
)
