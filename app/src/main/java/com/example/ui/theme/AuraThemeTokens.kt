package com.example.ui.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * AuraLyrics Design System & Multi-Color Theme Tokens.
 *
 * This design system can be adopted across companion apps (music player, lockscreen widget,
 * audio visualizer, companion remote) to create a unified, immersive, eye-friendly companion ecosystem.
 */
object AuraThemeTokens {
    // 1. Signature Multi-Color Spectrum
    val Cyan = Color(0xFF00F2FE)            // Electric Aura Cyan
    val Blue = Color(0xFF4FACFE)            // Vibrant Sky Blue
    val Purple = Color(0xFF7F00FF)          // Deep Neon Violet
    val Magenta = Color(0xFFFF007F)         // Hot Punch Magenta
    val Coral = Color(0xFFF27121)           // Warm Sunset Amber

    // 2. Base Dark & Eye-Comfort Background Foundation
    val ObsidianVoid = Color(0xFF07090E)    // Nocturnal app background
    val MidnightSurface = Color(0xFF0C101A) // Low-glare dark container
    val GlassSurface = Color(0xFF101726)    // Translucent glass base
    val HighContrastText = Color(0xFFF8FAFC)
    val SubtitleText = Color(0xFF94A3B8)

    // 3. Multi-Color Gradients
    val MultiColorLinear = Brush.linearGradient(
        colors = listOf(Cyan, Blue, Purple, Magenta)
    )

    val MultiColorSweep = Brush.sweepGradient(
        colors = listOf(Cyan, Blue, Purple, Magenta, Cyan)
    )

    fun dynamicAuraFrameBrush(
        primary: Color = Cyan,
        secondary: Color = Blue,
        tertiary: Color = Purple,
        quaternary: Color = Magenta
    ): Brush {
        return Brush.linearGradient(
            colors = listOf(primary, secondary, tertiary, quaternary, primary),
            start = Offset(0f, 0f),
            end = Offset(400f, 400f)
        )
    }

    /**
     * Calculates an eye-comfort dark background derived from album artwork.
     * Prevents eye fatigue by capping perceived luminance below 0.10.
     */
    fun computeEyeComfortBackground(darkerShade: Color, dominantColor: Color): Color {
        val r = (darkerShade.red * 0.12f + dominantColor.red * 0.04f + 0.02f).coerceIn(0.02f, 0.14f)
        val g = (darkerShade.green * 0.12f + dominantColor.green * 0.04f + 0.02f).coerceIn(0.02f, 0.12f)
        val b = (darkerShade.blue * 0.15f + dominantColor.blue * 0.05f + 0.03f).coerceIn(0.03f, 0.16f)
        return Color(red = r, green = g, blue = b, alpha = 1.0f)
    }
}

/**
 * Modifier extension to apply signature Aura Color Framing with a multi-color gradient border
 * and subtle ambient aura glow.
 */
fun Modifier.auraColorFraming(
    strokeWidth: Dp = 1.5.dp,
    shape: Shape = RoundedCornerShape(16.dp),
    glowAlpha: Float = 0.35f,
    brush: Brush = AuraThemeTokens.MultiColorLinear
): Modifier = this
    .drawBehind {
        // Draw soft radiant ambient glow around frame
        if (glowAlpha > 0f) {
            val strokePx = strokeWidth.toPx()
            drawRoundRect(
                brush = brush,
                size = size,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(24f, 24f),
                style = Stroke(width = strokePx * 2.2f),
                alpha = glowAlpha
            )
        }
    }
    .border(
        border = BorderStroke(width = strokeWidth, brush = brush),
        shape = shape
    )
    .clip(shape)

/**
 * Reusable Glassmorphic Card with Signature Multi-Color Framing.
 * Perfect for song cards, lyric spotlight blocks, dialogs, and companion widgets.
 */
@Composable
fun AuraColorCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    strokeWidth: Dp = 1.5.dp,
    backgroundColor: Color = AuraThemeTokens.GlassSurface.copy(alpha = 0.72f),
    frameBrush: Brush = AuraThemeTokens.MultiColorLinear,
    showAmbientGlow: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .then(
                if (showAmbientGlow) {
                    Modifier.drawBehind {
                        drawRoundRect(
                            brush = frameBrush,
                            size = size,
                            style = Stroke(width = strokeWidth.toPx() * 3f),
                            alpha = 0.22f
                        )
                    }
                } else Modifier
            )
            .border(
                border = BorderStroke(width = strokeWidth, brush = frameBrush),
                shape = shape
            )
            .clip(shape)
            .background(backgroundColor),
        content = content
    )
}

/**
 * Status Pill with Multi-Color Framing for mode chips, badges, and companion connection tags.
 */
@Composable
fun AuraPillBadge(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(50),
    frameBrush: Brush = AuraThemeTokens.MultiColorLinear,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .border(
                border = BorderStroke(1.2.dp, frameBrush),
                shape = shape
            )
            .clip(shape)
            .background(Color(0xFF0F1424).copy(alpha = 0.82f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
        content = content
    )
}
