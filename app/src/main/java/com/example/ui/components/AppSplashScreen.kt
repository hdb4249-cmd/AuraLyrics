package com.example.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Animated Boot-Up Splash Screen for "Lyrics Sync" / "AuraLyrics".
 * Matches the reference video recording with the multi-color animated logo
 * and "LYRICS SYNC - REAL-TIME MEDIA LYRICS ENGINE" branding.
 */
@Composable
fun AppSplashScreen(
    onSplashFinished: () -> Unit
) {
    var isDismissed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(1400)
        if (!isDismissed) {
            isDismissed = true
            onSplashFinished()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0B0E17),
                        Color(0xFF0D0D18),
                        Color(0xFF05070D)
                    )
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (!isDismissed) {
                    isDismissed = true
                    onSplashFinished()
                }
            }
            .testTag("app_splash_screen"),
        contentAlignment = Alignment.Center
    ) {
        AnimatedAppLogo(
            modifier = Modifier
                .statusBarsPadding()
                .padding(24.dp),
            onAnimationComplete = {
                // Main sequence completed
            }
        )

        // Subtle skip hint safely above system navigation bars
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
                .alpha(0.65f)
        ) {
            Text(
                text = "Tap anywhere to skip • AuraLyrics",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.75f),
                letterSpacing = 0.5.sp
            )
        }
    }
}
