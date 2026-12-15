package com.example.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val AuraDarkColorScheme = darkColorScheme(
  primary = Color(0xFF00F2FE),
  onPrimary = Color(0xFF04141A),
  primaryContainer = Color(0xFF093640),
  onPrimaryContainer = Color(0xFFB5F7FF),
  secondary = Color(0xFF8B93FF),
  onSecondary = Color(0xFF0B0E24),
  secondaryContainer = Color(0xFF1F244D),
  onSecondaryContainer = Color(0xFFDEE0FF),
  tertiary = Color(0xFFFF70A6),
  onTertiary = Color(0xFF2B0716),
  background = Color(0xFF070A10),
  onBackground = Color(0xFFF3F6FC),
  surface = Color(0xFF0D111A),
  onSurface = Color(0xFFF3F6FC),
  surfaceVariant = Color(0xFF161C2B),
  onSurfaceVariant = Color(0xFFB8C2D6),
  outline = Color(0xFF2D374D),
  error = Color(0xFFFF6E6E),
  onError = Color(0xFF2B0808)
)

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = true,
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme = when {
    dynamicColor && darkTheme && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
      dynamicDarkColorScheme(LocalContext.current)
    }
    else -> AuraDarkColorScheme
  }

  MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
}
