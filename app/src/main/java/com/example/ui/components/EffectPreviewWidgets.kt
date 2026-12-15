package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.UserSettingsEntity
import com.example.ui.theme.VisualThemePreset
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Custom procedural miniature Canvas badge representing each audio visualizer or ambient effect.
 * Used across AestheticsTab and AodTab so effect cards look visually rich instead of plain text buttons.
 */
@Composable
fun EffectMiniCanvasBadge(
    effectKey: String,
    primaryColor: Color,
    secondaryColor: Color,
    isSelected: Boolean,
    modifier: Modifier = Modifier
) {
    val clean = effectKey.trim().lowercase()
    val accent = if (isSelected) primaryColor else primaryColor.copy(alpha = 0.8f)
    val sec = if (isSelected) secondaryColor else secondaryColor.copy(alpha = 0.72f)

    Box(
        modifier = modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        accent.copy(alpha = if (isSelected) 0.24f else 0.12f),
                        Color(0xFF0A0B10)
                    )
                )
            )
            .border(
                width = 1.dp,
                color = if (isSelected) accent.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.10f),
                shape = RoundedCornerShape(10.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(4.dp)) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f

            when {
                clean == "none" || clean == "off" || clean.contains("oled black") -> {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.22f),
                        radius = w * 0.34f,
                        style = Stroke(width = 1.4.dp.toPx())
                    )
                    drawLine(
                        color = Color.White.copy(alpha = 0.35f),
                        start = Offset(cx - w * 0.22f, cy + h * 0.22f),
                        end = Offset(cx + w * 0.22f, cy - h * 0.22f),
                        strokeWidth = 1.4.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
                clean.contains("waveform") -> {
                    val p = Path().apply {
                        moveTo(0f, cy)
                        cubicTo(w * 0.2f, cy - h * 0.42f, w * 0.35f, cy + h * 0.42f, cx, cy)
                        cubicTo(w * 0.65f, cy - h * 0.42f, w * 0.8f, cy + h * 0.42f, w, cy)
                    }
                    drawPath(
                        path = p,
                        brush = Brush.horizontalGradient(listOf(accent, sec)),
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                clean.contains("radial") -> {
                    val rays = 10
                    val innerR = w * 0.18f
                    val outerR = w * 0.46f
                    for (i in 0 until rays) {
                        val a = (i.toFloat() / rays) * 2f * PI.toFloat()
                        val r2 = if (i % 2 == 0) outerR else outerR * 0.72f
                        drawLine(
                            color = if (i % 2 == 0) accent else sec,
                            start = Offset(cx + cos(a) * innerR, cy + sin(a) * innerR),
                            end = Offset(cx + cos(a) * r2, cy + sin(a) * r2),
                            strokeWidth = 1.6.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
                clean.contains("bar") -> {
                    val heights = floatArrayOf(0.45f, 0.85f, 0.62f, 0.92f, 0.50f)
                    val barW = w / 8f
                    val gap = w / 5f
                    heights.forEachIndexed { idx, frac ->
                        val bx = idx * gap + (gap - barW) / 2f
                        val bh = h * frac
                        drawRoundRect(
                            brush = Brush.verticalGradient(listOf(accent, sec)),
                            topLeft = Offset(bx, h - bh),
                            size = Size(barW, bh),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                        )
                    }
                }
                clean.contains("plasma") || clean.contains("liquid") -> {
                    drawCircle(
                        brush = Brush.radialGradient(listOf(accent, sec.copy(alpha = 0.3f), Color.Transparent)),
                        radius = w * 0.46f,
                        center = Offset(cx - w * 0.08f, cy - h * 0.06f)
                    )
                    drawCircle(
                        brush = Brush.radialGradient(listOf(sec, accent.copy(alpha = 0.2f), Color.Transparent)),
                        radius = w * 0.36f,
                        center = Offset(cx + w * 0.12f, cy + h * 0.10f)
                    )
                }
                clean.contains("grid") || clean.contains("warp") -> {
                    val horY = h * 0.36f
                    drawLine(accent, Offset(0f, horY), Offset(w, horY), strokeWidth = 1.2.dp.toPx())
                    for (i in 0..4) {
                        val bx = (i / 4f) * w
                        drawLine(sec.copy(alpha = 0.8f), Offset(cx, horY), Offset(bx, h), strokeWidth = 1.dp.toPx())
                    }
                    drawLine(accent.copy(alpha = 0.7f), Offset(0f, h * 0.68f), Offset(w, h * 0.68f), strokeWidth = 1.dp.toPx())
                }
                clean.contains("aurora") || clean == "wave" -> {
                    for (row in 0..1) {
                        val yOff = cy + (row - 0.5f) * h * 0.28f
                        val p = Path().apply {
                            moveTo(0f, yOff)
                            quadraticTo(w * 0.32f, yOff - h * 0.25f, cx, yOff)
                            quadraticTo(w * 0.70f, yOff + h * 0.25f, w, yOff)
                        }
                        drawPath(
                            path = p,
                            color = if (row == 0) accent else sec,
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
                clean.contains("starfield") -> {
                    val pts = listOf(
                        Offset(w * 0.18f, h * 0.24f),
                        Offset(w * 0.82f, h * 0.20f),
                        Offset(w * 0.22f, h * 0.80f),
                        Offset(w * 0.84f, h * 0.76f)
                    )
                    pts.forEachIndexed { i, p ->
                        drawLine(
                            color = if (i % 2 == 0) accent else Color.White.copy(alpha = 0.85f),
                            start = Offset(cx, cy),
                            end = p,
                            strokeWidth = 1.3.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
                clean.contains("matrix") -> {
                    val cols = floatArrayOf(0.22f, 0.50f, 0.78f)
                    cols.forEachIndexed { idx, rx ->
                        val x = w * rx
                        val startY = if (idx == 1) h * 0.1f else h * 0.22f
                        drawLine(accent.copy(alpha = 0.45f), Offset(x, startY), Offset(x, h * 0.82f), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
                        drawCircle(Color.White, radius = 1.6.dp.toPx(), center = Offset(x, h * 0.84f))
                    }
                }
                clean.contains("bokeh") || clean.contains("bubble") -> {
                    drawCircle(accent.copy(alpha = 0.35f), radius = w * 0.26f, center = Offset(cx - w * 0.12f, cy + h * 0.08f))
                    drawCircle(accent, radius = w * 0.26f, center = Offset(cx - w * 0.12f, cy + h * 0.08f), style = Stroke(1.2.dp.toPx()))
                    drawCircle(sec.copy(alpha = 0.35f), radius = w * 0.20f, center = Offset(cx + w * 0.18f, cy - h * 0.14f))
                    drawCircle(Color.White.copy(alpha = 0.75f), radius = w * 0.20f, center = Offset(cx + w * 0.18f, cy - h * 0.14f), style = Stroke(1.dp.toPx()))
                }
                clean.contains("comet") -> {
                    drawLine(
                        brush = Brush.linearGradient(listOf(Color.Transparent, accent, Color.White), start = Offset(w * 0.15f, h * 0.2f), end = Offset(w * 0.8f, h * 0.8f)),
                        start = Offset(w * 0.15f, h * 0.2f),
                        end = Offset(w * 0.8f, h * 0.8f),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(Color.White, radius = 2.2.dp.toPx(), center = Offset(w * 0.8f, h * 0.8f))
                }
                clean.contains("shower") -> {
                    for (i in 0..2) {
                        val sx = w * (0.22f + i * 0.26f)
                        val sy = h * (0.14f + (i % 2) * 0.16f)
                        drawLine(if (i % 2 == 0) accent else sec, Offset(sx, sy), Offset(sx + w * 0.08f, sy + h * 0.45f), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
                    }
                }
                clean.contains("ember") -> {
                    val dots = listOf(Offset(w * 0.28f, h * 0.74f), Offset(w * 0.56f, h * 0.42f), Offset(w * 0.72f, h * 0.66f), Offset(w * 0.44f, h * 0.20f))
                    dots.forEachIndexed { idx, o ->
                        drawCircle(if (idx % 2 == 0) sec else accent, radius = (1.6f + (idx % 2) * 0.8f).dp.toPx(), center = o)
                    }
                }
                clean.contains("particle") || clean.contains("constellation") || clean.contains("space") -> {
                    val p1 = Offset(w * 0.22f, h * 0.70f)
                    val p2 = Offset(w * 0.52f, h * 0.26f)
                    val p3 = Offset(w * 0.80f, h * 0.62f)
                    drawLine(accent.copy(alpha = 0.65f), p1, p2, strokeWidth = 1.dp.toPx())
                    drawLine(sec.copy(alpha = 0.65f), p2, p3, strokeWidth = 1.dp.toPx())
                    listOf(p1, p2, p3).forEach {
                        drawCircle(Color.White, radius = 1.8.dp.toPx(), center = it)
                    }
                }
                else -> {
                    // Velvet Aura / Pulse
                    drawCircle(
                        brush = Brush.radialGradient(listOf(accent.copy(alpha = 0.85f), sec.copy(alpha = 0.28f), Color.Transparent)),
                        radius = w * 0.48f,
                        center = Offset(cx, cy)
                    )
                    drawCircle(Color.White.copy(alpha = 0.9f), radius = 2.dp.toPx(), center = Offset(cx, cy))
                }
            }
        }
    }
}

/**
 * Miniature pitch-black OLED glyph badge visualizing each of the 8 Always-On Display clock styles.
 */
@Composable
fun AodClockMiniBadge(
    styleName: String,
    primaryColor: Color,
    secondaryColor: Color,
    isSelected: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) primaryColor else Color.White.copy(alpha = 0.14f),
                shape = RoundedCornerShape(12.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        when (styleName) {
            "Glowing Ring" -> {
                Canvas(modifier = Modifier.fillMaxSize().padding(7.dp)) {
                    drawCircle(secondaryColor.copy(alpha = 0.25f), style = Stroke(2.2.dp.toPx()))
                    drawArc(
                        brush = Brush.sweepGradient(listOf(primaryColor, secondaryColor, primaryColor)),
                        startAngle = -90f,
                        sweepAngle = 250f,
                        useCenter = false,
                        style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                Text("12", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
            }
            "Typographic Stack" -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("12", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Black, lineHeight = 11.sp)
                    Text("45", color = primaryColor, fontSize = 11.sp, fontWeight = FontWeight.Black, lineHeight = 11.sp)
                }
            }
            "Cyber Deck" -> {
                Text(
                    text = "[12:45]",
                    color = primaryColor,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.2.sp
                )
            }
            "Celestial Orbit" -> {
                Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                    val r = size.minDimension / 2f
                    drawCircle(primaryColor.copy(alpha = 0.35f), radius = r, style = Stroke(1.2.dp.toPx()))
                    drawCircle(secondaryColor.copy(alpha = 0.45f), radius = r * 0.65f, style = Stroke(1.dp.toPx()))
                    drawCircle(Color.White, radius = 2.dp.toPx(), center = Offset(center.x + r, center.y))
                    drawCircle(primaryColor, radius = 2.2.dp.toPx(), center = Offset(center.x - r * 0.45f, center.y - r * 0.45f))
                }
            }
            "Neon Horizon" -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("12:45", color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(3.dp))
                    Box(
                        modifier = Modifier
                            .width(28.dp)
                            .height(2.5.dp)
                            .background(Brush.horizontalGradient(listOf(Color.Transparent, primaryColor, secondaryColor, Color.Transparent)), CircleShape)
                    )
                }
            }
            "Analog Time" -> {
                Canvas(modifier = Modifier.fillMaxSize().padding(7.dp)) {
                    val r = size.minDimension / 2f
                    drawCircle(primaryColor.copy(alpha = 0.55f), radius = r, style = Stroke(1.4.dp.toPx()))
                    drawLine(Color.White, center, Offset(center.x, center.y - r * 0.68f), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
                    drawLine(primaryColor, center, Offset(center.x + r * 0.52f, center.y + r * 0.15f), strokeWidth = 1.4.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(primaryColor, radius = 1.8.dp.toPx(), center = center)
                }
            }
            "Retro Wave" -> {
                Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                    drawArc(
                        brush = Brush.verticalGradient(listOf(primaryColor, secondaryColor)),
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = true,
                        topLeft = Offset(size.width * 0.16f, size.height * 0.16f),
                        size = Size(size.width * 0.68f, size.height * 0.68f)
                    )
                    val horY = size.height * 0.58f
                    drawLine(primaryColor, Offset(0f, horY), Offset(size.width, horY), strokeWidth = 1.3.dp.toPx())
                    drawLine(secondaryColor.copy(alpha = 0.6f), Offset(0f, size.height * 0.78f), Offset(size.width, size.height * 0.78f), strokeWidth = 1.dp.toPx())
                }
            }
            else -> {
                // Pixel Minimal
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("12:45", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Light)
                    Spacer(modifier = Modifier.height(2.dp))
                    Box(modifier = Modifier.size(14.dp, 2.dp).background(primaryColor, CircleShape))
                }
            }
        }
    }
}

/**
 * Interactive live preview banner rendered in AestheticsTab so users can immediately see
 * how their selected color theme, canvas visualizer, ambient effect, typography, and layout look together.
 */
@Composable
fun AestheticsLiveStagePreviewCard(
    theme: VisualThemePreset,
    settings: UserSettingsEntity,
    customFontFamily: FontFamily,
    isPlaying: Boolean,
    auraColors: List<Color>,
    modifier: Modifier = Modifier,
    isPremiumActive: Boolean = false
) {
    val activeFontWeight = com.example.ui.theme.OverlayThemeConfig.resolveFontWeight(settings.lyricsFontWeight)
    val textAlign = if (settings.lyricsLayout == "Vertical Traditional") TextAlign.Start else TextAlign.Center
    val hAlign = if (settings.lyricsLayout == "Vertical Traditional") Alignment.Start else Alignment.CenterHorizontally
    val effectiveSaver = if (isPremiumActive || com.example.firebase.PremiumCatalog.isVisualizerFree(settings.screenSaver)) {
        settings.screenSaver
    } else {
        "Neon Audio Waveform"
    }
    val effectivePanelEffect = if (isPremiumActive || com.example.firebase.PremiumCatalog.isPanelEffectFree(settings.panelBackgroundEffect)) {
        settings.panelBackgroundEffect
    } else {
        "Pulse"
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(148.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        theme.backgroundColor,
                        theme.primaryColor.copy(alpha = 0.16f),
                        Color(0xFF090A10)
                    )
                )
            )
            .border(
                width = 1.2.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        theme.primaryColor.copy(alpha = 0.55f),
                        theme.secondaryColor.copy(alpha = 0.35f)
                    )
                ),
                shape = RoundedCornerShape(20.dp)
            )
    ) {
        val effectivePreviewAuraColors = if (settings.isDynamicTheme) auraColors else emptyList()
        if (effectiveSaver != "None") {
            CanvasScreensaver(
                saverType = effectiveSaver,
                theme = theme,
                isDimmedAod = false,
                modifier = Modifier.matchParentSize(),
                isPlaying = isPlaying,
                auraColors = effectivePreviewAuraColors
            )
        }
        if (effectivePanelEffect != "None" &&
            (effectiveSaver == "None" || !effectivePanelEffect.equals("Pulse", ignoreCase = true))
        ) {
            AmbientBackgroundEffect(
                effectName = effectivePanelEffect,
                primaryColor = theme.primaryColor,
                secondaryColor = theme.secondaryColor,
                isAodMode = false,
                modifier = Modifier.matchParentSize(),
                isPlaying = isPlaying,
                auraColors = effectivePreviewAuraColors
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = hAlign
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = theme.primaryColor, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "LIVE STAGE PREVIEW",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = theme.primaryColor,
                        letterSpacing = 1.2.sp
                    )
                }
                Surface(
                    color = Color.Black.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, theme.primaryColor.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = settings.screenSaver.takeIf { it != "None" } ?: settings.panelBackgroundEffect,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = hAlign
            ) {
                if (settings.lyricsLayout != "Horizontal Single") {
                    Text(
                        text = "Feel the melody drift through the night",
                        fontSize = 11.5.sp,
                        fontFamily = customFontFamily,
                        color = Color.White.copy(alpha = 0.42f),
                        textAlign = textAlign,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (settings.isAllCapsLyrics) "SHINING BRIGHT IN SYNC WITH YOU" else "Shining bright in sync with you",
                    fontSize = (settings.lyricsFontSize * 0.76f).coerceIn(14f, 20f).sp,
                    fontWeight = activeFontWeight,
                    fontFamily = customFontFamily,
                    color = Color.White,
                    textAlign = textAlign,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        shadow = if (settings.displayStyle != "Simple") Shadow(
                            color = theme.primaryColor.copy(alpha = 0.7f),
                            blurRadius = 16f
                        ) else null
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (settings.isDynamicTheme) "Dynamic Album Palette" else theme.name,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = theme.secondaryColor.copy(alpha = 0.9f)
                )
                Text(
                    text = settings.selectedFont,
                    fontSize = 9.5.sp,
                    color = Color.White.copy(alpha = 0.55f)
                )
            }
        }
    }
}
