package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.VisualThemePreset

@Composable
fun PrivacyPolicyDialog(
    theme: VisualThemePreset,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(16.dp)
                .testTag("privacy_policy_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF12141A),
            tonalElevation = 12.dp,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                // Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(theme.primaryColor.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = theme.primaryColor,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Privacy & Data Disclosure",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "Last Updated: December 2026 • Cloud Account, Song Recognition & Local Sync",
                                fontSize = 11.sp,
                                color = Color.LightGray.copy(alpha = 0.72f)
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .background(Color.White.copy(alpha = 0.08f), CircleShape)
                            .testTag("close_privacy_dialog")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                Spacer(modifier = Modifier.height(14.dp))

                // Scrollable Content
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    // Summary Banner
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = theme.primaryColor.copy(alpha = 0.1f)),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, theme.primaryColor.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = theme.primaryColor, modifier = Modifier.size(24.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "Core lyrics sync works without an account. Signing in with Google, Microsoft, or Facebook is optional and only stores your user ID, name, email, and Premium entitlement status.",
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.9f),
                                lineHeight = 16.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // SECTION 1: DATA MINIMIZATION
                    DisclosureSectionHeader("1. MINIMAL DATA TRANSMISSION", theme.primaryColor)
                    DisclosureParagraph(
                        "When retrieving synchronized lyrics and track visuals, AuraLyrics transmits ONLY the following track metadata:"
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    BulletPoint("Track Title (e.g. \"Song Name\")")
                    BulletPoint("Artist Name (e.g. \"Artist Name\")")
                    BulletPoint("Track Duration in seconds (e.g. 214s) for synchronization matching")
                    Spacer(modifier = Modifier.height(6.dp))
                    DisclosureParagraph(
                        "When retrieving synchronized lyrics, track metadata, and cover art via public catalogs (LRCLIB, Apple iTunes, Deezer, MusicBrainz, and optional community endpoints), AuraLyrics transmits ONLY track title, artist name, and duration."
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    DisclosureParagraph(
                        "No advertising IDs, GPS locations, contacts, or personal messages are ever collected, stored, or sold."
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    // SECTION 2: OPTIONAL CLOUD ACCOUNT & PREMIUM STATUS
                    DisclosureSectionHeader("2. OPTIONAL ACCOUNT & PREMIUM ENTITLEMENT", theme.primaryColor)
                    DisclosureParagraph(
                        "If you choose to sign in via Google, Microsoft, or Facebook (powered by Firebase Authentication and Cloud Firestore), we store only your Firebase User ID, display name, email address, sign-in provider, and Premium entitlement tier so your Pro status syncs across sessions. On-device motion and light sensors used by OLED Power Saver run strictly locally in memory."
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    // SECTION 3: PERMISSIONS JUSTIFICATIONS
                    DisclosureSectionHeader("3. ANDROID PERMISSIONS BREAKDOWN", theme.primaryColor)
                    DisclosureParagraph(
                        "In compliance with Google Play guidelines, each requested system permission is used strictly for its declared on-device function:"
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    PermissionItem(
                        icon = Icons.Default.NotificationsActive,
                        title = "Notification Access (BIND_NOTIFICATION_LISTENER_SERVICE)",
                        badge = "ON-DEVICE MEDIA ONLY",
                        badgeColor = Color(0xFF4CAF50),
                        explanation = "Used exclusively on-device to inspect active MediaSession broadcasts from installed music players to detect current track titles, artist names, and playback timeline positions. STRICT POLICY: AuraLyrics NEVER reads, logs, or transmits personal chat messages, SMS, emails, or private notifications."
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    PermissionItem(
                        icon = Icons.Default.Layers,
                        title = "Display Over Other Apps (SYSTEM_ALERT_WINDOW)",
                        badge = "FLOATING HUD",
                        badgeColor = Color(0xFF00E5FF),
                        explanation = "Required to render the floating lyrics stage, transparent karaoke bubble, and ghost lock view over other running apps while multitasking."
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    PermissionItem(
                        icon = Icons.Default.Mic,
                        title = "Record Audio / Microphone (RECORD_AUDIO — Optional)",
                        badge = "ON-DEMAND TRANSIENT CLIP",
                        badgeColor = Color(0xFFFFB300),
                        explanation = "Used solely when you tap Identify Song to detect music playing nearby. A brief (~5 second) transient audio clip is held in memory, fingerprinted over encrypted HTTPS TLS via the AudD music recognition API (or transcribed on-device with Android SpeechRecognizer and matched against public LRCLIB lyrics) to identify track title, artist, and exact timestamp, and immediately discarded. Audio is never saved to storage, never logged, and never used for advertising."
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    // SECTION 4: LOCAL CACHE & 7-DAY RETENTION
                    DisclosureSectionHeader("4. LOCAL STORAGE & 7-DAY RETENTION", theme.primaryColor)
                    DisclosureParagraph(
                        "Retrieved lyrics are saved locally on-device in a Room SQLite database for fast offline access. We enforce an automatic 7-day short retention policy: cached lyrics older than 7 days are automatically pruned and deleted. Users can also manually clear the entire database cache at any time via Settings."
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    // SECTION 5: CONTACT
                    DisclosureSectionHeader("5. DEVELOPER CONTACT & INQUIRIES", theme.primaryColor)
                    DisclosureParagraph(
                        "If you have questions, feedback, or compliance inquiries regarding this Privacy Policy, please contact our support team at: hdb4249@gmail.com"
                    )

                    Spacer(modifier = Modifier.height(24.dp))
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Bottom Action
                val acceptContentColor = if (0.299f * theme.primaryColor.red + 0.587f * theme.primaryColor.green + 0.114f * theme.primaryColor.blue > 0.52f) Color.Black else Color.White
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("dismiss_privacy_policy_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = theme.primaryColor, contentColor = acceptContentColor),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("I Understand & Accept", color = acceptContentColor, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun DisclosureSectionHeader(title: String, accentColor: Color) {
    Text(
        text = title,
        fontWeight = FontWeight.Bold,
        color = accentColor,
        fontSize = 12.sp,
        letterSpacing = 1.sp
    )
    Spacer(modifier = Modifier.height(4.dp))
}

@Composable
private fun DisclosureParagraph(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        color = Color.LightGray.copy(alpha = 0.85f),
        lineHeight = 16.5.sp
    )
}

@Composable
private fun BulletPoint(text: String) {
    Row(modifier = Modifier.padding(start = 8.dp, bottom = 3.dp), verticalAlignment = Alignment.Top) {
        Text("• ", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        Text(text, color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun PermissionItem(
    icon: ImageVector,
    title: String,
    badge: String,
    badgeColor: Color,
    explanation: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.03f)),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.07f))
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(badgeColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = badgeColor, modifier = Modifier.size(18.dp))
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .background(badgeColor.copy(alpha = 0.15f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(badge, color = badgeColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(explanation, fontSize = 11.5.sp, color = Color.LightGray.copy(alpha = 0.8f), lineHeight = 15.5.sp)
            }
        }
    }
}
