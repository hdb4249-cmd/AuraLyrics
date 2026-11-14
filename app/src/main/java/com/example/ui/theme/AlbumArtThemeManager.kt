package com.example.ui.theme

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.util.DominantColorExtractor
import com.example.util.DynamicAlbumPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Centralized Theme Manager that extracts dominant, vibrant, secondary, and aura mesh colors
 * from the active song's album artwork (Bitmap or URL) or track signature, caches extracted
 * palettes in-memory, and propagates cohesive dynamic theme colors across:
 * - Always-On Display (AOD Preview, Lockscreen Takeover Activity, and Android DreamService)
 * - In-App Lyrics View Panel, Scrolling Lyrics Stage, and Full-Screen Spotify Karaoke Stage
 * - System-wide and In-App Floating Lyrics Overlay HUD
 */
object AlbumArtThemeManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var extractionJob: Job? = null
    private var urlFetchJob: Job? = null

    private val paletteCache = ConcurrentHashMap<String, DynamicAlbumPalette>()
    private var lastProcessedSignature: String = ""

    private val _currentPalette = MutableStateFlow(DominantColorExtractor.defaultPalette)
    val currentPalette: StateFlow<DynamicAlbumPalette> = _currentPalette.asStateFlow()

    private val _dynamicPrimaryColor = MutableStateFlow(DominantColorExtractor.defaultPalette.vibrantPrimary)
    val dynamicPrimaryColor: StateFlow<Color> = _dynamicPrimaryColor.asStateFlow()

    private val _dynamicSecondaryColor = MutableStateFlow(DominantColorExtractor.defaultPalette.lightVibrantSecondary)
    val dynamicSecondaryColor: StateFlow<Color> = _dynamicSecondaryColor.asStateFlow()

    private val _dynamicDominantColor = MutableStateFlow(DominantColorExtractor.defaultPalette.dominantColor)
    val dynamicDominantColor: StateFlow<Color> = _dynamicDominantColor.asStateFlow()

    private val _dynamicMutedColor = MutableStateFlow(DominantColorExtractor.defaultPalette.mutedColor)
    val dynamicMutedColor: StateFlow<Color> = _dynamicMutedColor.asStateFlow()

    private val _auraColors = MutableStateFlow(DominantColorExtractor.defaultPalette.auraMeshColors)
    val auraColors: StateFlow<List<Color>> = _auraColors.asStateFlow()

    private val _extractedColorArgb = MutableStateFlow(
        DominantColorExtractor.defaultPalette.vibrantPrimary.toArgb().toLong() and 0xFFFFFFFFL
    )
    val extractedColorArgb: StateFlow<Long> = _extractedColorArgb.asStateFlow()

    /**
     * Extracts dominant and vibrant colors from a live [Bitmap] (e.g., from MediaMetadata or Coil)
     * and propagates the resulting palette to all observers (AOD, Lyrics Panel, Floating Overlay).
     */
    fun onAlbumArtBitmapChanged(
        bitmap: Bitmap,
        trackSignature: String = "",
        onPaletteExtracted: ((DynamicAlbumPalette) -> Unit)? = null
    ) {
        if (bitmap.isRecycled) return
        val cacheKey = if (trackSignature.isNotBlank()) {
            "bmp_${trackSignature.trim().lowercase()}"
        } else {
            "bmp_${bitmap.width}x${bitmap.height}_${bitmap.generationId}"
        }

        paletteCache[cacheKey]?.let { cached ->
            applyPalette(cached)
            onPaletteExtracted?.invoke(cached)
            return
        }

        extractionJob?.cancel()
        extractionJob = scope.launch {
            try {
                val palette = DominantColorExtractor.extractFromBitmap(bitmap)
                paletteCache[cacheKey] = palette
                lastProcessedSignature = cacheKey
                applyPalette(palette)
                withContext(Dispatchers.Main) {
                    onPaletteExtracted?.invoke(palette)
                }
            } catch (_: Throwable) {
                if (trackSignature.isNotBlank()) {
                    onTrackMetadataChanged(trackSignature, "", onPaletteExtracted)
                }
            }
        }
    }

    /**
     * Downloads album art from [albumArtUrl] in the background when a track starts (so even if
     * the user is on the AOD screen or lockscreen before visiting the main UI, true bitmap
     * colors are extracted), while immediately applying a deterministic seed palette until the
     * bitmap finishes loading.
     */
    fun onAlbumArtUrlChanged(
        albumArtUrl: String,
        title: String,
        artist: String,
        onBitmapLoaded: ((Bitmap) -> Unit)? = null,
        onPaletteExtracted: ((DynamicAlbumPalette) -> Unit)? = null
    ) {
        val cleanUrl = albumArtUrl.trim()
        if (cleanUrl.isEmpty()) {
            onTrackMetadataChanged(title, artist, onPaletteExtracted)
            return
        }

        val cacheKey = "url_$cleanUrl"
        paletteCache[cacheKey]?.let { cached ->
            applyPalette(cached)
            onPaletteExtracted?.invoke(cached)
            return
        }

        // Apply immediate deterministic palette while downloading the cover art
        if (lastProcessedSignature != cacheKey) {
            val seedPalette = DominantColorExtractor.extractFromText("$title $artist")
            applyPalette(seedPalette)
            onPaletteExtracted?.invoke(seedPalette)
        }

        urlFetchJob?.cancel()
        urlFetchJob = scope.launch(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val url = URL(cleanUrl)
                connection = (url.openConnection() as? HttpURLConnection)?.apply {
                    connectTimeout = 4500
                    readTimeout = 4500
                    doInput = true
                    setRequestProperty("User-Agent", "LyricsSync-ThemeEngine/2.0")
                    connect()
                }
                if (connection?.responseCode == HttpURLConnection.HTTP_OK) {
                    val bitmap = connection.inputStream.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    }
                    if (bitmap != null && !bitmap.isRecycled) {
                        val scaled = if (bitmap.width > 256 || bitmap.height > 256) {
                            Bitmap.createScaledBitmap(bitmap, 256, 256, true)
                        } else {
                            bitmap
                        }
                        withContext(Dispatchers.Main) {
                            onBitmapLoaded?.invoke(scaled)
                        }
                        val extracted = DominantColorExtractor.extractFromBitmap(scaled)
                        paletteCache[cacheKey] = extracted
                        lastProcessedSignature = cacheKey
                        applyPalette(extracted)
                        withContext(Dispatchers.Main) {
                            onPaletteExtracted?.invoke(extracted)
                        }
                    }
                }
            } catch (_: Throwable) {
                // Keep the deterministic track palette if offline or URL unreachable
            } finally {
                try {
                    connection?.disconnect()
                } catch (_: Throwable) {}
            }
        }
    }

    /**
     * Propagates deterministic vibrant colors when only track title/artist metadata is known.
     */
    fun onTrackMetadataChanged(
        title: String,
        artist: String,
        onPaletteExtracted: ((DynamicAlbumPalette) -> Unit)? = null
    ) {
        val signature = "${title.trim()} ${artist.trim()}".trim()
        if (signature.isEmpty()) return
        val cacheKey = "meta_${signature.lowercase()}"
        val palette = paletteCache.getOrPut(cacheKey) {
            DominantColorExtractor.extractFromText(signature)
        }
        lastProcessedSignature = cacheKey
        applyPalette(palette)
        onPaletteExtracted?.invoke(palette)
    }

    private fun applyPalette(palette: DynamicAlbumPalette) {
        _currentPalette.value = palette
        _dynamicPrimaryColor.value = palette.vibrantPrimary
        _dynamicSecondaryColor.value = palette.lightVibrantSecondary
        _dynamicDominantColor.value = palette.dominantColor
        _dynamicMutedColor.value = palette.mutedColor
        _auraColors.value = palette.auraMeshColors
        _extractedColorArgb.value = (palette.vibrantPrimary.toArgb().toLong() and 0xFFFFFFFFL)
        com.example.service.MediaStateHolder.applyDynamicPalette(palette)
    }

    /**
     * Resolves a [VisualThemePreset] synchronously from the current theme settings and
     * extracted album art palette.
     */
    fun resolveDynamicThemePreset(
        selectedThemeName: String,
        isDynamicTheme: Boolean,
        primaryOverride: Color? = null,
        secondaryOverride: Color? = null
    ): VisualThemePreset {
        val palette = _currentPalette.value
        val primary = primaryOverride ?: palette.vibrantPrimary
        val secondary = secondaryOverride ?: palette.lightVibrantSecondary
        return VisualThemePreset.resolveTheme(
            selectedThemeName = selectedThemeName,
            isDynamicTheme = isDynamicTheme,
            dynamicPrimaryColor = primary,
            dynamicSecondaryColor = secondary,
            dominantColor = palette.dominantColor,
            mutedColor = palette.mutedColor
        )
    }

    /**
     * Composable state provider that smoothly animates transitions between album art color
     * palettes (650ms easing) and returns a cohesive [VisualThemePreset] for both the
     * Lyrics View Panel and the Always-On Display (AOD).
     */
    @Composable
    fun rememberAnimatedDynamicTheme(
        selectedThemeName: String,
        isDynamicTheme: Boolean
    ): VisualThemePreset {
        val palette by currentPalette.collectAsState()
        val basePreset = remember(selectedThemeName) {
            LYRICS_THEMES.find { it.name == selectedThemeName } ?: LYRICS_THEMES[0]
        }

        val targetPrimary = if (isDynamicTheme) palette.vibrantPrimary else basePreset.primaryColor
        val targetSecondary = if (isDynamicTheme) palette.lightVibrantSecondary else basePreset.secondaryColor
        val targetHighlight = if (isDynamicTheme) palette.highlightColor else basePreset.highlightColor
        val targetBackground = if (isDynamicTheme) {
            val darkBase = palette.darkerShade
            Color(
                red = (darkBase.red * 0.14f + palette.dominantColor.red * 0.04f).coerceIn(0.02f, 0.16f),
                green = (darkBase.green * 0.12f + palette.dominantColor.green * 0.04f).coerceIn(0.02f, 0.14f),
                blue = (darkBase.blue * 0.16f + palette.dominantColor.blue * 0.05f).coerceIn(0.03f, 0.18f),
                alpha = 1.0f
            )
        } else {
            basePreset.backgroundColor
        }

        val animatedPrimary by animateColorAsState(
            targetValue = targetPrimary,
            animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
            label = "theme_primary_anim"
        )
        val animatedSecondary by animateColorAsState(
            targetValue = targetSecondary,
            animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
            label = "theme_secondary_anim"
        )
        val animatedHighlight by animateColorAsState(
            targetValue = targetHighlight,
            animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
            label = "theme_highlight_anim"
        )
        val animatedBackground by animateColorAsState(
            targetValue = targetBackground,
            animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
            label = "theme_bg_anim"
        )

        return remember(
            basePreset,
            isDynamicTheme,
            animatedPrimary,
            animatedSecondary,
            animatedHighlight,
            animatedBackground
        ) {
            if (isDynamicTheme) {
                basePreset.copy(
                    backgroundColor = animatedBackground,
                    primaryColor = animatedPrimary,
                    secondaryColor = animatedSecondary,
                    highlightColor = animatedHighlight,
                    textMutedColor = animatedSecondary.copy(alpha = 0.6f)
                )
            } else {
                basePreset
            }
        }
    }
}
