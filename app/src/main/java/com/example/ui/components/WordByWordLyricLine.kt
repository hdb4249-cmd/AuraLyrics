package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.TimedLine
import java.util.Locale

/**
 * High-performance, fluidic Word-by-Word Lyric Line with smooth color sweep fill and bold text transitions.
 *
 * Enhancements:
 * 1. Fluidic Bold Sweep: Completely removes box/capsule backgrounds; uses smooth color sweep fill
 *    and bold character-level transition with luminous text brush effect.
 * 2. Clean fallback: If enhanced word timestamps are absent, cleanly displays line sync without any
 *    distracting sub-line badge (in-app notifications are surfaced at the top of the screen).
 * 3. Strict Context & Translation Display: Context (meaning) and translations are only shown when
 *    explicitly enabled by user settings.
 */
@Composable
fun WordByWordLyricLine(
    line: TimedLine,
    displayText: String,
    currentProgressMs: Long,
    isActive: Boolean,
    isWordSyncEnabled: Boolean,
    primaryColor: Color,
    secondaryColor: Color = Color.White,
    fontSize: TextUnit,
    fontWeight: FontWeight = FontWeight.ExtraBold,
    fontFamily: FontFamily,
    textAlign: TextAlign = TextAlign.Start,
    modifier: Modifier = Modifier,
    lineHeight: TextUnit = TextUnit.Unspecified,
    shadow: Shadow? = null,
    isAllCaps: Boolean = false,
    showTranslation: Boolean = false,
    showMeaning: Boolean = false,
    showInlineAnnotations: Boolean = false,
    textBrightnessMultiplier: Float = 1.0f,
    disableGlowShadow: Boolean = false
) {
    val formattedText = remember(displayText, isAllCaps) {
        if (isAllCaps) displayText.uppercase(Locale.getDefault()) else displayText
    }

    val scaleBrightness = { color: Color ->
        com.example.service.SystemAodSyncManager.scaleOledTextBrightness(color, textBrightnessMultiplier)
    }
    val effectiveWhite = remember(textBrightnessMultiplier) { scaleBrightness(Color.White) }
    val effectivePrimary = remember(primaryColor, textBrightnessMultiplier) { scaleBrightness(primaryColor) }
    val effectiveSecondary = remember(secondaryColor, textBrightnessMultiplier) { scaleBrightness(secondaryColor) }
    val allowGlow = !disableGlowShadow && textBrightnessMultiplier >= 0.99f
    val effectiveShadow = if (allowGlow) shadow else null

    val hasEnhancedWordSync = line.words.isNotEmpty()

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = when (textAlign) {
            TextAlign.Center -> Alignment.CenterHorizontally
            TextAlign.End -> Alignment.End
            else -> Alignment.Start
        }
    ) {
        if (!isActive || !isWordSyncEnabled || formattedText.isBlank()) {
            Text(
                text = formattedText,
                color = if (isActive) effectiveWhite else effectiveSecondary.copy(alpha = 0.65f),
                fontSize = fontSize,
                fontWeight = fontWeight,
                fontFamily = fontFamily,
                lineHeight = lineHeight,
                textAlign = textAlign,
                style = TextStyle(shadow = effectiveShadow)
            )
        } else {
            // Fluidic smooth color sweep fill with bold character transition
            val words = remember(line, formattedText, line.durationMs) {
                line.getOrComputeWordsForText(formattedText, line.durationMs)
            }
            val wordClusters = remember(words, isAllCaps) {
                words.map { tw ->
                    val s = if (isAllCaps) tw.word.uppercase(Locale.getDefault()) else tw.word
                    splitGraphemeClusters(s)
                }
            }

            val sungWeight = fontWeight
            val activeCharWeight = if (fontWeight.weight >= FontWeight.ExtraBold.weight) FontWeight.Black else FontWeight.ExtraBold
            val unsungWeight = when {
                fontWeight.weight >= FontWeight.ExtraBold.weight -> FontWeight.Medium
                fontWeight.weight >= FontWeight.SemiBold.weight -> FontWeight.Normal
                else -> FontWeight.Light
            }

            val annotatedString = remember(
                words,
                wordClusters,
                currentProgressMs,
                effectivePrimary,
                effectiveWhite,
                allowGlow,
                isAllCaps,
                fontWeight
            ) {
                buildAnnotatedString {
                    words.forEachIndexed { index, tw ->
                        val isPast = currentProgressMs >= tw.endMs
                        val isCurrent = currentProgressMs in tw.startMs until tw.endMs
                        val rawWord = tw.word
                        val wordStr = if (isAllCaps) rawWord.uppercase(Locale.getDefault()) else rawWord

                        when {
                            isPast -> {
                                withStyle(
                                    SpanStyle(
                                        color = effectiveWhite,
                                        fontWeight = sungWeight,
                                        shadow = if (allowGlow) Shadow(color = effectivePrimary.copy(alpha = 0.25f), blurRadius = 2f) else null
                                    )
                                ) {
                                    append(wordStr)
                                }
                            }
                            isCurrent -> {
                                val duration = (tw.endMs - tw.startMs).coerceAtLeast(1)
                                val fraction = ((currentProgressMs - tw.startMs).toFloat() / duration.toFloat()).coerceIn(0f, 1f)

                                val clusters = wordClusters[index]
                                if (clusters.size > 1) {
                                    val sungCount = (fraction * clusters.size).toInt().coerceIn(0, clusters.size)
                                    if (sungCount > 0) {
                                        // Sung graphemes in active word transition to bright white with primary aura
                                        withStyle(
                                            SpanStyle(
                                                color = effectiveWhite,
                                                fontWeight = activeCharWeight,
                                                shadow = if (allowGlow) Shadow(color = effectivePrimary.copy(alpha = 0.85f), blurRadius = 8f) else null
                                            )
                                        ) {
                                            for (ci in 0 until sungCount) {
                                                append(clusters[ci])
                                            }
                                        }
                                    }
                                    if (sungCount < clusters.size) {
                                        // Active sweeping grapheme cluster
                                        withStyle(
                                            SpanStyle(
                                                color = effectivePrimary,
                                                fontWeight = activeCharWeight,
                                                shadow = if (allowGlow) Shadow(color = effectivePrimary, blurRadius = 10f) else null
                                            )
                                        ) {
                                            append(clusters[sungCount])
                                        }
                                        if (sungCount + 1 < clusters.size) {
                                            // Remaining graphemes in active word
                                            withStyle(
                                                SpanStyle(
                                                    color = effectivePrimary.copy(alpha = 0.70f),
                                                    fontWeight = sungWeight,
                                                    shadow = if (allowGlow) Shadow(color = effectivePrimary.copy(alpha = 0.40f), blurRadius = 4f) else null
                                                )
                                            ) {
                                                for (ci in sungCount + 1 until clusters.size) {
                                                    append(clusters[ci])
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    withStyle(
                                        SpanStyle(
                                            color = effectivePrimary,
                                            fontWeight = activeCharWeight,
                                            shadow = if (allowGlow) Shadow(color = effectivePrimary, blurRadius = 8f) else null
                                        )
                                    ) {
                                        append(wordStr)
                                    }
                                }
                            }
                            else -> {
                                withStyle(
                                    SpanStyle(
                                        color = effectiveWhite.copy(alpha = 0.35f),
                                        fontWeight = unsungWeight
                                    )
                                ) {
                                    append(wordStr)
                                }
                            }
                        }

                        if (index < words.lastIndex) {
                            append(" ")
                        }
                    }
                }
            }

            Text(
                text = annotatedString,
                fontSize = fontSize,
                fontFamily = fontFamily,
                textAlign = textAlign,
                lineHeight = lineHeight
            )
        }

        // Inline Merged Meaning & Translation (strictly when enabled by user)
        val shouldShowTrans = showInlineAnnotations && showTranslation && line.translation.isNotBlank()
        val shouldShowMeaning = showInlineAnnotations && showMeaning && line.meaning.isNotBlank()
        if (shouldShowTrans || shouldShowMeaning) {
            Spacer(modifier = Modifier.height(3.dp))
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.25f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                if (shouldShowTrans) {
                    val formattedTranslation = if (isAllCaps) line.translation.uppercase(Locale.getDefault()) else line.translation
                    Text(
                        text = formattedTranslation,
                        fontSize = (fontSize.value * 0.72f).coerceIn(10f, 16f).sp,
                        fontWeight = FontWeight.Normal,
                        fontStyle = FontStyle.Italic,
                        fontFamily = fontFamily,
                        color = effectiveWhite.copy(alpha = 0.80f),
                        textAlign = textAlign
                    )
                }
                if (shouldShowMeaning) {
                    val formattedMeaning = if (isAllCaps) line.meaning.uppercase(Locale.getDefault()) else line.meaning
                    Text(
                        text = formattedMeaning,
                        fontSize = (fontSize.value * 0.65f).coerceIn(9f, 14f).sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = fontFamily,
                        color = effectivePrimary.copy(alpha = 0.90f),
                        textAlign = textAlign,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }
    }
}

internal fun splitGraphemeClusters(text: String): List<String> {
    if (text.isEmpty()) return emptyList()
    if (text.length == 1) return listOf(text)
    val iterator = java.text.BreakIterator.getCharacterInstance()
    iterator.setText(text)
    val result = ArrayList<String>(text.length)
    var start = iterator.first()
    var end = iterator.next()
    while (end != java.text.BreakIterator.DONE) {
        result.add(text.substring(start, end))
        start = end
        end = iterator.next()
    }
    return result
}

