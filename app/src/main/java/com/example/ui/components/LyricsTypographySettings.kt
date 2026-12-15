package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.OverlayThemeConfig
import com.example.ui.theme.VisualThemePreset

/**
 * Settings UI component allowing users to toggle between different font weights and sizes
 * for the lyrics display to maximize legibility, contrast, and visual comfort during playback.
 */
@Composable
fun LyricsTypographySettings(
    fontSize: Float,
    onFontSizeChanged: (Float) -> Unit,
    fontWeightName: String,
    onFontWeightChanged: (String) -> Unit,
    theme: VisualThemePreset,
    fontFamily: FontFamily,
    modifier: Modifier = Modifier,
    isOverlayTarget: Boolean = false,
    onTargetChanged: ((Boolean) -> Unit)? = null,
    isAllCaps: Boolean = false,
    onAllCapsChanged: ((Boolean) -> Unit)? = null
) {
    val weightOptions = OverlayThemeConfig.FONT_WEIGHT_OPTIONS
    val resolvedWeight = OverlayThemeConfig.resolveFontWeight(fontWeightName)

    val sizePresets = listOf(
        "Compact" to 16f,
        "Normal" to 20f,
        "Large" to 24f,
        "Karaoke" to 30f
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("lyrics_typography_settings_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.55f)),
        border = BorderStroke(1.dp, theme.primaryColor.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            // Header with Title and Target Scope
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(theme.primaryColor.copy(alpha = 0.15f))
                            .border(1.dp, theme.primaryColor.copy(alpha = 0.5f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.FormatSize,
                            contentDescription = "Typography",
                            tint = theme.primaryColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "TYPOGRAPHY & READABILITY",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.5.sp,
                            color = theme.primaryColor
                        )
                        Text(
                            text = "Customize text weight & scale for optimal legibility",
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.6f)
                        )
                    }
                }

                // Current Size Badge
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = theme.primaryColor.copy(alpha = 0.15f),
                    border = BorderStroke(1.dp, theme.primaryColor.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = "${fontSize.toInt()} sp • $fontWeightName",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = theme.primaryColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 1. FONT WEIGHT SELECTION ROW
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "FONT WEIGHT",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = Color.LightGray
                )
                Text(
                    text = "Current: $fontWeightName",
                    fontSize = 9.5.sp,
                    color = theme.primaryColor,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Weight Selection Grid/Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val activeFg = if (0.299f * theme.primaryColor.red + 0.587f * theme.primaryColor.green + 0.114f * theme.primaryColor.blue > 0.52f) Color.Black else Color.White
                weightOptions.forEach { (name, weightVal) ->
                    val isSelected = fontWeightName.equals(name, ignoreCase = true)
                    val shortLabel = when (name) {
                        "Normal" -> "Norm"
                        "Medium" -> "Med"
                        "SemiBold" -> "Semi"
                        "Bold" -> "Bold"
                        "ExtraBold" -> "Heavy"
                        "Black" -> "Black"
                        else -> name.take(5)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.06f)
                            )
                            .border(
                                1.dp,
                                if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.12f),
                                RoundedCornerShape(8.dp)
                            )
                            .clickable { onFontWeightChanged(name) }
                            .padding(vertical = 8.dp, horizontal = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Aa",
                                fontSize = 13.sp,
                                fontWeight = weightVal,
                                fontFamily = fontFamily,
                                color = if (isSelected) activeFg else Color.White
                            )
                            Text(
                                text = shortLabel,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isSelected) activeFg.copy(alpha = 0.9f) else Color.LightGray,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 2. FONT SIZE CONTROLS
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "LYRICS FONT SIZE",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = Color.LightGray
                )
                Text(
                    text = "${fontSize.toInt()} sp",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = theme.primaryColor
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Quick Preset Size Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val activeFg = if (0.299f * theme.primaryColor.red + 0.587f * theme.primaryColor.green + 0.114f * theme.primaryColor.blue > 0.52f) Color.Black else Color.White
                sizePresets.forEach { (label, presetSize) ->
                    val isSelected = fontSize.toInt() == presetSize.toInt()
                    FilledTonalButton(
                        onClick = { onFontSizeChanged(presetSize) },
                        modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (isSelected) theme.primaryColor else Color.White.copy(alpha = 0.08f),
                            contentColor = if (isSelected) activeFg else Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = label,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Continuous Fine Slider (14sp .. 36sp)
            Slider(
                value = fontSize.coerceIn(14f, 36f),
                onValueChange = { onFontSizeChanged(it.coerceIn(14f, 36f)) },
                valueRange = 14f..36f,
                steps = 21,
                colors = SliderDefaults.colors(
                    thumbColor = theme.primaryColor,
                    activeTrackColor = theme.primaryColor,
                    inactiveTrackColor = Color.White.copy(alpha = 0.15f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("lyrics_font_size_slider")
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("14sp (Small)", fontSize = 10.5.sp, color = Color.LightGray.copy(alpha = 0.7f))
                Text("24sp (Standard)", fontSize = 10.5.sp, color = Color.LightGray.copy(alpha = 0.7f))
                Text("36sp (Karaoke)", fontSize = 10.5.sp, color = Color.LightGray.copy(alpha = 0.7f))
            }

            Spacer(modifier = Modifier.height(14.dp))

            // ALL CAPS SWITCH
            if (onAllCapsChanged != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "ALL CAPS Lyrics Display",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "Render all lyrics in main stage, overlay, and AOD in UPPERCASE",
                            fontSize = 11.sp,
                            color = Color.LightGray.copy(alpha = 0.75f),
                            lineHeight = 14.sp
                        )
                    }
                    val switchThumbFg = if (0.299f * theme.primaryColor.red + 0.587f * theme.primaryColor.green + 0.114f * theme.primaryColor.blue > 0.52f) Color.Black else Color.White
                    Switch(
                        checked = isAllCaps,
                        onCheckedChange = onAllCapsChanged,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = switchThumbFg,
                            checkedTrackColor = theme.primaryColor,
                            uncheckedTrackColor = Color.White.copy(alpha = 0.2f)
                        ),
                        modifier = Modifier.testTag("all_caps_switch_typography")
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
            }

            // 3. LIVE READABILITY PREVIEW SANDBOX
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "LIVE READABILITY PREVIEW",
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = theme.primaryColor
            )

            Spacer(modifier = Modifier.height(6.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF0C0C12))
                    .border(1.dp, theme.primaryColor.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                    .padding(14.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val prevLine = "Beneath the silver starlight sky"
                    val activeLine = "Following rhythms drifting by"
                    val nextLine = "Every note aligns in time"

                    // Inactive Previous Line
                    Text(
                        text = if (isAllCaps) prevLine.uppercase() else prevLine,
                        fontSize = (fontSize * 0.8f).coerceAtLeast(11f).sp,
                        fontWeight = if (resolvedWeight == FontWeight.Black || resolvedWeight == FontWeight.ExtraBold) FontWeight.Medium else FontWeight.Normal,
                        fontFamily = fontFamily,
                        color = Color.White.copy(alpha = 0.4f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    // Active Highlighted Line with User's Weight & Size
                    Text(
                        text = if (isAllCaps) activeLine.uppercase() else activeLine,
                        fontSize = fontSize.sp,
                        fontWeight = resolvedWeight,
                        fontFamily = fontFamily,
                        color = theme.highlightColor,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    // Subtitle translation preview
                    Text(
                        text = if (isAllCaps) "Siguiendo ritmos al pasar".uppercase() else "Siguiendo ritmos al pasar",
                        fontSize = (fontSize * 0.72f).coerceAtLeast(10f).sp,
                        fontWeight = FontWeight.Normal,
                        fontStyle = FontStyle.Italic,
                        fontFamily = fontFamily,
                        color = Color.White.copy(alpha = 0.75f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .padding(top = 3.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(theme.primaryColor.copy(alpha = 0.1f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    // Inactive Next Line
                    Text(
                        text = if (isAllCaps) nextLine.uppercase() else nextLine,
                        fontSize = (fontSize * 0.8f).coerceAtLeast(11f).sp,
                        fontWeight = if (resolvedWeight == FontWeight.Black || resolvedWeight == FontWeight.ExtraBold) FontWeight.Medium else FontWeight.Normal,
                        fontFamily = fontFamily,
                        color = Color.White.copy(alpha = 0.4f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
