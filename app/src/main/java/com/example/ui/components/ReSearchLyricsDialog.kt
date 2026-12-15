package com.example.ui.components

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.api.LyricsCandidate
import com.example.service.MediaStateHolder
import com.example.ui.LyricsViewModel
import com.example.ui.theme.VisualThemePreset
import kotlin.math.abs

private val VERSION_MODIFIER_CHIPS = listOf(
    "All" to "",
    "Remix" to "remix",
    "Slowed" to "slowed",
    "Sped Up" to "sped up",
    "Acoustic" to "acoustic",
    "Live" to "live",
    "Cover" to "cover"
)

private fun stripVersionTagsForBaseQuery(raw: String): String {
    return raw
        .replace(Regex("""(?i)\b(?:remix|slowed|sped\s*up|speed\s*up|nightcore|reverb|acoustic|live|unplugged|cover|instrumental)\b"""), "")
        .replace(Regex("""\s{2,}"""), " ")
        .trim()
}

/**
 * Interactive Dialog that enables users to re-search lyrics, resolve truncated/short or
 * out-of-sync lyrics, and pick exact song versions (remixes, slowed, sped up, acoustic, live).
 */
@Composable
fun ReSearchLyricsDialog(
    initialQuery: String,
    viewModel: LyricsViewModel,
    theme: VisualThemePreset,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val resolvedInitial = remember(initialQuery) {
        if (initialQuery.isNotBlank()) initialQuery.trim()
        else {
            val t = viewModel.currentTitle.value
            val a = viewModel.currentArtist.value
            "$t $a".trim()
        }
    }
    var queryText by remember { mutableStateOf(resolvedInitial) }
    var selectedVersionTag by remember { mutableStateOf("") }

    val candidates by viewModel.lyricsCandidates.collectAsState()
    val isSearching by viewModel.isSearchingCandidates.collectAsState()
    val activeDurationMs by viewModel.duration.collectAsState()
    val activeDurationSecs = remember(activeDurationMs) { activeDurationMs / 1000L }

    // Trigger initial search automatically when dialog opens
    LaunchedEffect(resolvedInitial) {
        if (resolvedInitial.isNotBlank()) {
            viewModel.searchLyricsCandidates(resolvedInitial)
        }
    }

    val dialogBg = remember(theme.backgroundColor) {
        lerp(Color(0xFF0B0D16), theme.backgroundColor, 0.55f).copy(alpha = 0.96f)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .fillMaxWidth(0.92f)
                .heightIn(max = 680.dp)
                .testTag("research_lyrics_dialog"),
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = dialogBg),
            border = BorderStroke(1.5.dp, theme.primaryColor.copy(alpha = 0.65f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                // Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(theme.primaryColor.copy(alpha = 0.2f))
                                .border(1.dp, theme.primaryColor, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = theme.primaryColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "FIND EXACT VERSION & SYNC",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.9.sp,
                                color = Color.White
                            )
                            Text(
                                text = "Not the version you're listening to? Search exact mix, remix, or adjust timing",
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp,
                                color = Color.LightGray.copy(alpha = 0.78f)
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp).testTag("close_research_dialog_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Search Input & Execute Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = queryText,
                        onValueChange = {
                            queryText = it
                            selectedVersionTag = ""
                        },
                        placeholder = {
                            Text("Song title, remix, slowed, or artist...", fontSize = 12.sp, color = Color.Gray)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .testTag("research_query_input"),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                keyboardController?.hide()
                                if (queryText.isBlank()) {
                                    Toast.makeText(context, "Please enter a search query", Toast.LENGTH_SHORT).show()
                                } else {
                                    viewModel.searchLyricsCandidates(queryText)
                                }
                            }
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = theme.primaryColor,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )

                    val searchBtnFg = if (0.299f * theme.primaryColor.red + 0.587f * theme.primaryColor.green + 0.114f * theme.primaryColor.blue > 0.52f) Color.Black else Color.White
                    Button(
                        onClick = {
                            keyboardController?.hide()
                            if (queryText.isBlank()) {
                                Toast.makeText(context, "Please enter a search query", Toast.LENGTH_SHORT).show()
                            } else {
                                viewModel.searchLyricsCandidates(queryText)
                            }
                        },
                        modifier = Modifier
                            .heightIn(min = 52.dp)
                            .testTag("research_execute_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = theme.primaryColor, contentColor = searchBtnFg),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        if (isSearching) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = searchBtnFg,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Search",
                                    tint = searchBtnFg,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Search",
                                    color = searchBtnFg,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Quick Version / Remix Modifier Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val chipFg = if (0.299f * theme.primaryColor.red + 0.587f * theme.primaryColor.green + 0.114f * theme.primaryColor.blue > 0.52f) Color.Black else Color.White
                    VERSION_MODIFIER_CHIPS.forEach { (label, token) ->
                        val isChipActive = selectedVersionTag == token
                        Surface(
                            onClick = {
                                selectedVersionTag = token
                                val base = stripVersionTagsForBaseQuery(queryText).ifBlank { stripVersionTagsForBaseQuery(resolvedInitial) }
                                val updated = if (token.isBlank()) base else "$base $token".trim()
                                queryText = updated
                                if (updated.isNotBlank()) {
                                    viewModel.searchLyricsCandidates(updated)
                                }
                            },
                            shape = RoundedCornerShape(50),
                            color = if (isChipActive) theme.primaryColor else Color.White.copy(alpha = 0.07f),
                            border = BorderStroke(
                                1.dp,
                                if (isChipActive) theme.primaryColor else theme.primaryColor.copy(alpha = 0.30f)
                            ),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .testTag("version_chip_${label.lowercase().replace(" ", "_")}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 11.sp,
                                    fontWeight = if (isChipActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    color = if (isChipActive) chipFg else Color.White,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Quick Offset Stepper (In-dialog sync fine-tuning)
                val currentOffset by MediaStateHolder.lyricsOffset.collectAsState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Fine Sync Offset",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        Text(
                            text = "${if (currentOffset >= 0) "+$currentOffset" else "$currentOffset"} ms",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (currentOffset == 0L) Color.White else theme.primaryColor
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { MediaStateHolder.adjustLyricsOffset(-500L) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.3f))
                        ) {
                            Text("-0.5s", fontSize = 11.5.sp, color = Color.White, maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = { MediaStateHolder.adjustLyricsOffset(500L) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.3f))
                        ) {
                            Text("+0.5s", fontSize = 11.5.sp, color = Color.White, maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = { MediaStateHolder.resetLyricsOffset() },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            border = BorderStroke(0.8.dp, theme.primaryColor.copy(alpha = 0.55f))
                        ) {
                            Text("Reset", fontSize = 11.5.sp, color = theme.primaryColor, maxLines = 1, softWrap = false)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Results Container
                if (isSearching) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(
                            color = theme.primaryColor,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Searching for exact lyric versions...",
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 12.sp
                        )
                    }
                } else if (candidates.isNotEmpty()) {
                    Text(
                        text = "CHOOSE VERSION (${candidates.size} MATCHES FOUND)",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        color = theme.primaryColor,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(
                            items = candidates,
                            key = { idx, cand -> "${idx}_${cand.id}_${cand.title.hashCode()}" }
                        ) { _, candidate ->
                            CandidateLyricsCard(
                                candidate = candidate,
                                activeDurationSecs = activeDurationSecs,
                                theme = theme,
                                onSelect = {
                                    viewModel.applySelectedCandidate(candidate)
                                    Toast.makeText(
                                        context,
                                        "Applied '${candidate.title}' (${candidate.lineCount} lines)",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    onDismiss()
                                }
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            tint = theme.secondaryColor.copy(alpha = 0.6f),
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No candidate versions found yet",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Try tapping a version chip above or adding remix / artist keywords",
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 11.sp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = {
                                val t = viewModel.currentTitle.value
                                val a = viewModel.currentArtist.value
                                queryText = "$t $a".trim()
                                selectedVersionTag = ""
                                if (queryText.isNotBlank()) {
                                    viewModel.searchLyricsCandidates(queryText)
                                }
                            },
                            modifier = Modifier.heightIn(min = 42.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = theme.primaryColor.copy(alpha = 0.25f)),
                            border = BorderStroke(1.dp, theme.primaryColor),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text("Retry with Live Playing Track", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CandidateLyricsCard(
    candidate: LyricsCandidate,
    activeDurationSecs: Long,
    theme: VisualThemePreset,
    onSelect: () -> Unit
) {
    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(14.dp),
        color = lerp(Color(0xFF141724), theme.backgroundColor, 0.35f),
        border = BorderStroke(1.dp, if (candidate.isSynced) theme.primaryColor.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.12f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("candidate_lyric_card_${candidate.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = candidate.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${candidate.artist}${if (candidate.album.isNotBlank()) " • ${candidate.album}" else ""}",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Synced vs Plain badge
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (candidate.isSynced) theme.primaryColor.copy(alpha = 0.2f) else Color(0x22FFFFFF))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (candidate.isSynced) "SYNCED" else "PLAIN",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            color = if (candidate.isSynced) theme.primaryColor else Color.LightGray
                        )
                    }

                    // Line count badge (shows whether this is a full song or short snippet)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "${candidate.lineCount} lines",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (candidate.lineCount >= 15) Color(0xFF4AE3B5) else Color(0xFFFFB74D)
                        )
                    }

                    if (candidate.durationSecs > 0) {
                        val min = candidate.durationSecs / 60
                        val sec = candidate.durationSecs % 60
                        Text(
                            text = "%d:%02d".format(min, sec),
                            fontSize = 10.5.sp,
                            color = Color.LightGray.copy(alpha = 0.78f)
                        )

                        if (activeDurationSecs > 0) {
                            val diffSecs = abs(candidate.durationSecs - activeDurationSecs)
                            if (diffSecs <= 6L) {
                                Text(
                                    text = "Exact length",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF4AE3B5)
                                )
                            } else if (diffSecs >= 20L) {
                                Text(
                                    text = "Diff length",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFFFB74D)
                                )
                            }
                        }
                    }
                }
            }

            val applyFg = if (candidate.isSynced) {
                if (0.299f * theme.primaryColor.red + 0.587f * theme.primaryColor.green + 0.114f * theme.primaryColor.blue > 0.52f) Color.Black else Color.White
            } else Color.White
            Button(
                onClick = onSelect,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (candidate.isSynced) theme.primaryColor else Color.White.copy(alpha = 0.2f),
                    contentColor = applyFg
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    text = "Apply",
                    color = applyFg,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    maxLines = 1
                )
            }
        }
    }
}
