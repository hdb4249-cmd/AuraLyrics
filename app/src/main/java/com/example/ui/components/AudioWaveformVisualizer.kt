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
    val fillPath = remember { Path() }
    val strokePath1 = remember { Path() }
    val strokePath2 = remember { Path() }
    val strokePath3 = remember { Path() }
    val blobPath1 = remember { Path() }
    val blobPath2 = remember { Path() }
    val blobPath3 = remember { Path() }
    val ridgePath = remember { Path() }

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
        val baseTertiary = motionState.colorAt(2)
        // Preserve vivid hue & luminance in AOD (the AOD window hardware brightness already dims the display)
        val primaryColor = basePrimary.copy(alpha = (if (isDimmedAod) 0.94f else 1.0f) * energy)
        val secondaryColor = baseSecondary.copy(alpha = (if (isDimmedAod) 0.90f else 1.0f) * energy)
        val tertiaryColor = baseTertiary.copy(alpha = (if (isDimmedAod) 0.86f else 1.0f) * energy)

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
                    tertiaryColor = tertiaryColor,
                    isDimmedAod = isDimmedAod,
                    fillPath = fillPath,
                    strokePath1 = strokePath1,
                    strokePath2 = strokePath2,
                    strokePath3 = strokePath3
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
                    tertiaryColor = tertiaryColor,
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
                    tertiaryColor = tertiaryColor,
                    isDimmedAod = isDimmedAod,
                    blobPath1 = blobPath1,
                    blobPath2 = blobPath2,
                    blobPath3 = blobPath3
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
                    isDimmedAod = isDimmedAod,
                    ridgePath = ridgePath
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
                ((sin(phase * 0.55f + i * 0.22f) + 1f) * 0.5f * 0.24f + 0.12f).coerceIn(0.10f, 0.38f)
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
    tertiaryColor: Color,
    isDimmedAod: Boolean,
    fillPath: Path,
    strokePath1: Path,
    strokePath2: Path,
    strokePath3: Path
) {
    val centerY = height * 0.72f
    val baseWaveHeight = if (isDimmedAod) height * 0.125f else height * 0.14f
    val stepCount = amplitudes.size
    val stepX = width / (stepCount - 1)

    fillPath.reset()
    fillPath.apply {
        moveTo(0f, height)
        lineTo(0f, centerY)
        for (i in 0 until stepCount - 1) {
            val x1 = i * stepX
            val y1 = centerY - (amplitudes[i] * baseWaveHeight) + sin(phase + i * 0.36f) * 14f
            val x2 = (i + 1) * stepX
            val y2 = centerY - (amplitudes[i + 1] * baseWaveHeight) + sin(phase + (i + 1) * 0.36f) * 14f
            quadraticTo(x1, y1, (x1 + x2) / 2f, (y1 + y2) / 2f)
        }
        lineTo(width, centerY)
        lineTo(width, height)
        close()
    }

    drawPath(
        path = fillPath,
        brush = Brush.verticalGradient(
            colors = listOf(
                primaryColor.copy(alpha = if (isDimmedAod) 0.40f else 0.36f),
                secondaryColor.copy(alpha = if (isDimmedAod) 0.20f else 0.16f),
                Color.Transparent
            ),
            startY = centerY - baseWaveHeight,
            endY = height
        ),
        blendMode = BlendMode.Screen
    )

    // Ribbon 1 (Primary luminous crest with outer neon bloom + bright core)
    strokePath1.reset()
    strokePath1.apply {
        moveTo(0f, centerY - (amplitudes[0] * baseWaveHeight))
        for (i in 0 until stepCount - 1) {
            val x1 = i * stepX
            val y1 = centerY - (amplitudes[i] * baseWaveHeight) + sin(phase + i * 0.36f) * 14f
            val x2 = (i + 1) * stepX
            val y2 = centerY - (amplitudes[i + 1] * baseWaveHeight) + sin(phase + (i + 1) * 0.36f) * 14f
            quadraticTo(x1, y1, (x1 + x2) / 2f, (y1 + y2) / 2f)
        }
    }
    drawPath(
        path = strokePath1,
        brush = Brush.horizontalGradient(
            listOf(
                primaryColor.copy(alpha = if (isDimmedAod) 0.38f else 0.28f),
                secondaryColor.copy(alpha = if (isDimmedAod) 0.44f else 0.36f),
                primaryColor.copy(alpha = if (isDimmedAod) 0.38f else 0.28f)
            )
        ),
        style = Stroke(width = if (isDimmedAod) 11f else 12f, cap = StrokeCap.Round),
        blendMode = BlendMode.Screen
    )
    drawPath(
        path = strokePath1,
        brush = Brush.horizontalGradient(
            listOf(
                primaryColor.copy(alpha = 0.92f),
                Color.White.copy(alpha = if (isDimmedAod) 0.72f else 0.76f),
                secondaryColor.copy(alpha = 0.94f)
            )
        ),
        style = Stroke(width = if (isDimmedAod) 3.2f else 3.6f, cap = StrokeCap.Round)
    )

    // Ribbon 2 (Counter-phase harmonic silk curve)
    strokePath2.reset()
    strokePath2.apply {
        moveTo(0f, centerY + (amplitudes[0] * baseWaveHeight * 0.42f))
        for (i in 0 until stepCount - 1) {
            val x1 = i * stepX
            val amp1 = amplitudes[(stepCount - 1) - i]
            val y1 = centerY + (amp1 * baseWaveHeight * 0.42f) + sin(harmonicPhase + i * 0.45f) * 12f
            val x2 = (i + 1) * stepX
            val amp2 = amplitudes[(stepCount - 1) - (i + 1)]
            val y2 = centerY + (amp2 * baseWaveHeight * 0.42f) + sin(harmonicPhase + (i + 1) * 0.45f) * 12f
            quadraticTo(x1, y1, (x1 + x2) / 2f, (y1 + y2) / 2f)
        }
    }
    drawPath(
        path = strokePath2,
        brush = Brush.horizontalGradient(
            listOf(
                secondaryColor.copy(alpha = if (isDimmedAod) 0.62f else 0.48f),
                tertiaryColor.copy(alpha = if (isDimmedAod) 0.80f else 0.68f),
                secondaryColor.copy(alpha = if (isDimmedAod) 0.62f else 0.48f)
            )
        ),
        style = Stroke(width = if (isDimmedAod) 2.4f else 2.8f, cap = StrokeCap.Round)
    )

    // Ribbon 3 + peak glow nodes
    strokePath3.reset()
    strokePath3.apply {
        val lowerY = height * 0.80f
        moveTo(0f, lowerY)
        for (i in 0 until stepCount - 1) {
            val x1 = i * stepX
            val y1 = lowerY + cos(phase * 0.7f + i * 0.28f) * (8f + amplitudes[i] * 12f)
            val x2 = (i + 1) * stepX
            val y2 = lowerY + cos(phase * 0.7f + (i + 1) * 0.28f) * (8f + amplitudes[i + 1] * 12f)
            quadraticTo(x1, y1, (x1 + x2) / 2f, (y1 + y2) / 2f)
        }
    }
    drawPath(
        path = strokePath3,
        brush = Brush.horizontalGradient(
            listOf(Color.Transparent, tertiaryColor.copy(alpha = if (isDimmedAod) 0.52f else 0.48f), Color.Transparent)
        ),
        style = Stroke(width = if (isDimmedAod) 2.0f else 2.2f, cap = StrokeCap.Round)
    )

    for (i in 2 until stepCount - 2 step 5) {
        if (amplitudes[i] > 0.38f) {
            val nx = i * stepX
            val ny = centerY - (amplitudes[i] * baseWaveHeight) + sin(phase + i * 0.36f) * 14f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.60f), primaryColor.copy(alpha = 0.32f), Color.Transparent),
                    center = Offset(nx, ny),
                    radius = 12f
                ),
                radius = 12f,
                center = Offset(nx, ny),
                blendMode = BlendMode.Screen
            )
        }
    }
}

private fun DrawScope.drawRadialPulse(
    width: Float,
    height: Float,
    amplitudes: FloatArray,
    phase: Float,
    primaryColor: Color,
    secondaryColor: Color,
    tertiaryColor: Color,
    sparks: List<VisualizerSpark>,
    isDimmedAod: Boolean
) {
    val cx = width / 2f
    val cy = height * 0.50f
    val minDim = min(width, height)
    val baseRadius = minDim * 0.30f
    val maxBarLength = minDim * 0.16f

    val avgEnergy = amplitudes.average().toFloat()
    val glowRadius = (minDim * (0.48f + avgEnergy * 0.18f)).coerceAtLeast(1f)

    // Soft atmospheric radial nebula behind radial rays (no harsh wireframe center circle)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                primaryColor.copy(alpha = if (isDimmedAod) 0.30f else 0.24f),
                secondaryColor.copy(alpha = if (isDimmedAod) 0.16f else 0.14f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = glowRadius
        ),
        radius = glowRadius,
        center = Offset(cx, cy),
        blendMode = BlendMode.Screen
    )

    // Subtle segmented outer orbital arcs framing the periphery cleanly
    val arcR = baseRadius * 0.94f
    val arcRot = (phase * 18f) % 360f
    for (seg in 0 until 3) {
        drawArc(
            color = (if (seg % 2 == 0) primaryColor else secondaryColor).copy(alpha = if (isDimmedAod) 0.46f else 0.32f),
            startAngle = arcRot + seg * 120f,
            sweepAngle = 52f,
            useCenter = false,
            topLeft = Offset(cx - arcR, cy - arcR),
            size = Size(arcR * 2f, arcR * 2f),
            style = Stroke(width = if (isDimmedAod) 2.2f else 2.4f, cap = StrokeCap.Round)
        )
    }

    // 48 glowing dual-pass equalizer rays radiating outward
    val barCount = 48
    val angleStep = (2f * PI / barCount).toFloat()
    for (i in 0 until barCount) {
        val angle = i * angleStep + (phase * 0.07f)
        val amp = amplitudes[(i * amplitudes.size) / barCount]
        val barLength = (maxBarLength * (0.28f + amp * 0.95f))

        val startR = baseRadius
        val endR = baseRadius + barLength
        val startX = cx + cos(angle) * startR
        val startY = cy + sin(angle) * startR
        val endX = cx + cos(angle) * endR
        val endY = cy + sin(angle) * endR

        val tipColor = if (i % 3 == 0) tertiaryColor else secondaryColor
        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(
                    primaryColor.copy(alpha = if (isDimmedAod) 0.34f else 0.28f),
                    tipColor.copy(alpha = if (isDimmedAod) 0.16f else 0.12f),
                    Color.Transparent
                ),
                start = Offset(startX, startY),
                end = Offset(endX, endY)
            ),
            start = Offset(startX, startY),
            end = Offset(endX, endY),
            strokeWidth = if (isDimmedAod) 7.5f else 8.0f,
            cap = StrokeCap.Round,
            blendMode = BlendMode.Screen
        )
        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(
                    primaryColor.copy(alpha = if (isDimmedAod) 0.84f else 0.78f),
                    tipColor.copy(alpha = if (isDimmedAod) 0.42f else 0.34f),
                    Color.Transparent
                ),
                start = Offset(startX, startY),
                end = Offset(endX, endY)
            ),
            start = Offset(startX, startY),
            end = Offset(endX, endY),
            strokeWidth = if (isDimmedAod) 3.0f else 3.2f,
            cap = StrokeCap.Round
        )
    }

    sparks.forEach { spark ->
        val dynamicDistance = baseRadius + maxBarLength * 0.72f + (spark.baseDistance + sin(phase * spark.speed) * 18f)
        val px = cx + cos(spark.angle + phase * 0.10f) * dynamicDistance
        val py = cy + sin(spark.angle + phase * 0.10f) * dynamicDistance
        val alpha = ((sin(phase * spark.speed) + 1f) * 0.5f * 0.58f + 0.22f).coerceIn(0f, 0.82f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = alpha), primaryColor.copy(alpha = alpha * 0.45f), Color.Transparent),
                center = Offset(px, py),
                radius = spark.radius * 3f
            ),
            radius = spark.radius * 3f,
            center = Offset(px, py),
            blendMode = BlendMode.Screen
        )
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
    val barWidth = barSpacing * 0.58f
    val startX = (width - totalAvailableWidth) / 2f
    // Lower horizon & compact vertical footprint so center lyrics stay crisp and unobstructed
    val centerY = height * 0.80f
    val maxHeight = if (isDimmedAod) height * 0.125f else height * 0.135f

    // Soft studio horizon glow strip
    drawLine(
        brush = Brush.horizontalGradient(
            listOf(
                Color.Transparent,
                primaryColor.copy(alpha = if (isDimmedAod) 0.52f else 0.44f),
                secondaryColor.copy(alpha = if (isDimmedAod) 0.48f else 0.40f),
                Color.Transparent
            )
        ),
        start = Offset(startX * 0.5f, centerY),
        end = Offset(width - startX * 0.5f, centerY),
        strokeWidth = if (isDimmedAod) 1.8f else 1.8f
    )

    for (i in 0 until barCount) {
        val x = startX + i * barSpacing + (barSpacing - barWidth) / 2f
        val amp = amplitudes[i]
        val barH = (amp * maxHeight).coerceAtLeast(8f)
        val topHalf = barH * 0.68f
        val bottomReflection = barH * 0.42f
        val barTop = centerY - topHalf

        drawRoundRect(
            color = primaryColor.copy(alpha = if (isDimmedAod) 0.26f else 0.20f),
            topLeft = Offset(x - 2f, barTop - 2f),
            size = Size(barWidth + 4f, topHalf + 4f),
            cornerRadius = CornerRadius((barWidth + 4f) / 2f, (barWidth + 4f) / 2f),
            blendMode = BlendMode.Screen
        )

        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    primaryColor.copy(alpha = if (isDimmedAod) 0.88f else 0.88f),
                    secondaryColor.copy(alpha = if (isDimmedAod) 0.66f else 0.64f)
                ),
                startY = barTop,
                endY = centerY
            ),
            topLeft = Offset(x, barTop),
            size = Size(barWidth, topHalf),
            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
        )

        // Mirrored downward studio reflection
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    secondaryColor.copy(alpha = if (isDimmedAod) 0.40f else 0.36f),
                    Color.Transparent
                ),
                startY = centerY + 2f,
                endY = centerY + 2f + bottomReflection
            ),
            topLeft = Offset(x, centerY + 2f),
            size = Size(barWidth, bottomReflection),
            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
        )

        // Soft glowing peak gem indicator
        val peakAmp = peakHolds[i]
        val peakY = centerY - (peakAmp * maxHeight * 0.68f).coerceAtLeast(8f) - 5f
        val gemCenter = Offset(x + barWidth / 2f, peakY)
        drawCircle(
            color = primaryColor.copy(alpha = if (isDimmedAod) 0.82f else 0.74f),
            radius = barWidth * 0.34f,
            center = gemCenter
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
    tertiaryColor: Color,
    isDimmedAod: Boolean,
    blobPath1: Path,
    blobPath2: Path,
    blobPath3: Path
) {
    val cx = width / 2f
    val cy = height * 0.50f
    val baseRadius = min(width, height) * 0.27f
    val pointCount = 24
    val angleStep = (2f * PI / pointCount).toFloat()

    fun buildBlobPath(targetPath: Path, offsetX: Float, offsetY: Float, radiusMul: Float, dir: Float, phaseShift: Float): Path {
        val points = ArrayList<Offset>(pointCount)
        for (i in 0 until pointCount) {
            val angle = i * angleStep + (phase * 0.11f * dir)
            val ampIndex = (i * 2) % amplitudes.size
            val amp = amplitudes[ampIndex]
            val distortion = sin(phase * 1.25f * dir + i * 1.05f + phaseShift) * 22f +
                cos(harmonicPhase * 1.65f + i * 0.80f) * 14f
            val r = baseRadius * radiusMul + (amp * 44f) + distortion
            points.add(Offset(cx + offsetX + cos(angle) * r, cy + offsetY + sin(angle) * r))
        }
        targetPath.reset()
        val startMidX = (points.last().x + points[0].x) * 0.5f
        val startMidY = (points.last().y + points[0].y) * 0.5f
        targetPath.moveTo(startMidX, startMidY)
        for (i in 0 until pointCount) {
            val current = points[i]
            val next = points[(i + 1) % pointCount]
            targetPath.quadraticTo(current.x, current.y, (current.x + next.x) * 0.5f, (current.y + next.y) * 0.5f)
        }
        targetPath.close()
        return targetPath
    }

    val blob1 = buildBlobPath(blobPath1, sin(phase * 0.42f) * 18f, cos(harmonicPhase * 0.35f) * 12f, 1.02f, 1f, 0f)
    val blob2 = buildBlobPath(blobPath2, -sin(phase * 0.36f) * 20f, -cos(harmonicPhase * 0.42f) * 14f, 0.88f, -1f, 1.4f)
    val blob3 = buildBlobPath(blobPath3, cos(phase * 0.32f) * 16f, sin(harmonicPhase * 0.38f) * 16f, 0.72f, 1f, 2.8f)

    drawPath(
        path = blob1,
        brush = Brush.radialGradient(
            colors = listOf(
                primaryColor.copy(alpha = if (isDimmedAod) 0.44f else 0.38f),
                secondaryColor.copy(alpha = if (isDimmedAod) 0.24f else 0.18f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = baseRadius * 1.9f
        ),
        blendMode = BlendMode.Screen
    )

    drawPath(
        path = blob1,
        brush = Brush.sweepGradient(
            colors = listOf(
                primaryColor.copy(alpha = if (isDimmedAod) 0.68f else 0.52f),
                secondaryColor.copy(alpha = if (isDimmedAod) 0.50f else 0.36f),
                tertiaryColor.copy(alpha = if (isDimmedAod) 0.58f else 0.44f),
                primaryColor.copy(alpha = if (isDimmedAod) 0.68f else 0.52f)
            ),
            center = Offset(cx, cy)
        ),
        style = Stroke(width = if (isDimmedAod) 2.4f else 2.4f, cap = StrokeCap.Round)
    )

    drawPath(
        path = blob2,
        brush = Brush.radialGradient(
            colors = listOf(
                secondaryColor.copy(alpha = if (isDimmedAod) 0.38f else 0.34f),
                tertiaryColor.copy(alpha = if (isDimmedAod) 0.20f else 0.16f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = baseRadius * 1.75f
        ),
        blendMode = BlendMode.Screen
    )

    drawPath(
        path = blob3,
        brush = Brush.radialGradient(
            colors = listOf(
                tertiaryColor.copy(alpha = if (isDimmedAod) 0.34f else 0.28f),
                primaryColor.copy(alpha = if (isDimmedAod) 0.16f else 0.12f),
                Color.Transparent
            ),
            center = Offset(cx, cy),
            radius = baseRadius * 1.55f
        ),
        blendMode = BlendMode.Screen
    )

    for (d in 0 until 8) {
        val a = phase * 0.4f + d * (PI.toFloat() / 4f)
        val dist = baseRadius * 1.25f + sin(harmonicPhase + d) * 26f
        val dx = cx + cos(a) * dist
        val dy = cy + sin(a) * dist
        val dropletColor = if (d % 2 == 0) primaryColor else tertiaryColor
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(dropletColor.copy(alpha = if (isDimmedAod) 0.56f else 0.44f), Color.Transparent),
                center = Offset(dx, dy),
                radius = 18f
            ),
            radius = 18f,
            center = Offset(dx, dy),
            blendMode = BlendMode.Screen
        )
    }
}

private fun DrawScope.drawCyberWarpGrid(
    width: Float,
    height: Float,
    amplitudes: FloatArray,
    scrollPhase: Float,
    primaryColor: Color,
    secondaryColor: Color,
    isDimmedAod: Boolean,
    ridgePath: Path
) {
    val horizonY = height * 0.62f
    val gridLines = 14
    val columns = 16

    // Horizon atmospheric bloom
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                primaryColor.copy(alpha = if (isDimmedAod) 0.30f else 0.26f),
                secondaryColor.copy(alpha = if (isDimmedAod) 0.18f else 0.14f),
                Color.Transparent
            ),
            startY = horizonY - height * 0.09f,
            endY = horizonY + height * 0.15f
        ),
        blendMode = BlendMode.Screen
    )

    // Audio-reactive synthwave horizon ridge
    ridgePath.reset()
    ridgePath.apply {
        val ridgeStepX = width / (amplitudes.size - 1)
        moveTo(0f, horizonY)
        for (i in 0 until amplitudes.size) {
            val rx = i * ridgeStepX
            val ry = horizonY - amplitudes[i] * (if (isDimmedAod) 24f else 28f)
            lineTo(rx, ry)
        }
    }
    drawPath(
        path = ridgePath,
        brush = Brush.horizontalGradient(
            listOf(
                Color.Transparent,
                primaryColor.copy(alpha = if (isDimmedAod) 0.84f else 0.78f),
                secondaryColor.copy(alpha = if (isDimmedAod) 0.78f else 0.72f),
                Color.Transparent
            )
        ),
        style = Stroke(width = if (isDimmedAod) 2.2f else 2.2f, cap = StrokeCap.Round)
    )

    // Continuously receding horizontal grid lines flowing toward camera
    for (i in 0 until gridLines) {
        val progress = ((i.toFloat() / gridLines) + scrollPhase) % 1f
        val curvedProgress = progress * progress
        val y = horizonY + curvedProgress * (height - horizonY)
        val alpha = (sin(progress * PI.toFloat()) * (if (isDimmedAod) 0.72f else 0.68f)).coerceIn(0.08f, 0.82f)

        val ampIndex = (i * 2) % amplitudes.size
        val amp = amplitudes[ampIndex]

        drawLine(
            brush = Brush.horizontalGradient(
                listOf(Color.Transparent, primaryColor.copy(alpha = alpha), secondaryColor.copy(alpha = alpha), Color.Transparent)
            ),
            start = Offset(0f, y - amp * 14f * curvedProgress),
            end = Offset(width, y - amp * 14f * curvedProgress),
            strokeWidth = 1.5f + curvedProgress * 1.9f
        )
    }

    val vanishX = width / 2f
    for (i in 0..columns) {
        val bottomX = (i.toFloat() / columns) * width
        val ampIndex = i % amplitudes.size
        val amp = amplitudes[ampIndex]

        drawLine(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Transparent,
                    primaryColor.copy(alpha = if (isDimmedAod) 0.44f else 0.36f),
                    secondaryColor.copy(alpha = if (isDimmedAod) 0.72f else 0.66f)
                ),
                startY = horizonY,
                endY = height
            ),
            start = Offset(vanishX, horizonY),
            end = Offset(bottomX, height - amp * 20f),
            strokeWidth = 1.8f
        )

        if (i % 3 == 0) {
            val pulseFrac = ((scrollPhase * 1.3f + i * 0.17f) % 1f).let { it * it }
            val px = vanishX + (bottomX - vanishX) * pulseFrac
            val py = horizonY + ((height - amp * 20f) - horizonY) * pulseFrac
            drawCircle(
                color = Color.White.copy(alpha = sin(pulseFrac * PI.toFloat()).coerceIn(0f, 0.78f)),
                radius = 2.6f,
                center = Offset(px, py)
            )
        }
    }
}

private data class VisualizerSpark(
    val angle: Float,
    val speed: Float,
    val baseDistance: Float,
    val radius: Float
)
