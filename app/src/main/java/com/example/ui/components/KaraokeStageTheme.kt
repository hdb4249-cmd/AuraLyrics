package com.example.ui.components

import androidx.compose.ui.graphics.Color

/**
 * Clean-Room Deterministic Stage Atmosphere Presets.
 *
 * Maps track tempo (BPM), genre, and acoustic mood to five distinct procedural
 * canvas atmospheres rendered in real time.
 */
enum class KaraokeStageTheme(
    val displayName: String,
    val description: String,
    val dominantHues: List<Color>,
    val stageCrimson: Color
) {
    GALAXY_SHOOTING_STARS(
        displayName = "Galaxy Shooting Stars",
        description = "Deep cosmos, diagonal shooting meteors & twinkling constellation glow",
        dominantHues = listOf(Color(0xFF090A15), Color(0xFF171330), Color(0xFF381535)),
        stageCrimson = Color(0xFF3B0B1D)
    ),
    BLOSSOM_PARK_FLOWERS(
        displayName = "Blossom Park Flowers",
        description = "Twilight park horizon, drifting sakura petals & warm glowing fireflies",
        dominantHues = listOf(Color(0xFF1B0C15), Color(0xFF381524), Color(0xFF541C31)),
        stageCrimson = Color(0xFF4A1022)
    ),
    SUNSET_PASTEL_BREEZE(
        displayName = "Sunset Pastel Breeze",
        description = "Warm golden-rose sky, floating sunbeam bokeh & gentle cloud waves",
        dominantHues = listOf(Color(0xFF241014), Color(0xFF471A1A), Color(0xFF6B2724)),
        stageCrimson = Color(0xFF5A141A)
    ),
    RETRO_VINYL_DREAM(
        displayName = "Retro Vinyl Dream",
        description = "Warm amber-magenta vignette, grooved vinyl reflections & floating starlight",
        dominantHues = listOf(Color(0xFF180A08), Color(0xFF3B1510), Color(0xFF5E2614)),
        stageCrimson = Color(0xFF4D1410)
    ),
    NEON_CYBER_ARENA(
        displayName = "Neon Cyber Arena",
        description = "Volumetric laser cones, sub-bass shockwaves & 3D perspective floor grid",
        dominantHues = listOf(Color(0xFF070B18), Color(0xFF101B38), Color(0xFF28103A)),
        stageCrimson = Color(0xFF420822)
    );

    companion object {
        /**
         * Selects the stage atmosphere deterministically from track metadata and BPM.
         */
        fun resolveFromTrack(
            title: String,
            artist: String,
            genreOrMood: String = "",
            bpm: Int = 110
        ): KaraokeStageTheme {
            val signature = "$title $artist $genreOrMood".lowercase()

            if (bpm >= 120 ||
                signature.contains("electronic") ||
                signature.contains("dance") ||
                signature.contains("hip-hop") ||
                signature.contains("edm") ||
                signature.contains("club") ||
                signature.contains("beat") ||
                signature.contains("remix")
            ) {
                return NEON_CYBER_ARENA
            }

            if (signature.contains("acoustic") ||
                signature.contains("folk") ||
                signature.contains("unplugged") ||
                signature.contains("piano") ||
                signature.contains("soft") ||
                signature.contains("feel good") ||
                signature.contains("spring") ||
                signature.contains("blossom")
            ) {
                return BLOSSOM_PARK_FLOWERS
            }

            if (signature.contains("retro") ||
                signature.contains("vinyl") ||
                signature.contains("soul") ||
                signature.contains("r&b") ||
                signature.contains("jazz") ||
                signature.contains("classic") ||
                signature.contains("blues") ||
                signature.contains("vintage")
            ) {
                return RETRO_VINYL_DREAM
            }

            if (bpm < 105 ||
                signature.contains("choo lo") ||
                signature.contains("love me not") ||
                signature.contains("ballad") ||
                signature.contains("slow") ||
                signature.contains("indie") ||
                signature.contains("rock") ||
                signature.contains("night") ||
                signature.contains("stars") ||
                signature.contains("space")
            ) {
                return GALAXY_SHOOTING_STARS
            }

            return SUNSET_PASTEL_BREEZE
        }
    }
}
