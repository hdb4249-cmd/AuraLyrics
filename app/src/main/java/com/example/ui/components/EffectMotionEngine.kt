package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.example.service.MediaStateHolder
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.max

/**
 * Ensures any palette stop (especially deep user theme colors or dark album art hues)
 * stays vividly luminous against pure OLED black (#000000) and dimmed AOD hardware brightness
 * without washing out its hue.
 */
private fun ensureLuminousForOled(color: Color, isAodMode: Boolean): Color {
    val luminance = 0.2126f * color.red + 0.7152f * color.green + 0.0722f * color.blue
    val minLuminance = if (isAodMode) 0.34f else 0.20f
    if (luminance >= minLuminance) {
        return if (isAodMode) {
            // Subtle vibrancy/brightness polish on dimmed AOD screens while keeping exact hue
            lerp(color, Color.White, 0.10f).copy(alpha = 1f)
        } else {
            color.copy(alpha = 1f)
        }
    }
    // Preserve hue chroma by scaling RGB channels up toward peak saturation first, then gentle white lift
    val maxCh = max(color.red, max(color.green, color.blue))
    val chromaBoosted = if (maxCh > 0.04f) {
        val gain = (0.92f / maxCh).coerceIn(1f, 3.5f)
        Color(
            red = (color.red * gain).coerceIn(0f, 1f),
            green = (color.green * gain).coerceIn(0f, 1f),
            blue = (color.blue * gain).coerceIn(0f, 1f),
            alpha = 1f
        )
    } else {
        color.copy(alpha = 1f)
    }
    val boostedLum = 0.2126f * chromaBoosted.red + 0.7152f * chromaBoosted.green + 0.0722f * chromaBoosted.blue
    if (boostedLum >= minLuminance) return chromaBoosted
    val liftNeeded = ((minLuminance - boostedLum) / (1f - boostedLum).coerceAtLeast(0.01f)).coerceIn(0.12f, 0.58f)
    return lerp(chromaBoosted, Color.White, liftNeeded).copy(alpha = 1f)
}

/**
 * Shared runtime motion and musical synchronization state for all in-app,
 * screensaver, and Always-On Display (AOD) background visualizers.
 *
 * Exposes monotonic draw-only clock values and State-backed palette stops so
 * Canvas scopes update cleanly at 60/120Hz without triggering Compose recompositions
 * or loop-wrap jumps.
 */
@Stable
class EffectMotionState(
    val clockSeconds: State<Float>,
    val frameDt: State<Float>,
    val motionSpeed: State<Float>,
    val energyScale: State<Float>,
    val linePulse: State<Float>,
    private val paletteStates: List<State<Color>>,
    val isPlaying: Boolean
) {
    fun colorAt(index: Int): Color {
        if (paletteStates.isEmpty()) return Color.White
        return paletteStates[index.mod(paletteStates.size)].value
    }
}

/**
 * Tracks monotonic elapsed seconds (with smooth play/pause tempo inertia and
 * capped frame delta <= 50ms), active lyric line transition micro-pulses, and
 * smoothly cross-faded multi-stop user-theme or album-synced colors.
 */
@Composable
fun rememberEffectMotionState(
    primaryColor: Color,
    secondaryColor: Color,
    auraColors: List<Color> = emptyList(),
    isPlaying: Boolean = true,
    isAodMode: Boolean = false,
    activeLineIndex: Int? = null
): EffectMotionState {
    // Smooth play/pause velocity damping so transitions stay fluid and clearly visible in AOD
    val motionSpeedState = animateFloatAsState(
        targetValue = if (isPlaying) {
            if (isAodMode) 0.82f else 1.0f
        } else {
            if (isAodMode) 0.34f else 0.30f
        },
        animationSpec = tween(durationMillis = 950, easing = FastOutSlowInEasing),
        label = "effect_motion_speed"
    )

    // Preserve clear luminance in AOD even when paused (screen hardware brightness already dims AOD)
    val energyScaleState = animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else if (isAodMode) 0.84f else 0.72f,
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "effect_energy_scale"
    )

    // Gentle decaying bloom whenever the active lyric line advances during playback
    // Collected inside LaunchedEffect so frequent progress updates never cause recomposition.
    val linePulseAnimatable = remember { Animatable(0f) }
    LaunchedEffect(activeLineIndex, isPlaying) {
        if (!isPlaying) {
            linePulseAnimatable.animateTo(0f, animationSpec = tween(400))
            return@LaunchedEffect
        }
        if (activeLineIndex != null) {
            if (activeLineIndex >= 0) {
                linePulseAnimatable.snapTo(1f)
                linePulseAnimatable.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 720, easing = FastOutSlowInEasing)
                )
            }
        } else {
            var isFirstEmission = true
            combine(
                MediaStateHolder.lyrics,
                MediaStateHolder.playbackProgress,
                MediaStateHolder.lyricsOffset
            ) { lyrics, progress, offset ->
                if (lyrics.isEmpty()) -1
                else {
                    val adjusted = (progress + offset).coerceAtLeast(0L)
                    lyrics.indexOfLast { it.timeMs <= adjusted }
                }
            }
                .distinctUntilChanged()
                .collect { lineIdx ->
                    if (isFirstEmission) {
                        isFirstEmission = false
                    } else if (lineIdx >= 0) {
                        launch {
                            linePulseAnimatable.snapTo(1f)
                            linePulseAnimatable.animateTo(
                                targetValue = 0f,
                                animationSpec = tween(durationMillis = 720, easing = FastOutSlowInEasing)
                            )
                        }
                    }
                }
        }
    }

    // Smoothly cross-faded 5-stop palette:
    // - When auraColors is non-empty (Album Cover Sync ON): anchor primary/secondary and blend live album stops.
    // - When auraColors is empty (User Color Combination selected): derive all 5 stops strictly from user theme colors.
    val midBlend = lerp(primaryColor, secondaryColor, 0.50f)
    val rawStop0 = ensureLuminousForOled(primaryColor, isAodMode)
    val rawStop1 = ensureLuminousForOled(secondaryColor, isAodMode)
    val rawStop2 = ensureLuminousForOled(
        if (auraColors.isNotEmpty()) auraColors.getOrNull(2) ?: midBlend else midBlend,
        isAodMode
    )
    val rawStop3 = ensureLuminousForOled(
        if (auraColors.isNotEmpty()) {
            auraColors.getOrNull(0) ?: lerp(primaryColor, Color.White, 0.20f)
        } else {
            lerp(primaryColor, Color.White, 0.22f)
        },
        isAodMode
    )
    val rawStop4 = ensureLuminousForOled(
        if (auraColors.isNotEmpty()) {
            auraColors.getOrNull(1) ?: lerp(secondaryColor, primaryColor, 0.30f)
        } else {
            lerp(secondaryColor, primaryColor, 0.30f)
        },
        isAodMode
    )

    val colorSpec = tween<Color>(durationMillis = 850, easing = FastOutSlowInEasing)
    val c0State = animateColorAsState(rawStop0, colorSpec, label = "aura_c0")
    val c1State = animateColorAsState(rawStop1, colorSpec, label = "aura_c1")
    val c2State = animateColorAsState(rawStop2, colorSpec, label = "aura_c2")
    val c3State = animateColorAsState(rawStop3, colorSpec, label = "aura_c3")
    val c4State = animateColorAsState(rawStop4, colorSpec, label = "aura_c4")

    // Monotonic elapsed time scaled by current speed multiplier (reads only in DrawScope)
    val clockSeconds = remember { mutableFloatStateOf(0f) }
    val frameDt = remember { mutableFloatStateOf(0.016f) }
    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    frameDt.floatValue = dt
                    clockSeconds.floatValue += dt * motionSpeedState.value
                }
                lastNanos = frameNanos
            }
        }
    }

    return remember(isPlaying) {
        EffectMotionState(
            clockSeconds = clockSeconds,
            frameDt = frameDt,
            motionSpeed = motionSpeedState,
            energyScale = energyScaleState,
            linePulse = linePulseAnimatable.asState(),
            paletteStates = listOf(c0State, c1State, c2State, c3State, c4State),
            isPlaying = isPlaying
        )
    }
}

/**
 * Helper for periodic phase (in radians) derived from monotonic seconds without loop discontinuities.
 */
fun phaseFromSeconds(seconds: Float, periodSeconds: Float): Float {
    if (periodSeconds <= 0f) return 0f
    return (seconds / periodSeconds) * (2f * PI.toFloat())
}
