package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.LyricsViewModel
import com.example.ui.theme.VisualThemePreset

/**
 * PremiumFeatureGate wraps any premium/exclusive content in Jetpack Compose.
 *
 * If the user is not authenticated OR lacks a valid subscription, it renders
 * the content beneath a secure, non-interactive visual scrim and displays a prominent
 * 'Unlock Premium' overlay with a 'Subscribe Now' call-to-action button.
 *
 * When the user is authenticated and possesses a valid subscription, the content
 * is rendered normally without any overlay.
 */
@Composable
fun PremiumFeatureGate(
    isAuthenticated: Boolean,
    isSubscribed: Boolean,
    onSubscribeClick: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Unlock Premium",
    description: String? = null,
    featureBadge: String? = null,
    accentColor: Color = Color(0xFF00F2FE),
    contentAlphaWhenLocked: Float = 0.25f,
    content: @Composable () -> Unit
) {
    val isUnlocked = isAuthenticated && isSubscribed

    if (isUnlocked) {
        Box(modifier = modifier.testTag("premium_feature_gate")) {
            content()
        }
    } else {
        val resolvedDescription = description ?: if (!isAuthenticated) {
            "Sign in with an active subscription to access this exclusive feature."
        } else {
            "An active AuraLyrics Pro subscription is required to use this feature."
        }

        Box(
            modifier = modifier
                .defaultMinSize(minHeight = 180.dp)
                .testTag("premium_feature_gate"),
            contentAlignment = Alignment.Center
        ) {
            // Layer 1: Gated content (rendered with diminished opacity, touches swallowed)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = contentAlphaWhenLocked.coerceIn(0.05f, 0.9f)
                    }
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent()
                            }
                        }
                    }
            ) {
                content()
            }

            // Layer 2: High-Fidelity Glassmorphic Scrim Backdrop covering content bounds
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xDD090D16),
                                Color(0xF0090D16),
                                Color(0xFA05080E)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        color = accentColor.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(16.dp)
                    )
            )

            // Layer 3: Centered 'Unlock Premium' Card with 'Subscribe Now' Button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
                    .testTag("premium_feature_gate_overlay"),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF131A26).copy(alpha = 0.95f)),
                    border = BorderStroke(1.2.dp, accentColor.copy(alpha = 0.5f)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 400.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        // Glowing Pro Icon Halo
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            accentColor.copy(alpha = 0.35f),
                                            accentColor.copy(alpha = 0.08f)
                                        )
                                    )
                                )
                                .border(1.2.dp, accentColor.copy(alpha = 0.7f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.WorkspacePremium,
                                contentDescription = "Premium Lock",
                                tint = accentColor,
                                modifier = Modifier.size(26.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // 'Unlock Premium' Title
                        Text(
                            text = title,
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("unlock_premium_title")
                        )

                        if (!featureBadge.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Surface(
                                color = accentColor.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f))
                            ) {
                                Text(
                                    text = featureBadge.uppercase(),
                                    color = accentColor,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Subtitle / Description
                        Text(
                            text = resolvedDescription,
                            color = Color.LightGray.copy(alpha = 0.85f),
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        // 'Subscribe Now' Button
                        val buttonContentColor = if (
                            0.299f * accentColor.red + 0.587f * accentColor.green + 0.114f * accentColor.blue > 0.52f
                        ) {
                            Color.Black
                        } else {
                            Color.White
                        }

                        Button(
                            onClick = onSubscribeClick,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentColor,
                                contentColor = buttonContentColor
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("subscribe_now_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.LockOpen,
                                contentDescription = null,
                                tint = buttonContentColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Subscribe Now",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Convenience overload accepting a direct boolean flag [isUnlocked].
 */
@Composable
fun PremiumFeatureGate(
    isUnlocked: Boolean,
    onSubscribeClick: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Unlock Premium",
    description: String? = null,
    featureBadge: String? = null,
    accentColor: Color = Color(0xFF00F2FE),
    contentAlphaWhenLocked: Float = 0.25f,
    content: @Composable () -> Unit
) {
    PremiumFeatureGate(
        isAuthenticated = isUnlocked,
        isSubscribed = isUnlocked,
        onSubscribeClick = onSubscribeClick,
        modifier = modifier,
        title = title,
        description = description,
        featureBadge = featureBadge,
        accentColor = accentColor,
        contentAlphaWhenLocked = contentAlphaWhenLocked,
        content = content
    )
}

/**
 * Convenience overload accepting [LyricsViewModel] to automatically query
 * the authenticated account state and cloud subscription entitlement.
 */
@Composable
fun PremiumFeatureGate(
    viewModel: LyricsViewModel,
    onSubscribeClick: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Unlock Premium",
    description: String? = null,
    featureBadge: String? = null,
    theme: VisualThemePreset? = null,
    contentAlphaWhenLocked: Float = 0.25f,
    content: @Composable () -> Unit
) {
    val authUser by viewModel.authUser.collectAsState()
    val isPremiumActive by viewModel.isPremiumActive.collectAsState()
    val testOverride by viewModel.testPremiumOverride.collectAsState()
    val isAuthenticated = (authUser != null) || (com.example.BuildConfig.DEBUG && testOverride)
    val isSubscribed = isPremiumActive
    val resolvedAccent = theme?.primaryColor ?: Color(0xFF00F2FE)

    PremiumFeatureGate(
        isAuthenticated = isAuthenticated,
        isSubscribed = isSubscribed,
        onSubscribeClick = onSubscribeClick,
        modifier = modifier,
        title = title,
        description = description,
        featureBadge = featureBadge,
        accentColor = resolvedAccent,
        contentAlphaWhenLocked = contentAlphaWhenLocked,
        content = content
    )
}
