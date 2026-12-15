package com.example.util

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Extracted dynamic theme colors from album artwork using Jetpack Palette,
 * with eye-strain protection that switches to the album's darker shade for bright covers.
 */
data class DynamicAlbumPalette(
    val dominantColor: Color,
    val vibrantPrimary: Color,
    val lightVibrantSecondary: Color,
    val highlightColor: Color,
    val mutedColor: Color,
    val auraMeshColors: List<Color>,
    val darkerShade: Color = Color(0xFF0F1420),
    val isBrightAlbumDetected: Boolean = false
)

object DominantColorExtractor {

    private val defaultCyan = Color(0xFF00F2FE)
    private val defaultPurple = Color(0xFF7F00FF)
    private val defaultMagenta = Color(0xFFFF007F)
    private val defaultBlue = Color(0xFF4FACFE)
    private val defaultDarkBg = Color(0xFF07090E)
    private val defaultDarkShade = Color(0xFF0F1424)

    val defaultPalette = DynamicAlbumPalette(
        dominantColor = defaultCyan,
        vibrantPrimary = defaultCyan,
        lightVibrantSecondary = defaultBlue,
        highlightColor = defaultMagenta,
        mutedColor = defaultPurple,
        auraMeshColors = listOf(
            defaultCyan,
            defaultBlue,
            defaultPurple,
            defaultMagenta,
            defaultDarkBg
        ),
        darkerShade = defaultDarkShade,
        isBrightAlbumDetected = false
    )

    /**
     * Extracts dynamic dominant color, vibrant accents, darker shade, and background aura mesh colors
     * asynchronously from album art [Bitmap].
     *
     * EYE-STRAIN PROTECTION ALGORITHM:
     * When an album cover is predominantly bright (white, pale yellow, or pastel), using the dominant
     * color for background washes causes extreme eye fatigue in dark listening environments.
     * This extractor detects high-luminance covers, locates the rich "darker shade" within the album
     * (via Palette.darkVibrant or Palette.darkMuted swatches), and grounds all ambient background
     * washes in this darker shade while preserving high-contrast readability for text/controls.
     */
    suspend fun extractFromBitmap(bitmap: Bitmap): DynamicAlbumPalette = withContext(Dispatchers.Default) {
        var softwareBitmap: Bitmap? = null
        var scaledBitmap: Bitmap? = null
        try {
            if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
                return@withContext defaultPalette
            }
            val workSource = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
                bitmap.config == Bitmap.Config.HARDWARE
            ) {
                bitmap.copy(Bitmap.Config.ARGB_8888, false)?.also { softwareBitmap = it }
                    ?: return@withContext defaultPalette
            } else {
                bitmap
            }
            scaledBitmap = if (workSource.width > 120 || workSource.height > 120) {
                Bitmap.createScaledBitmap(workSource, 120, 120, false)
            } else {
                workSource
            }

            val palette = Palette.from(scaledBitmap).generate()

            // 1. Extract raw swatches from Palette
            val dominantInt = palette.getDominantColor(defaultCyan.toArgb())
            val rawDominantColor = Color(dominantInt)
            val dominantLuminance = calculateRelativeLuminance(rawDominantColor)

            val vibrantSwatch = palette.vibrantSwatch
            val lightVibrantSwatch = palette.lightVibrantSwatch
            val darkVibrantSwatch = palette.darkVibrantSwatch
            val mutedSwatch = palette.mutedSwatch
            val darkMutedSwatch = palette.darkMutedSwatch

            // 2. Identify if album cover is bright (luminance > 0.38f or dominant swatch is light)
            val isBrightCover = dominantLuminance > 0.38f ||
                (vibrantSwatch != null && calculateRelativeLuminance(Color(vibrantSwatch.rgb)) > 0.45f)

            // 3. Extract the darker shade in the album
            val darkerShade: Color = when {
                darkVibrantSwatch != null && calculateRelativeLuminance(Color(darkVibrantSwatch.rgb)) <= 0.35f -> {
                    Color(darkVibrantSwatch.rgb)
                }
                darkMutedSwatch != null && calculateRelativeLuminance(Color(darkMutedSwatch.rgb)) <= 0.35f -> {
                    Color(darkMutedSwatch.rgb)
                }
                mutedSwatch != null && calculateRelativeLuminance(Color(mutedSwatch.rgb)) <= 0.30f -> {
                    Color(mutedSwatch.rgb)
                }
                else -> {
                    // Entire cover is high-key/pastel with no dark pixels;
                    // Algorithmically derive the rich darker shade of the album's primary hue
                    deriveDarkerShadeFromColor(rawDominantColor)
                }
            }

            // 4. Resolve UI text accents (vibrant and clear on dark background)
            val baseVibrantInt = palette.getVibrantColor(palette.getDarkVibrantColor(dominantInt))
            val baseLightVibrantInt = palette.getLightVibrantColor(palette.getLightMutedColor(baseVibrantInt))
            val rawPrimary = Color(baseVibrantInt)
            val rawSecondary = Color(baseLightVibrantInt)

            val adjustedPrimary = ensureReadableAccent(rawPrimary)
            val adjustedSecondary = ensureReadableAccent(rawSecondary)

            // 5. Construct ambient aura mesh colors with eye-comfort dark shades for bright covers
            val auraMeshColors = if (isBrightCover) {
                // For bright covers: use the darker shade and deep rich tones for background mesh
                // to prevent any bright glare on user eyes
                val ambientDeep1 = darkerShade
                val ambientDeep2 = deriveDarkerShadeFromColor(adjustedPrimary, targetValue = 0.22f)
                val ambientDeep3 = deriveDarkerShadeFromColor(adjustedSecondary, targetValue = 0.28f)
                val ambientAccent = adjustedPrimary.copy(alpha = 0.70f)
                listOf(
                    ambientDeep1,
                    ambientDeep2,
                    ambientAccent,
                    ambientDeep3,
                    defaultDarkBg
                )
            } else {
                // Normal or dark album: full vibrant dynamic aura spectrum
                val darkVibrant = darkVibrantSwatch?.let { Color(it.rgb) } ?: darkerShade
                val mutedColor = mutedSwatch?.let { Color(it.rgb) } ?: Color(palette.getMutedColor(dominantInt))
                listOf(
                    adjustedPrimary,
                    adjustedSecondary,
                    darkVibrant,
                    mutedColor,
                    defaultDarkBg
                )
            }

            DynamicAlbumPalette(
                dominantColor = rawDominantColor,
                vibrantPrimary = adjustedPrimary,
                lightVibrantSecondary = adjustedSecondary,
                highlightColor = adjustedPrimary,
                mutedColor = darkerShade,
                auraMeshColors = auraMeshColors,
                darkerShade = darkerShade,
                isBrightAlbumDetected = isBrightCover
            )
        } catch (t: Throwable) {
            defaultPalette
        } finally {
            val softwareBmpToRecycle = softwareBitmap
            val scaledBmpToRecycle = scaledBitmap
            try {
                if (scaledBmpToRecycle != null && scaledBmpToRecycle !== bitmap && scaledBmpToRecycle !== softwareBmpToRecycle && !scaledBmpToRecycle.isRecycled) {
                    scaledBmpToRecycle.recycle()
                }
                if (softwareBmpToRecycle != null && softwareBmpToRecycle !== bitmap && !softwareBmpToRecycle.isRecycled) {
                    softwareBmpToRecycle.recycle()
                }
            } catch (_: Throwable) {}
        }
    }

    /**
     * Generates a dynamic palette deterministically from song text if bitmap is unavailable.
     */
    fun extractFromText(text: String): DynamicAlbumPalette {
        if (text.isBlank()) return defaultPalette

        val hash = kotlin.math.abs(text.hashCode())
        val hue1 = (hash % 360).toFloat()
        val hue2 = ((hash / 3) % 360).toFloat()
        val hue3 = ((hash / 7) % 360).toFloat()
        val hue4 = ((hash / 11) % 360).toFloat()

        val primary = Color.hsv(hue1, 0.85f, 0.95f)
        val secondary = Color.hsv(hue2, 0.75f, 0.90f)
        val highlight = Color.hsv(hue3, 0.80f, 0.95f)
        val muted = Color.hsv(hue4, 0.70f, 0.85f)
        val darkerShade = Color.hsv(hue1, 0.75f, 0.22f)

        return DynamicAlbumPalette(
            dominantColor = primary,
            vibrantPrimary = primary,
            lightVibrantSecondary = secondary,
            highlightColor = highlight,
            mutedColor = muted,
            auraMeshColors = listOf(primary, secondary, darkerShade, muted, defaultDarkBg),
            darkerShade = darkerShade,
            isBrightAlbumDetected = false
        )
    }

    /**
     * Calculates perceived relative luminance (ITU-R BT.709 formula).
     */
    fun calculateRelativeLuminance(color: Color): Float {
        return (0.299f * color.red + 0.587f * color.green + 0.114f * color.blue)
    }

    /**
     * Derives a deep, rich darker shade of a color while preserving hue and saturation.
     * Target value of 0.15f - 0.26f ensures eye comfort and OLED black optimization.
     */
    fun deriveDarkerShadeFromColor(color: Color, targetValue: Float = 0.22f): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color.toArgb(), hsv)
        val h = hsv[0]
        val s = hsv[1].coerceAtLeast(0.55f)
        val v = targetValue.coerceIn(0.12f, 0.30f)
        return Color.hsv(h, s, v)
    }

    /**
     * Ensures an accent color has high contrast and saturation for readability on dark backgrounds.
     */
    private fun ensureReadableAccent(color: Color): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color.toArgb(), hsv)
        val h = hsv[0]
        val s = hsv[1].coerceIn(0.60f, 0.95f)
        val v = hsv[2].coerceIn(0.80f, 0.98f)
        return Color.hsv(h, s, v)
    }
}
