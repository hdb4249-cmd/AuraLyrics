package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.example.R

// Theme Configuration Model
data class VisualThemePreset(
    val name: String,
    val backgroundColor: Color,
    val primaryColor: Color,
    val secondaryColor: Color,
    val highlightColor: Color,
    val textMutedColor: Color,
    val isOledBlack: Boolean = false
) {
    companion object {
        fun resolveTheme(
            selectedThemeName: String,
            isDynamicTheme: Boolean,
            dynamicPrimaryColor: Color,
            dynamicSecondaryColor: Color,
            dominantColor: Color = dynamicPrimaryColor,
            mutedColor: Color = dynamicSecondaryColor
        ): VisualThemePreset {
            val basePreset = LYRICS_THEMES.find { it.name == selectedThemeName } ?: LYRICS_THEMES[0]
            return if (isDynamicTheme) {
                val bg = Color(
                    red = (mutedColor.red * 0.14f + dominantColor.red * 0.04f).coerceIn(0.02f, 0.16f),
                    green = (mutedColor.green * 0.12f + dominantColor.green * 0.04f).coerceIn(0.02f, 0.14f),
                    blue = (mutedColor.blue * 0.16f + dominantColor.blue * 0.05f).coerceIn(0.03f, 0.18f),
                    alpha = 1.0f
                )
                basePreset.copy(
                    backgroundColor = bg,
                    primaryColor = dynamicPrimaryColor,
                    highlightColor = dynamicPrimaryColor,
                    secondaryColor = dynamicSecondaryColor,
                    textMutedColor = mutedColor.copy(alpha = 0.65f)
                )
            } else {
                basePreset
            }
        }
    }
}

// List of standard visual theme presets
val LYRICS_THEMES = listOf(
    VisualThemePreset(
        name = "Obsidian Cyber",
        backgroundColor = Color(0xFF07090E),
        primaryColor = Color(0xFF00FFCC), // Cyber Cyan
        secondaryColor = Color(0xFF4D6B82),
        highlightColor = Color(0xFF00FFCC),
        textMutedColor = Color(0xFF334A5E),
        isOledBlack = true
    ),
    VisualThemePreset(
        name = "Amethyst Waves",
        backgroundColor = Color(0xFF13091D), // Dark purple
        primaryColor = Color(0xFFFF4EF2), // Electric magenta
        secondaryColor = Color(0xFF9E77F3),
        highlightColor = Color(0xFFFFD1FE),
        textMutedColor = Color(0xFF4C3A62)
    ),
    VisualThemePreset(
        name = "Forest Sage",
        backgroundColor = Color(0xFF0B140F), // Dark forest green
        primaryColor = Color(0xFFFFD166), // Golden amber
        secondaryColor = Color(0xFF8DAA9D),
        highlightColor = Color(0xFFFFFFFF),
        textMutedColor = Color(0xFF3A5046)
    ),
    VisualThemePreset(
        name = "Neo-Punk Dark",
        backgroundColor = Color(0xFF111111), // Charcoal
        primaryColor = Color(0xFFFFF000), // Riot Yellow
        secondaryColor = Color(0xFFFFFFFF),
        highlightColor = Color(0xFF00E5FF),
        textMutedColor = Color(0xFF444444)
    ),
    VisualThemePreset(
        name = "Caramel Acoustic",
        backgroundColor = Color(0xFF1C130D), // Espresso brown
        primaryColor = Color(0xFFEAA15F), // Rich bronze copper
        secondaryColor = Color(0xFFD6C5B3), // Warm cream
        highlightColor = Color(0xFFFFFFFF),
        textMutedColor = Color(0xFF553F2E)
    )
)

// Font style specs helper mapping
object LyricsFontSpecs {
    val AVAILABLE_FONTS = listOf(
        "Outfit Geometric",
        "Cinzel Classical",
        "Space Grotesk",
        "Grand Serif",
        "Cyber Mono",
        "Signature Cursive",
        "Default Sans"
    )

    fun getFontFamily(fontName: String): FontFamily {
        return when (fontName) {
            "Outfit Geometric", "Outfit" -> FontFamily(Font(R.font.outfit))
            "Cinzel Classical", "Cinzel" -> FontFamily(Font(R.font.cinzel))
            "Space Grotesk" -> FontFamily(Font(R.font.space_grotesk))
            "Grand Serif" -> FontFamily(Font(R.font.playfair_display))
            "Cyber Mono" -> FontFamily(Font(R.font.jetbrains_mono))
            "Signature Cursive" -> FontFamily(Font(R.font.dancing_script))
            "Dyslexic Friendly" -> FontFamily(Font(R.font.lexend))
            "Default Sans", "Clean Sans" -> FontFamily(Font(R.font.plus_jakarta_sans))
            else -> FontFamily(Font(R.font.outfit))
        }
    }
}
