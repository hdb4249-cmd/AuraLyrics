package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight

data class OverlayColorPaletteSpec(
    val id: String,
    val displayName: String,
    val activeColor: Color,
    val inactiveColor: Color,
    val previewGradient: List<Color>,
    val description: String
)

object OverlayThemeConfig {

    val FONT_WEIGHT_OPTIONS = listOf(
        "Normal" to FontWeight.Normal,
        "Medium" to FontWeight.Medium,
        "SemiBold" to FontWeight.SemiBold,
        "Bold" to FontWeight.Bold,
        "ExtraBold" to FontWeight.ExtraBold,
        "Black" to FontWeight.Black
    )

    fun resolveFontWeight(weightName: String): FontWeight {
        return when (weightName.lowercase()) {
            "normal" -> FontWeight.Normal
            "medium" -> FontWeight.Medium
            "semibold" -> FontWeight.SemiBold
            "bold" -> FontWeight.Bold
            "extrabold" -> FontWeight.ExtraBold
            "black" -> FontWeight.Black
            else -> FontWeight.Bold
        }
    }

    val COLOR_PALETTES = listOf(
        OverlayColorPaletteSpec(
            id = "Dynamic Neon",
            displayName = "Dynamic Album Hue",
            activeColor = Color(0xFF00FFCC), // Fallback if dynamic is off
            inactiveColor = Color.White.copy(alpha = 0.55f),
            previewGradient = listOf(Color(0xFF00FFCC), Color(0xFF9E00FF)),
            description = "Dynamically extracts colors from the current playing album artwork"
        ),
        OverlayColorPaletteSpec(
            id = "Solar Yellow",
            displayName = "Solar High Contrast",
            activeColor = Color(0xFFFFEB3B),
            inactiveColor = Color(0xFFFFF9C4).copy(alpha = 0.6f),
            previewGradient = listOf(Color(0xFFFFEB3B), Color(0xFFFF9800)),
            description = "Maximum legibility across dark videos, games, and bright app feeds"
        ),
        OverlayColorPaletteSpec(
            id = "Diamond White",
            displayName = "Diamond White",
            activeColor = Color(0xFFFFFFFF),
            inactiveColor = Color(0xFFCFD8DC).copy(alpha = 0.65f),
            previewGradient = listOf(Color(0xFFFFFFFF), Color(0xFFB0BEC5)),
            description = "Clean, crisp typography with deep dark outline for universal contrast"
        ),
        OverlayColorPaletteSpec(
            id = "Cyber Cyan",
            displayName = "Cyberpunk Cyan",
            activeColor = Color(0xFF00F5D4),
            inactiveColor = Color(0xFF70E000).copy(alpha = 0.6f),
            previewGradient = listOf(Color(0xFF00F5D4), Color(0xFF7B2CBF)),
            description = "Electric neon cyan paired with futuristic accents"
        ),
        OverlayColorPaletteSpec(
            id = "Electric Emerald",
            displayName = "Electric Emerald",
            activeColor = Color(0xFF00FF87),
            inactiveColor = Color(0xFF60EFFF).copy(alpha = 0.6f),
            previewGradient = listOf(Color(0xFF00FF87), Color(0xFF60EFFF)),
            description = "High-energy lime green with turquoise contrast highlights"
        ),
        OverlayColorPaletteSpec(
            id = "Sunset Amber",
            displayName = "Sunset Amber",
            activeColor = Color(0xFFFF9E00),
            inactiveColor = Color(0xFFFFE0B2).copy(alpha = 0.6f),
            previewGradient = listOf(Color(0xFFFF9E00), Color(0xFFFF5400)),
            description = "Warm golden sunset glow with deep amber intensity"
        ),
        OverlayColorPaletteSpec(
            id = "Hot Pink",
            displayName = "Neon Magenta",
            activeColor = Color(0xFFFF2A85),
            inactiveColor = Color(0xFFF8BBD0).copy(alpha = 0.6f),
            previewGradient = listOf(Color(0xFFFF2A85), Color(0xFF7209B7)),
            description = "Vibrant hyper-saturated pop aesthetic"
        ),
        OverlayColorPaletteSpec(
            id = "Monochrome Contrast",
            displayName = "OLED Stark White",
            activeColor = Color(0xFFFFFFFF),
            inactiveColor = Color.White.copy(alpha = 0.45f),
            previewGradient = listOf(Color(0xFFFFFFFF), Color(0xFF000000)),
            description = "Pure stark white with thick shadow, ideal for outdoor sunlight reading"
        ),
        OverlayColorPaletteSpec(
            id = "Custom Hex",
            displayName = "Custom Hex Color",
            activeColor = Color(0xFF00E5FF),
            inactiveColor = Color.White.copy(alpha = 0.55f),
            previewGradient = listOf(Color(0xFF00E5FF), Color(0xFF7000FF)),
            description = "Custom user-configured hex color format for active floating lyrics"
        )
    )

    data class HexPreset(
        val name: String,
        val hex: String,
        val color: Color
    )

    val POPULAR_HEX_PRESETS = listOf(
        HexPreset("Electric Cyan", "#00E5FF", Color(0xFF00E5FF)),
        HexPreset("Solar Gold", "#FFD700", Color(0xFFFFD700)),
        HexPreset("Hyper Pink", "#FF2A85", Color(0xFFFF2A85)),
        HexPreset("Diamond White", "#FFFFFF", Color(0xFFFFFFFF)),
        HexPreset("Synth Violet", "#A855F7", Color(0xFFA855F7)),
        HexPreset("Flame Orange", "#FF6B00", Color(0xFFFF6B00)),
        HexPreset("Cyber Neon", "#00FF66", Color(0xFF00FF66)),
        HexPreset("Lime Punch", "#A3E635", Color(0xFFA3E635))
    )

    fun parseHexColor(hexStr: String, fallback: Color = Color(0xFF00E5FF)): Color {
        return try {
            val clean = hexStr.trim().removePrefix("#")
            when (clean.length) {
                6 -> {
                    val colorInt = android.graphics.Color.parseColor("#$clean")
                    Color(colorInt)
                }
                8 -> {
                    val colorInt = android.graphics.Color.parseColor("#$clean")
                    Color(colorInt)
                }
                3 -> {
                    val r = clean[0]
                    val g = clean[1]
                    val b = clean[2]
                    val colorInt = android.graphics.Color.parseColor("#$r$r$g$g$b$b")
                    Color(colorInt)
                }
                else -> fallback
            }
        } catch (_: Exception) {
            fallback
        }
    }

    fun resolvePaletteColors(paletteId: String, dynamicColor: Color, customHex: String = ""): Pair<Color, Color> {
        if (paletteId == "Custom Hex") {
            val active = parseHexColor(customHex, Color(0xFF00E5FF))
            return Pair(active, Color.White.copy(alpha = 0.55f))
        }
        if (paletteId == "Dynamic Neon") {
            return Pair(dynamicColor, Color.White.copy(alpha = 0.55f))
        }
        val spec = COLOR_PALETTES.find { it.id.equals(paletteId, ignoreCase = true) }
            ?: COLOR_PALETTES[0]
        return Pair(spec.activeColor, spec.inactiveColor)
    }

    fun resolvePaletteColors(paletteId: String, dynamicColor: Color): Pair<Color, Color> {
        return resolvePaletteColors(paletteId, dynamicColor, "")
    }

    val BACKGROUND_STYLES = listOf(
        "Frosted Glass" to "Translucent dark glass with smooth blur border and neon accents",
        "Deep Obsidian" to "90% dark obsidian fill for maximum readability over busy apps",
        "High Contrast Outline" to "Solid dark card with reinforced luminous outline and deep drop shadow",
        "Minimal Edge" to "Featherlight translucent background with borderless focus on lyrics"
    )

    val READABILITY_SHADOW = Shadow(
        color = Color.Black.copy(alpha = 0.95f),
        offset = Offset(2f, 2f),
        blurRadius = 8f
    )
}
