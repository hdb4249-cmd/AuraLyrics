package com.example.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.TimedLine
import com.example.service.MediaStateHolder
import com.example.ui.theme.VisualThemePreset
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Modern M3 glassmorphic Offset Sync controller component allowing users to fine-tune
 * and adjust lyric display timestamps by +/- milliseconds to compensate for Bluetooth,
 * audio pipeline, or provider sync delays.
 */
@Composable
fun OffsetSyncController(
    currentOffsetMs: Long,
    onOffsetChanged: (Long) -> Unit,
    theme: VisualThemePreset,
    modifier: Modifier = Modifier,
    activeLine: TimedLine? = null,
    currentProgressMs: Long = 0L,
    compact: Boolean = false
) {
    var isExpanded by remember { mutableStateOf(!compact) }

    val statusColor = remember(currentOffsetMs, theme.primaryColor) {
        when {
            currentOffsetMs == 0L -> theme.primaryColor
            currentOffsetMs > 0L -> Color(0xFF00E5FF) // Cyan for delay/lag compensation
            else -> Color(0xFFFF4081) // Pink for lead compensation
        }
    }

    val offsetSeconds = currentOffsetMs / 1000f
    val formattedText = remember(currentOffsetMs) {
        if (currentOffsetMs == 0L) "0 ms (Synced)"
        else String.format(Locale.getDefault(), "%+d ms (%+.2fs)", currentOffsetMs, offsetSeconds)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("offset_sync_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.55f)),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            // Header Row with Title, Current Offset Badge, and Expand Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(statusColor.copy(alpha = 0.15f))
                            .border(1.dp, statusColor.copy(alpha = 0.5f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Offset Sync",
                            tint = statusColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "OFFSET SYNC CALIBRATION",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.2.sp,
                            color = statusColor
                        )
                        Text(
                            text = if (currentOffsetMs == 0L) "Synchronized with Audio" else if (currentOffsetMs > 0) "Lyrics Delayed by ${abs(currentOffsetMs)}ms" else "Lyrics Advanced by ${abs(currentOffsetMs)}ms",
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    }
                }

                // Digital Offset Value Pill Badge
                Surface(
                    onClick = { onOffsetChanged(0L) },
                    shape = RoundedCornerShape(12.dp),
                    color = statusColor.copy(alpha = 0.15f),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = formattedText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusColor
                        )
                        if (currentOffsetMs != 0L) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Reset to 0ms",
                                tint = statusColor,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Main Stepper Controls (+/- 50ms, +/- 100ms, +/- 500ms) split cleanly into two rows + Reset
            val resetActiveFg = if (0.299f * statusColor.red + 0.587f * statusColor.green + 0.114f * statusColor.blue > 0.52f) Color.Black else Color.White
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = { onOffsetChanged(currentOffsetMs - 500L) },
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("-500 ms", fontSize = 11.5.sp, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }

                    FilledTonalButton(
                        onClick = { onOffsetChanged(currentOffsetMs - 100L) },
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("-100 ms", fontSize = 11.5.sp, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }

                    FilledTonalButton(
                        onClick = { onOffsetChanged(currentOffsetMs - 50L) },
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("-50 ms", fontSize = 11.5.sp, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = { onOffsetChanged(currentOffsetMs + 50L) },
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("+50 ms", fontSize = 11.5.sp, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }

                    FilledTonalButton(
                        onClick = { onOffsetChanged(currentOffsetMs + 100L) },
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("+100 ms", fontSize = 11.5.sp, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }

                    FilledTonalButton(
                        onClick = { onOffsetChanged(currentOffsetMs + 500L) },
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color.White.copy(alpha = 0.08f)),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("+500 ms", fontSize = 11.5.sp, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                    }
                }

                if (currentOffsetMs != 0L) {
                    Button(
                        onClick = { onOffsetChanged(0L) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = statusColor,
                            contentColor = resetActiveFg
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Reset Offset to 0 ms",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Smooth Continuous Slider (-5000ms .. +5000ms)
            Column(modifier = Modifier.fillMaxWidth()) {
                Slider(
                    value = currentOffsetMs.toFloat().coerceIn(-5000f, 5000f),
                    onValueChange = { fVal ->
                        val snapped = (fVal / 50f).roundToLong() * 50L
                        onOffsetChanged(snapped)
                    },
                    valueRange = -5000f..5000f,
                    steps = 199, // 50ms increments between -5000 and +5000
                    colors = SliderDefaults.colors(
                        thumbColor = statusColor,
                        activeTrackColor = statusColor,
                        inactiveTrackColor = Color.White.copy(alpha = 0.15f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("offset_sync_slider")
                )

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("-5.0s (Earlier)", fontSize = 10.5.sp, color = Color.LightGray.copy(alpha = 0.7f))
                    Text("0s (Exact)", fontSize = 10.5.sp, color = Color.LightGray.copy(alpha = 0.7f))
                    Text("+5.0s (Later)", fontSize = 10.5.sp, color = Color.LightGray.copy(alpha = 0.7f))
                }
            }

            // Real-time Visual Comparison & Tap-to-Sync Helper
            if (activeLine != null) {
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                Spacer(modifier = Modifier.height(8.dp))

                val compensatedTime = (currentProgressMs + currentOffsetMs).coerceAtLeast(0L)
                val isExternalMode = MediaStateHolder.isExternalStandaloneMode()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.03f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isExternalMode) "EXTERNAL LIVE SYNC PREVIEW" else "ACTIVE LINE PREVIEW",
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusColor
                        )
                        Crossfade(
                            targetState = activeLine.text,
                            animationSpec = tween(350, easing = FastOutSlowInEasing),
                            label = "offset_active_line_crossfade"
                        ) { lineText ->
                            Text(
                                text = lineText,
                                fontSize = 11.sp,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Track: ${formatMs(currentProgressMs)}",
                                fontSize = 9.5.sp,
                                color = Color.LightGray
                            )
                            Text(
                                text = "Lyrics: ${formatMs(compensatedTime)}",
                                fontSize = 9.5.sp,
                                color = statusColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Jump/Snap Action for live alignment
                    OutlinedButton(
                        onClick = {
                            if (isExternalMode) {
                                MediaStateHolder.alignToLineAndPlay(activeLine.timeMs)
                            } else {
                                val diff = activeLine.timeMs - currentProgressMs
                                onOffsetChanged(diff.coerceIn(-15000L, 15000L))
                            }
                        },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = statusColor),
                        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.5f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Icon(Icons.Default.TouchApp, contentDescription = "Sync to Current Line", modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (isExternalMode) "Play Line" else "Snap to Line",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

private fun formatMs(ms: Long): String {
    val totalSecs = ms / 1000L
    val minutes = totalSecs / 60
    val seconds = totalSecs % 60
    val millis = (ms % 1000L) / 10
    return String.format(Locale.getDefault(), "%02d:%02d.%02d", minutes, seconds, millis)
}
