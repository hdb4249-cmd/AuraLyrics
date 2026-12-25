package com.example.ui.components

import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.WindowManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.compose.ui.platform.LocalSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.data.TimedLine
import com.example.ui.theme.VisualThemePreset
import java.util.Locale

/**
 * Unwraps ContextWrappers to resolve the hosting Activity.
 */
tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

/**
 * State & action controller for toggling portrait/landscape rotation inside fullscreen lyrics pages.
 * Automatically restores the Activity's original orientation when the composable leaves composition.
 */
@Immutable
data class LyricsRotationController(
    val isLandscape: Boolean,
    val toggleRotation: () -> Unit,
    val setLandscape: (Boolean) -> Unit
)

@Composable
fun rememberLyricsRotationController(): LyricsRotationController {
    val context = LocalContext.current
    val activity = remember(context) { context.findHostActivity() }
    val configuration = LocalConfiguration.current
    val isLandscapeNow = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    val originalOrientation = remember(activity) {
        activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    DisposableEffect(activity) {
        onDispose {
            try {
                activity?.requestedOrientation = originalOrientation
            } catch (_: Throwable) {}
        }
    }

    val setLandscape: (Boolean) -> Unit = remember(activity) {
        { landscape ->
            try {
                activity?.requestedOrientation = if (landscape) {
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }
            } catch (_: Throwable) {}
        }
    }

    val toggleRotation: () -> Unit = remember(isLandscapeNow, setLandscape) {
        { setLandscape(!isLandscapeNow) }
    }

    return remember(isLandscapeNow, toggleRotation, setLandscape) {
        LyricsRotationController(
            isLandscape = isLandscapeNow,
            toggleRotation = toggleRotation,
            setLandscape = setLandscape
        )
    }
}

/**
 * Hides system bars (immersive sticky mode) for full-bleed horizontal playback & TV screen mirroring,
 * and keeps the screen awake while viewing fullscreen lyrics.
 */
@Composable
fun ImmersiveFullscreenEffect(
    hideSystemBars: Boolean,
    keepScreenOn: Boolean = true
) {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findHostActivity() }

    DisposableEffect(activity, view, hideSystemBars, keepScreenOn) {
        val window = activity?.window
        if (window != null) {
            if (keepScreenOn) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            val controller = WindowInsetsControllerCompat(window, view)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (hideSystemBars) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }

        onDispose {
            val w = activity?.window ?: return@onDispose
            try {
                if (keepScreenOn) {
                    w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                if (hideSystemBars) {
                    WindowInsetsControllerCompat(w, view)
                        .show(WindowInsetsCompat.Type.systemBars())
                }
            } catch (_: Throwable) {}
        }
    }
}

/**
 * Observes external presentation displays (TV screencast via Smart View / Miracast,
 * HDMI / USB-C DisplayPort, DeX, or wireless display) using [DisplayManager].
 */
@Composable
fun rememberExternalTvDisplay(): Display? {
    val context = LocalContext.current
    val displayManager = remember(context) {
        context.applicationContext.getSystemService(DisplayManager::class.java)
    }

    fun pickBestExternalDisplay(): Display? {
        return try {
            displayManager
                ?.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
                ?.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY && it.isValid }
        } catch (_: Throwable) {
            null
        }
    }

    var externalDisplay by remember(displayManager) {
        mutableStateOf(pickBestExternalDisplay())
    }

    DisposableEffect(displayManager) {
        if (displayManager == null) return@DisposableEffect onDispose {}
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {
                externalDisplay = pickBestExternalDisplay()
            }

            override fun onDisplayRemoved(displayId: Int) {
                externalDisplay = pickBestExternalDisplay()
            }

            override fun onDisplayChanged(displayId: Int) {
                externalDisplay = pickBestExternalDisplay()
            }
        }
        try {
            displayManager.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        } catch (_: Throwable) {}

        onDispose {
            try {
                displayManager.unregisterDisplayListener(listener)
            } catch (_: Throwable) {}
        }
    }

    return externalDisplay
}

/**
 * Live state snapshot rendered inside the full-screen TV [Presentation].
 */
@Immutable
data class TvLyricsDisplayState(
    val theme: VisualThemePreset,
    val title: String,
    val artist: String,
    val progress: Long,
    val duration: Long,
    val offsetMs: Long,
    val isPlaying: Boolean,
    val lyricsList: List<TimedLine>,
    val fontFamily: FontFamily,
    val baseFontSize: Float,
    val fontWeight: FontWeight,
    val isAllCaps: Boolean,
    val isWordSyncEnabled: Boolean,
    val showTranslation: Boolean,
    val useNativeScript: Boolean,
    val screenSaverType: String,
    val panelBackgroundEffect: String,
    val auraColors: List<Color>
)

/**
 * Automatically opens a full-screen 16:9 [AuraTvLyricsPresentation] whenever an external TV
 * presentation display is connected and [enabled] is true.
 */
@Composable
fun BindTvLyricsPresentation(
    externalDisplay: Display?,
    enabled: Boolean,
    state: TvLyricsDisplayState
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findHostActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val viewModelStoreOwner = LocalViewModelStoreOwner.current
    val savedStateRegistryOwner = LocalSavedStateRegistryOwner.current
    val latestState = rememberUpdatedState(state)

    DisposableEffect(externalDisplay?.displayId, enabled, activity) {
        if (!enabled || externalDisplay == null || activity == null || !externalDisplay.isValid) {
            return@DisposableEffect onDispose {}
        }

        var presentation: AuraTvLyricsPresentation? = null
        try {
            presentation = AuraTvLyricsPresentation(
                outerContext = activity,
                display = externalDisplay,
                lifecycleOwner = lifecycleOwner,
                viewModelStoreOwner = viewModelStoreOwner,
                savedStateRegistryOwner = savedStateRegistryOwner,
                stateProvider = latestState
            )
            presentation.show()
        } catch (_: WindowManager.InvalidDisplayException) {
            presentation = null
        } catch (_: SecurityException) {
            presentation = null
        } catch (_: Throwable) {
            presentation = null
        }

        onDispose {
            try {
                presentation?.dismiss()
            } catch (_: Throwable) {}
        }
    }
}

private class AuraTvLyricsPresentation(
    outerContext: Context,
    display: Display,
    private val lifecycleOwner: LifecycleOwner,
    private val viewModelStoreOwner: ViewModelStoreOwner?,
    private val savedStateRegistryOwner: SavedStateRegistryOwner,
    private val stateProvider: State<TvLyricsDisplayState>
) : Presentation(outerContext, display) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window?.let { w ->
            WindowCompat.setDecorFitsSystemWindows(w, false)
            w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val controller = WindowInsetsControllerCompat(w, w.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }

        val composeView = ComposeView(context).apply {
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(savedStateRegistryOwner)
            if (viewModelStoreOwner != null) {
                setViewTreeViewModelStoreOwner(viewModelStoreOwner)
            }
            setContent {
                TvFullscreenLyricsContent(state = stateProvider.value)
            }
        }
        setContentView(composeView)
    }
}

/**
 * Cinema-grade 16:9 widescreen lyrics stage designed for TV viewing distance.
 */
@Composable
fun TvFullscreenLyricsContent(
    state: TvLyricsDisplayState,
    modifier: Modifier = Modifier
) {
    val adjustedProgress = (state.progress + state.offsetMs).coerceAtLeast(0L)
    val activeIndex = remember(state.lyricsList, adjustedProgress) {
        if (state.lyricsList.isEmpty()) -1
        else {
            val idx = state.lyricsList.indexOfLast { it.timeMs <= adjustedProgress }
            if (idx == -1) 0 else idx.coerceIn(0, state.lyricsList.lastIndex)
        }
    }

    val stageTheme = remember(state.title, state.artist) {
        KaraokeStageTheme.resolveFromTrack(state.title, state.artist)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(state.theme.backgroundColor)
    ) {
        val screenHeight = maxHeight
        val isCompactHeight = screenHeight < 500.dp
        val activeFontSp = (screenHeight.value * 0.068f)
            .coerceIn(24f, 54f)
        val neighborFontSp = (activeFontSp * 0.62f)
            .coerceIn(15f, 34f)

        // Ambient stage backdrop
        KaraokeStageCanvas(
            theme = stageTheme,
            isPlaying = state.isPlaying,
            dynamicPrimary = state.theme.primaryColor,
            dynamicSecondary = state.theme.secondaryColor,
            auraColors = state.auraColors,
            modifier = Modifier.fillMaxSize()
        )

        if (state.screenSaverType != "None") {
            CanvasScreensaver(
                saverType = state.screenSaverType,
                theme = state.theme,
                isDimmedAod = false,
                modifier = Modifier.fillMaxSize(),
                isPlaying = state.isPlaying,
                auraColors = state.auraColors,
                activeLineIndex = activeIndex
            )
        }

        if (state.panelBackgroundEffect != "None" &&
            (state.screenSaverType == "None" || !state.panelBackgroundEffect.equals("Pulse", ignoreCase = true))
        ) {
            AmbientBackgroundEffect(
                effectName = state.panelBackgroundEffect,
                primaryColor = state.theme.primaryColor,
                secondaryColor = state.theme.secondaryColor,
                isAodMode = false,
                modifier = Modifier.fillMaxSize(),
                isPlaying = state.isPlaying,
                auraColors = state.auraColors,
                activeLineIndex = activeIndex
            )
        }

        // Subtle readability vignette
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.45f),
                        0.28f to Color.Black.copy(alpha = 0.16f),
                        0.72f to Color.Black.copy(alpha = 0.18f),
                        1f to Color.Black.copy(alpha = 0.58f)
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (isCompactHeight) 36.dp else 64.dp, vertical = if (isCompactHeight) 20.dp else 36.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Minimal TV Track Header
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.widthIn(max = 960.dp)
            ) {
                if (state.title.isNotBlank()) {
                    Text(
                        text = state.title.uppercase(Locale.getDefault()),
                        fontSize = (screenHeight.value * 0.024f).coerceIn(13f, 22f).sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = state.theme.primaryColor,
                        letterSpacing = 2.4.sp,
                        fontFamily = state.fontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (state.artist.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = state.artist,
                        fontSize = (screenHeight.value * 0.020f).coerceIn(11f, 18f).sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.72f),
                        fontFamily = state.fontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Center Widescreen Synchronized Lyrics Stage (Previous • Active • Next • After-Next)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 1120.dp),
                contentAlignment = Alignment.Center
            ) {
                if (state.lyricsList.isEmpty() || activeIndex !in state.lyricsList.indices) {
                    Text(
                        text = if (state.title.isBlank()) "Play music to show live lyrics" else "Waiting for synchronized lyrics...",
                        fontSize = neighborFontSp.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.55f),
                        fontFamily = state.fontFamily,
                        textAlign = TextAlign.Center
                    )
                } else {
                    val prevLine = state.lyricsList.getOrNull(activeIndex - 1)
                    val activeLine = state.lyricsList[activeIndex]
                    val nextLine = state.lyricsList.getOrNull(activeIndex + 1)
                    val afterNextLine = state.lyricsList.getOrNull(activeIndex + 2)

                    val pickText: (TimedLine) -> String = { line ->
                        val base = if (!state.useNativeScript && line.romanization.isNotBlank()) {
                            line.romanization
                        } else {
                            line.text
                        }
                        if (state.isAllCaps) base.uppercase(Locale.getDefault()) else base
                    }

                    val activeScale by animateFloatAsState(
                        targetValue = if (state.isPlaying) 1.0f else 0.96f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessLow
                        ),
                        label = "tv_active_scale"
                    )
                    val activeColor by animateColorAsState(
                        targetValue = Color.White,
                        animationSpec = tween(250, easing = FastOutSlowInEasing),
                        label = "tv_active_color"
                    )

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 10.dp else 18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (prevLine != null && prevLine.text.isNotBlank()) {
                            Text(
                                text = pickText(prevLine),
                                fontSize = neighborFontSp.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = state.fontFamily,
                                color = Color.White.copy(alpha = 0.34f),
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth(0.9f)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer(scaleX = activeScale, scaleY = activeScale),
                            contentAlignment = Alignment.Center
                        ) {
                            WordByWordLyricLine(
                                line = activeLine,
                                displayText = pickText(activeLine),
                                currentProgressMs = adjustedProgress,
                                isActive = true,
                                isWordSyncEnabled = state.isWordSyncEnabled,
                                primaryColor = state.theme.primaryColor,
                                secondaryColor = state.theme.secondaryColor,
                                fontSize = activeFontSp.sp,
                                fontWeight = state.fontWeight,
                                fontFamily = state.fontFamily,
                                lineHeight = (activeFontSp * 1.24f).sp,
                                textAlign = TextAlign.Center,
                                shadow = Shadow(
                                    color = state.theme.primaryColor.copy(alpha = 0.6f),
                                    blurRadius = 26f
                                ),
                                isAllCaps = state.isAllCaps,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (state.showTranslation && activeLine.translation.isNotBlank()) {
                            Text(
                                text = "“${activeLine.translation}”",
                                fontSize = (neighborFontSp * 0.85f).coerceIn(13f, 26f).sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = state.fontFamily,
                                color = state.theme.secondaryColor.copy(alpha = 0.92f),
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (nextLine != null && nextLine.text.isNotBlank()) {
                            Text(
                                text = pickText(nextLine),
                                fontSize = neighborFontSp.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = state.fontFamily,
                                color = activeColor.copy(alpha = 0.48f),
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth(0.9f)
                            )
                        }

                        if (!isCompactHeight && afterNextLine != null && afterNextLine.text.isNotBlank()) {
                            Text(
                                text = pickText(afterNextLine),
                                fontSize = (neighborFontSp * 0.88f).coerceIn(13f, 26f).sp,
                                fontWeight = FontWeight.Normal,
                                fontFamily = state.fontFamily,
                                color = Color.White.copy(alpha = 0.24f),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth(0.82f)
                            )
                        }
                    }
                }
            }

            // Minimal Widescreen Progress Bar
            val safeDuration = state.duration.coerceAtLeast(1L)
            val fraction = (state.progress.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
            Row(
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .widthIn(max = 880.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = formatTvTime(state.progress),
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.65f),
                    fontWeight = FontWeight.SemiBold
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.2f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction)
                            .clip(RoundedCornerShape(50))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(state.theme.primaryColor, state.theme.secondaryColor)
                                )
                            )
                    )
                }
                Text(
                    text = formatTvTime(state.duration),
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.65f),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

private fun formatTvTime(ms: Long): String {
    val totalSecs = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSecs / 60L
    val secs = totalSecs % 60L
    return "%d:%02d".format(mins, secs)
}
