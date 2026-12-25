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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.example.api.SharedHttpClient
import com.example.util.DominantColorExtractor
import com.example.util.DynamicAlbumPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.util.Collections

/**
 * Centralized Theme Manager that extracts dominant, vibrant, secondary, and aura mesh colors
 * from the active song's album artwork (Bitmap or URL) or track signature, caches extracted
 * palettes in a bounded LRU cache, and propagates cohesive dynamic theme colors across:
 * - Always-On Display (AOD Preview, Lockscreen Takeover Activity, and Android DreamService)
 * - In-App Lyrics View Panel, Scrolling Lyrics Stage, and Full-Screen Spotify Karaoke Stage
 * - System-wide and In-App Floating Lyrics Overlay HUD
 */
object AlbumArtThemeManager {

    private const val MAX_PALETTE_CACHE_SIZE = 24
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var extractionJob: Job? = null
    private var urlFetchJob: Job? = null

    private val paletteCacheLock = Any()
    private val paletteCache: MutableMap<String, DynamicAlbumPalette> = Collections.synchronizedMap(
        object : LinkedHashMap<String, DynamicAlbumPalette>(MAX_PALETTE_CACHE_SIZE, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DynamicAlbumPalette>?): Boolean {
                return size > MAX_PALETTE_CACHE_SIZE
            }
        }
    )
    private val bitmapCache: MutableMap<String, Bitmap> = Collections.synchronizedMap(
        object : LinkedHashMap<String, Bitmap>(12, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean {
                return size > 12
            }
        }
    )
    @Volatile
    private var lastProcessedSignature: String = ""

    fun clearCaches() {
        synchronized(paletteCacheLock) {
            paletteCache.clear()
            bitmapCache.clear()
        }
    }

    fun trimCaches(level: Int) {
        synchronized(paletteCacheLock) {
            // 15 = TRIM_MEMORY_RUNNING_CRITICAL (legacy), 80 = TRIM_MEMORY_COMPLETE (legacy)
            if (level >= 80 || level == 15) {
                paletteCache.clear()
                bitmapCache.clear()
            } else if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND && paletteCache.size > 6) {
                val keysToKeep = paletteCache.keys.toList().takeLast(6).toSet()
                paletteCache.keys.retainAll(keysToKeep)
                bitmapCache.keys.retainAll(keysToKeep)
            }
        }
    }

    internal fun cacheSizeForTest(): Int = synchronized(paletteCacheLock) { paletteCache.size }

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

        synchronized(paletteCacheLock) { paletteCache[cacheKey] }?.let { cached ->
            applyPalette(cached)
            onPaletteExtracted?.invoke(cached)
            return
        }

        extractionJob?.cancel()
        extractionJob = scope.launch {
            try {
                val palette = DominantColorExtractor.extractFromBitmap(bitmap)
                if (!currentCoroutineContext().isActive) return@launch
                synchronized(paletteCacheLock) { paletteCache[cacheKey] = palette }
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
        onPaletteExtracted: ((DynamicAlbumPalette) -> Unit)? = null,
        onLoadFailed: (() -> Unit)? = null
    ) {
        val cleanUrl = albumArtUrl.trim()
        val isHttpUrl = cleanUrl.startsWith("http://", ignoreCase = true) ||
            cleanUrl.startsWith("https://", ignoreCase = true)
        if (cleanUrl.isEmpty() || !isHttpUrl) {
            onTrackMetadataChanged(title, artist, onPaletteExtracted)
            if (cleanUrl.isNotEmpty()) {
                onLoadFailed?.invoke()
            }
            return
        }

        val cacheKey = "url_$cleanUrl"
        val cachedPair = synchronized(paletteCacheLock) {
            val pal = paletteCache[cacheKey]
            val bmp = bitmapCache[cacheKey]?.takeIf { !it.isRecycled }
            pal to bmp
        }
        if (cachedPair.first != null) {
            applyPalette(cachedPair.first!!)
            onPaletteExtracted?.invoke(cachedPair.first!!)
            if (onBitmapLoaded == null) {
                return
            }
            if (cachedPair.second != null) {
                onBitmapLoaded.invoke(cachedPair.second!!)
                return
            }
        }

        // Apply immediate deterministic palette while downloading the cover art
        if (lastProcessedSignature != cacheKey && cachedPair.first == null) {
            val seedPalette = DominantColorExtractor.extractFromText("$title $artist")
            applyPalette(seedPalette)
            onPaletteExtracted?.invoke(seedPalette)
        }

        urlFetchJob?.cancel()
        urlFetchJob = scope.launch(Dispatchers.IO) {
            var loadedSuccessfully = false
            val maxBytes = 4 * 1024 * 1024
            try {
                val request = Request.Builder()
                    .url(cleanUrl)
                    .header("User-Agent", "AuraLyrics/2.0 (Android)")
                    .build()
                SharedHttpClient.executeCancellable(SharedHttpClient.metadataClient, request).use { response ->
                    if (!response.isSuccessful) return@use
                    val body = response.body ?: return@use
                    val contentLength = body.contentLength()
                    if (contentLength > maxBytes) return@use
                    val bytes = body.byteStream().use { stream ->
                        val buffer = ByteArray(8192)
                        val out = ByteArrayOutputStream()
                        var total = 0
                        while (true) {
                            val read = stream.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > maxBytes) {
                                return@use null // Abort oversized cover instead of truncating bytes
                            }
                            out.write(buffer, 0, read)
                        }
                        out.toByteArray()
                    } ?: return@use
                    if (!currentCoroutineContext().isActive) return@use
                    val bitmap = decodeSampledBitmapFromBytes(bytes, 300, 300)
                    if (bitmap != null && !bitmap.isRecycled) {
                        val scaled = if (bitmap.width > 300 || bitmap.height > 300) {
                            val scale = 300f / maxOf(bitmap.width, bitmap.height).toFloat()
                            val targetW = (bitmap.width * scale).toInt().coerceAtLeast(1)
                            val targetH = (bitmap.height * scale).toInt().coerceAtLeast(1)
                            Bitmap.createScaledBitmap(bitmap, targetW, targetH, true).also {
                                if (it !== bitmap && !bitmap.isRecycled) bitmap.recycle()
                            }
                        } else {
                            bitmap
                        }
                        if (!currentCoroutineContext().isActive) {
                            if (!scaled.isRecycled) scaled.recycle()
                            return@use
                        }
                        val extracted = DominantColorExtractor.extractFromBitmap(scaled)
                        if (!currentCoroutineContext().isActive) return@use
                        synchronized(paletteCacheLock) {
                            paletteCache[cacheKey] = extracted
                            bitmapCache[cacheKey] = scaled
                        }
                        lastProcessedSignature = cacheKey
                        loadedSuccessfully = true
                        withContext(Dispatchers.Main) {
                            onBitmapLoaded?.invoke(scaled)
                        }
                        if (!currentCoroutineContext().isActive) return@use
                        applyPalette(extracted)
                        withContext(Dispatchers.Main) {
                            onPaletteExtracted?.invoke(extracted)
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Keep the deterministic track palette if offline or URL unreachable
            } finally {
                if (!loadedSuccessfully && onLoadFailed != null && currentCoroutineContext().isActive) {
                    withContext(Dispatchers.Main) {
                        try { onLoadFailed() } catch (_: Throwable) {}
                    }
                }
            }
        }
    }

    private fun decodeSampledBitmapFromBytes(bytes: ByteArray, reqWidth: Int, reqHeight: Int): Bitmap? {
        if (bytes.isEmpty()) return null
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
            var inSampleSize = 1
            if (boundsOpts.outHeight > reqHeight || boundsOpts.outWidth > reqWidth) {
                val halfHeight = boundsOpts.outHeight / 2
                val halfWidth = boundsOpts.outWidth / 2
                while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                    inSampleSize *= 2
                }
            }
            val decodeOpts = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        } catch (_: Throwable) {
            null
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
        urlFetchJob?.cancel()
        extractionJob?.cancel()
        val cacheKey = "meta_${signature.lowercase()}"
        val palette = synchronized(paletteCacheLock) {
            paletteCache.getOrPut(cacheKey) {
                DominantColorExtractor.extractFromText(signature)
            }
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
            val richDark = lerp(Color(0xFF070910), palette.darkerShade, 0.75f)
            lerp(richDark, palette.dominantColor, 0.12f).copy(alpha = 1.0f)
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
