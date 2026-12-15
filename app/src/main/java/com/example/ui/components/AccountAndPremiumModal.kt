package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.firebase.AccountEntitlementState
import com.example.firebase.AuthProviderType
import com.example.firebase.AuthUserInfo
import com.example.ui.theme.VisualThemePreset

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun Color.contrastInk(): Color {
    val lum = 0.299f * red + 0.587f * green + 0.114f * blue
    return if (lum > 0.52f) Color.Black else Color.White
}

@Composable
fun ProLockBadge(
    primaryColor: Color,
    modifier: Modifier = Modifier,
    label: String = "PRO"
) {
    Surface(
        modifier = modifier,
        color = primaryColor.copy(alpha = 0.16f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, primaryColor.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = "Premium Feature",
                tint = primaryColor,
                modifier = Modifier.size(10.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(
                text = label,
                color = primaryColor,
                fontSize = 9.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.SansSerif,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
fun AccountEntitlementCard(
    theme: VisualThemePreset,
    authUser: AuthUserInfo?,
    entitlementState: AccountEntitlementState,
    isPremiumActive: Boolean,
    isCloudPremium: Boolean,
    testPremiumOverride: Boolean,
    isAuthBusy: Boolean,
    authError: String?,
    onGoogleSignIn: () -> Unit,
    onMicrosoftSignIn: () -> Unit,
    onFacebookSignIn: () -> Unit,
    onRefreshEntitlement: () -> Unit,
    onSignOut: () -> Unit,
    onToggleTestPremium: (Boolean) -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryFg = theme.primaryColor.contrastInk()
    val isDebugQaMode = com.example.BuildConfig.DEBUG && testPremiumOverride
    val statusColor = when {
        isCloudPremium -> Color(0xFF00E676)
        isDebugQaMode -> Color(0xFFFFB74D)
        else -> Color(0xFF90CAF9)
    }
    val statusBadgeText = when {
        isCloudPremium -> "CLOUD PRO ACTIVE"
        isDebugQaMode -> "QA TEST PRO ON"
        authUser != null -> "FREE ACCOUNT"
        else -> "SIGNED OUT"
    }

    Card(
        modifier = modifier.fillMaxWidth().testTag("account_entitlement_card"),
        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.04f)),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, theme.primaryColor.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(theme.primaryColor.copy(alpha = 0.3f), theme.secondaryColor.copy(alpha = 0.3f))
                                )
                            )
                            .border(1.dp, theme.primaryColor.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (authUser != null) {
                            Text(
                                text = authUser.displayName.take(1).uppercase(),
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.AccountCircle,
                                contentDescription = null,
                                tint = theme.primaryColor,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = authUser?.displayName ?: "AuraLyrics Cloud Account",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = authUser?.let {
                                val mail = it.email.ifBlank { it.uid.take(12) }
                                "${it.providerType.displayLabel} • $mail"
                            } ?: "Sign in to sync and verify Premium entitlement",
                            color = Color.LightGray.copy(alpha = 0.72f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    color = statusColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = statusBadgeText,
                        color = statusColor,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.SansSerif,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (authError != null) {
                Surface(
                    color = Color(0xFFFF5252).copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFFFF5252).copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = Color(0xFFFF8A80), modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = authError,
                            color = Color(0xFFFFCDD2),
                            fontSize = 11.sp,
                            lineHeight = 14.5.sp,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismissError, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss error", tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }

            if (authUser == null) {
                ProviderSignInButtons(
                    theme = theme,
                    isBusy = isAuthBusy,
                    onGoogleSignIn = onGoogleSignIn,
                    onMicrosoftSignIn = onMicrosoftSignIn,
                    onFacebookSignIn = onFacebookSignIn
                )
            } else {
                // Signed-in Cloud Entitlement Details + Actions
                val loadedAccount = (entitlementState as? AccountEntitlementState.Loaded)?.account
                val tierText = when {
                    loadedAccount == null && entitlementState is AccountEntitlementState.Loading -> "Fetching cloud account status..."
                    entitlementState is AccountEntitlementState.Error -> entitlementState.message
                    loadedAccount?.premiumActive == true -> "Tier: ${loadedAccount.premiumTier.uppercase()} • Verified via Cloud Database"
                    com.example.BuildConfig.DEBUG -> "Tier: FREE • Upgrade or enable QA Test Mode below to preview Pro features"
                    else -> "Tier: FREE • Upgrade your account to unlock AuraLyrics Pro features"
                }
                Text(
                    text = tierText,
                    color = if (loadedAccount?.premiumActive == true) Color(0xFF81C784) else Color.LightGray.copy(alpha = 0.78f),
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onRefreshEntitlement,
                        enabled = !isAuthBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = theme.primaryColor, contentColor = primaryFg),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp).testTag("refresh_entitlement_btn")
                    ) {
                        if (isAuthBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = primaryFg)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = null, tint = primaryFg, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sync Status", color = primaryFg, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
                    }

                    OutlinedButton(
                        onClick = onSignOut,
                        enabled = !isAuthBusy,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.heightIn(min = 44.dp).testTag("sign_out_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sign Out", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                }
            }

            if (com.example.BuildConfig.DEBUG) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                // QA / Developer Sandbox Testing Access (debug builds only)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (testPremiumOverride) Color(0xFFFFB74D).copy(alpha = 0.10f)
                            else Color.White.copy(alpha = 0.03f)
                        )
                        .border(
                            1.dp,
                            if (testPremiumOverride) Color(0xFFFFB74D).copy(alpha = 0.45f) else Color.White.copy(alpha = 0.08f),
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { onToggleTestPremium(!testPremiumOverride) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Science,
                                contentDescription = null,
                                tint = Color(0xFFFFB74D),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Test Premium Features (QA Mode)",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (isPremiumActive && !isCloudPremium) {
                                "Testing bypass active — all locked Pro features are temporarily unlocked locally."
                            } else {
                                "Toggle ON to test all locked Pro themes, haptics, Ghost-Lock, and visualizers."
                            },
                            color = Color.LightGray.copy(alpha = 0.72f),
                            fontSize = 10.5.sp,
                            lineHeight = 14.sp
                        )
                    }

                    Switch(
                        checked = testPremiumOverride,
                        onCheckedChange = onToggleTestPremium,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFFFFB74D),
                            checkedTrackColor = Color(0xFFFFB74D).copy(alpha = 0.35f)
                        ),
                        modifier = Modifier.testTag("test_premium_toggle")
                    )
                }
            }
        }
    }
}

@Composable
fun ProviderSignInButtons(
    theme: VisualThemePreset,
    isBusy: Boolean,
    onGoogleSignIn: () -> Unit,
    onMicrosoftSignIn: () -> Unit,
    onFacebookSignIn: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Google Sign-In (Credential Manager)
        Button(
            onClick = onGoogleSignIn,
            enabled = !isBusy,
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF1F1F1F)),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("google_signin_btn")
        ) {
            Text(
                text = "G",
                color = Color(0xFF4285F4),
                fontWeight = FontWeight.Black,
                fontSize = 16.sp,
                fontFamily = FontFamily.SansSerif
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = if (isBusy) "Signing in..." else "Continue with Google",
                color = Color(0xFF1F1F1F),
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                softWrap = false
            )
        }

        // Microsoft & Facebook Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onMicrosoftSignIn,
                enabled = !isBusy,
                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color(0xFF16202E)),
                border = BorderStroke(1.dp, Color(0xFF00A4EF).copy(alpha = 0.5f)),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("microsoft_signin_btn")
            ) {
                Icon(Icons.Default.Window, contentDescription = null, tint = Color(0xFF00A4EF), modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Microsoft", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, softWrap = false)
            }

            OutlinedButton(
                onClick = onFacebookSignIn,
                enabled = !isBusy,
                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color(0xFF152038)),
                border = BorderStroke(1.dp, Color(0xFF1877F2).copy(alpha = 0.65f)),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("facebook_signin_btn")
            ) {
                Icon(Icons.Default.Public, contentDescription = null, tint = Color(0xFF4C9AFF), modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Facebook", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, softWrap = false)
            }
        }

        if (isBusy) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = theme.primaryColor)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Connecting account & checking Premium status...", color = Color.LightGray, fontSize = 11.sp)
            }
        }
    }
}

@Composable
fun PremiumUnlockDialog(
    featureName: String?,
    theme: VisualThemePreset,
    authUser: AuthUserInfo?,
    entitlementState: AccountEntitlementState,
    isPremiumActive: Boolean,
    isCloudPremium: Boolean,
    testPremiumOverride: Boolean,
    isAuthBusy: Boolean,
    authError: String?,
    onGoogleSignIn: () -> Unit,
    onMicrosoftSignIn: () -> Unit,
    onFacebookSignIn: () -> Unit,
    onRefreshEntitlement: () -> Unit,
    onSignOut: () -> Unit,
    onToggleTestPremium: (Boolean) -> Unit,
    onDismissError: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .widthIn(max = 560.dp)
                .testTag("premium_unlock_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF0E131D),
            border = BorderStroke(1.2.dp, theme.primaryColor.copy(alpha = 0.55f)),
            tonalElevation = 16.dp
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(theme.primaryColor.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPremiumActive) Icons.Default.Verified else Icons.Default.WorkspacePremium,
                                contentDescription = null,
                                tint = theme.primaryColor,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = if (isPremiumActive) "AuraLyrics Pro Active" else "AuraLyrics Pro Feature",
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp
                            )
                            Text(
                                text = featureName?.takeIf { it.isNotBlank() }
                                    ?: "Sync your account to verify Premium status",
                                color = theme.primaryColor,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(44.dp)
                            .background(Color.White.copy(alpha = 0.08f), CircleShape)
                            .testTag("close_premium_dialog_btn")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }

                if (!isPremiumActive) {
                    Surface(
                        color = theme.primaryColor.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, theme.primaryColor.copy(alpha = 0.28f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Included with AuraLyrics Pro:",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            val perks = listOf(
                                "All Studio Color Themes & Curated Ambient Presets",
                                "Floating Ghost-Lock Mode, Custom Hex & Word-by-Word Karaoke",
                                "Haptic Line Transition Engine",
                                "Luxury Space-Dust, Warp Grid & Particle Visualizers",
                                "Cyber Deck, Celestial Orbit & Neon Horizon AOD Clocks"
                            )
                            perks.forEach { perk ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = theme.primaryColor, modifier = Modifier.size(13.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(perk, color = Color.White.copy(alpha = 0.88f), fontSize = 11.sp, lineHeight = 14.sp)
                                }
                            }
                        }
                    }
                }

                AccountEntitlementCard(
                    theme = theme,
                    authUser = authUser,
                    entitlementState = entitlementState,
                    isPremiumActive = isPremiumActive,
                    isCloudPremium = isCloudPremium,
                    testPremiumOverride = testPremiumOverride,
                    isAuthBusy = isAuthBusy,
                    authError = authError,
                    onGoogleSignIn = onGoogleSignIn,
                    onMicrosoftSignIn = onMicrosoftSignIn,
                    onFacebookSignIn = onFacebookSignIn,
                    onRefreshEntitlement = onRefreshEntitlement,
                    onSignOut = onSignOut,
                    onToggleTestPremium = onToggleTestPremium,
                    onDismissError = onDismissError
                )
            }
        }
    }
}
