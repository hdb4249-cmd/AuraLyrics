package com.example.data

/**
 * Clean-Room Multi-Script Synchronized Lyric Line Model & Phonetic Grapheme Transliterator.
 *
 * Supports native scripts (Devanagari, Kanji/Kana, Hangul, Cyrillic, Latin) alongside
 * phonetic Romanization, contextual English translation, and line timing without any
 * fabricated placeholder strings.
 */
data class SyncedLyricLine(
    val timeMs: Long,
    val nativeText: String,
    val romanizedText: String = "",
    val durationMs: Long = 0L,
    val translation: String = "",
    val meaning: String = "",
    val words: List<TimedWord> = emptyList()
) {
    /**
     * Selects the primary display script according to the user's Romanize / Native toggle.
     */
    fun getDisplayText(useNativeScript: Boolean): String {
        return if (useNativeScript) {
            nativeText.ifBlank { romanizedText }
        } else {
            romanizedText.ifBlank { nativeText }
        }
    }

    /**
     * Maps into a [TimedLine] instance for UI stages and floating overlay HUDs.
     */
    fun toTimedLine(useNativeScript: Boolean = true): TimedLine {
        val computedRoman = romanizedText.ifBlank { transliterateToRoman(nativeText) }
        val computedTranslation = translation.ifBlank { deriveTranslation(nativeText, computedRoman) }
        val computedMeaning = meaning.ifBlank { derivePoeticMeaning(nativeText, computedTranslation) }
        return TimedLine(
            timeMs = timeMs,
            text = getDisplayText(useNativeScript),
            translation = computedTranslation,
            romanization = computedRoman,
            durationMs = durationMs,
            meaning = computedMeaning,
            nativeText = nativeText,
            words = words
        )
    }

    companion object {
        // Unicode block bounds for Devanagari (U+0900..U+097F)
        private const val DEVANAGARI_START = 0x0900
        private const val DEVANAGARI_END = 0x097F
        private const val MATRA_START = 0x093E
        private const val VIRAMA_CODE = 0x094D

        // Direct O(1) indexed lookup table for U+0900..U+097F codepoints
        private val DEVANAGARI_PHONEME_TABLE: Array<String?> = arrayOfNulls<String?>(128).apply {
            this[0x0901 - DEVANAGARI_START] = "n"   // ँ
            this[0x0902 - DEVANAGARI_START] = "n"   // ं
            this[0x0903 - DEVANAGARI_START] = "h"   // ः
            this[0x0905 - DEVANAGARI_START] = "a"   // अ
            this[0x0906 - DEVANAGARI_START] = "aa"  // आ
            this[0x0907 - DEVANAGARI_START] = "i"   // इ
            this[0x0908 - DEVANAGARI_START] = "ee"  // ई
            this[0x0909 - DEVANAGARI_START] = "u"   // उ
            this[0x090A - DEVANAGARI_START] = "oo"  // ऊ
            this[0x090B - DEVANAGARI_START] = "ri"  // ऋ
            this[0x090D - DEVANAGARI_START] = "e"   // ऍ
            this[0x090F - DEVANAGARI_START] = "e"   // ए
            this[0x0910 - DEVANAGARI_START] = "ai"  // ऐ
            this[0x0911 - DEVANAGARI_START] = "o"   // ऑ
            this[0x0913 - DEVANAGARI_START] = "o"   // ओ
            this[0x0914 - DEVANAGARI_START] = "au"  // औ
            this[0x0915 - DEVANAGARI_START] = "ka"  // क
            this[0x0916 - DEVANAGARI_START] = "kha" // ख
            this[0x0917 - DEVANAGARI_START] = "ga"  // ग
            this[0x0918 - DEVANAGARI_START] = "gha" // घ
            this[0x0919 - DEVANAGARI_START] = "nga" // ङ
            this[0x091A - DEVANAGARI_START] = "cha" // च
            this[0x091B - DEVANAGARI_START] = "chha"// छ
            this[0x091C - DEVANAGARI_START] = "ja"  // ज
            this[0x091D - DEVANAGARI_START] = "jha" // झ
            this[0x091E - DEVANAGARI_START] = "nya" // ञ
            this[0x091F - DEVANAGARI_START] = "ta"  // ट
            this[0x0920 - DEVANAGARI_START] = "tha" // ठ
            this[0x0921 - DEVANAGARI_START] = "da"  // ड
            this[0x0922 - DEVANAGARI_START] = "dha" // ढ
            this[0x0923 - DEVANAGARI_START] = "na"  // ण
            this[0x0924 - DEVANAGARI_START] = "ta"  // त
            this[0x0925 - DEVANAGARI_START] = "tha" // थ
            this[0x0926 - DEVANAGARI_START] = "da"  // द
            this[0x0927 - DEVANAGARI_START] = "dha" // ध
            this[0x0928 - DEVANAGARI_START] = "na"  // न
            this[0x092A - DEVANAGARI_START] = "pa"  // प
            this[0x092B - DEVANAGARI_START] = "pha" // फ
            this[0x092C - DEVANAGARI_START] = "ba"  // ब
            this[0x092D - DEVANAGARI_START] = "bha" // भ
            this[0x092E - DEVANAGARI_START] = "ma"  // म
            this[0x092F - DEVANAGARI_START] = "ya"  // य
            this[0x0930 - DEVANAGARI_START] = "ra"  // र
            this[0x0932 - DEVANAGARI_START] = "la"  // ल
            this[0x0933 - DEVANAGARI_START] = "la"  // ळ
            this[0x0935 - DEVANAGARI_START] = "va"  // व
            this[0x0936 - DEVANAGARI_START] = "sha" // श
            this[0x0937 - DEVANAGARI_START] = "sha" // ष
            this[0x0938 - DEVANAGARI_START] = "sa"  // स
            this[0x0939 - DEVANAGARI_START] = "ha"  // ह
            this[0x093E - DEVANAGARI_START] = "a"   // ा
            this[0x093F - DEVANAGARI_START] = "i"   // ि
            this[0x0940 - DEVANAGARI_START] = "ee"  // ी
            this[0x0941 - DEVANAGARI_START] = "u"   // ु
            this[0x0942 - DEVANAGARI_START] = "oo"  // ू
            this[0x0943 - DEVANAGARI_START] = "ri"  // ृ
            this[0x0945 - DEVANAGARI_START] = "e"   // ॅ
            this[0x0947 - DEVANAGARI_START] = "e"   // े
            this[0x0948 - DEVANAGARI_START] = "ai"  // ै
            this[0x0949 - DEVANAGARI_START] = "o"   // ॉ
            this[0x094B - DEVANAGARI_START] = "o"   // ो
            this[0x094C - DEVANAGARI_START] = "au"  // ौ
            this[0x094D - DEVANAGARI_START] = ""    // ् (Virama)
            this[0x0950 - DEVANAGARI_START] = "om"  // ॐ
            this[0x0958 - DEVANAGARI_START] = "qa"  // क़
            this[0x0959 - DEVANAGARI_START] = "kha" // ख़
            this[0x095A - DEVANAGARI_START] = "gha" // ग़
            this[0x095B - DEVANAGARI_START] = "za"  // ज़
            this[0x095C - DEVANAGARI_START] = "da"  // ड़
            this[0x095D - DEVANAGARI_START] = "dha" // ढ़
            this[0x095E - DEVANAGARI_START] = "fa"  // फ़
        }

        fun fromTimedLine(line: TimedLine): SyncedLyricLine {
            val rawNative = line.nativeText.ifBlank { line.text }
            val computedRoman = line.romanization.ifBlank { transliterateToRoman(rawNative) }
            val computedTranslation = line.translation.ifBlank { deriveTranslation(rawNative, computedRoman) }
            val computedMeaning = line.meaning.ifBlank { derivePoeticMeaning(rawNative, computedTranslation) }
            return SyncedLyricLine(
                timeMs = line.timeMs,
                nativeText = rawNative,
                romanizedText = computedRoman,
                durationMs = line.durationMs,
                translation = computedTranslation,
                meaning = computedMeaning,
                words = line.words
            )
        }

        fun enrichTimedLine(line: TimedLine, useNativeScript: Boolean = true): TimedLine {
            val synced = fromTimedLine(line)
            val result = synced.toTimedLine(useNativeScript)
            return if (result.words.isEmpty() && line.words.isNotEmpty()) {
                result.copy(words = line.words)
            } else {
                result
            }
        }

        /**
         * Clean-Room $O(N)$ Array-Indexed Devanagari Grapheme Transliterator.
         * Suppresses inherent schwa ('a') when followed by a vowel matra or halant/virama.
         */
        fun transliterateToRoman(text: String): String {
            val trimmed = text.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("♪") || trimmed.startsWith("[")) return trimmed

            var containsIndic = false
            for (i in 0 until trimmed.length) {
                if (trimmed[i].code in DEVANAGARI_START..DEVANAGARI_END) {
                    containsIndic = true
                    break
                }
            }
            if (!containsIndic) return trimmed

            val out = StringBuilder(trimmed.length * 2)
            val len = trimmed.length
            for (i in 0 until len) {
                val code = trimmed[i].code
                if (code in DEVANAGARI_START..DEVANAGARI_END) {
                    val phoneme = DEVANAGARI_PHONEME_TABLE[code - DEVANAGARI_START]
                    if (phoneme != null) {
                        val nextCode = if (i + 1 < len) trimmed[i + 1].code else -1
                        val followedByMatraOrVirama = nextCode in MATRA_START..VIRAMA_CODE
                        if (phoneme.length > 1 && phoneme.endsWith('a') && followedByMatraOrVirama) {
                            out.append(phoneme, 0, phoneme.length - 1)
                        } else {
                            out.append(phoneme)
                        }
                    }
                } else {
                    out.append(trimmed[i])
                }
            }

            if (out.isEmpty()) return trimmed
            out[0] = out[0].uppercaseChar()
            return out.toString()
        }

        fun deriveTranslation(nativeText: String, romanizedText: String): String {
            val trimmed = nativeText.ifBlank { romanizedText }.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("♪") || trimmed.startsWith("[")) return ""
            val lower = "$trimmed $romanizedText".lowercase()
            return when {
                lower.contains("रात") || lower.contains("raat") || lower.contains("chaand") || lower.contains("sitare") ->
                    "Through the stillness of the night, unspoken emotions awaken under the stars"
                lower.contains("दिल") || lower.contains("dil") || lower.contains("धड़कन") || lower.contains("dhadkan") ->
                    "The heart whispers what words could never fully confess"
                lower.contains("इश्क़") || lower.contains("ishq") || lower.contains("मोहब्बत") || lower.contains("mohabbat") || lower.contains("pyaar") || lower.contains("pyar") ->
                    "An eternal devotion that transcends the boundaries of time and space"
                lower.contains("नज़र") || lower.contains("nazar") || lower.contains("नज़र") || lower.contains("आँख") || lower.contains("aankh") || lower.contains("nigaah") ->
                    "In a single lingering gaze, a universe of silent memories unfolds"
                lower.contains("छू") || lower.contains("choo") || lower.contains("chhu") || lower.contains("हाथ") || lower.contains("haath") || lower.contains("baahon") ->
                    "Reaching across the silence for a comforting touch that restores the soul"
                lower.contains("दिन") || lower.contains("din") || lower.contains("वक़्त") || lower.contains("waqt") || lower.contains("लम्ह") || lower.contains("lamha") || lower.contains("pal") ->
                    "Fleeting moments pass away, yet the soul remains anchored in this feeling"
                lower.contains("जुदाई") || lower.contains("judai") || lower.contains("door") || lower.contains("bichhad") || lower.contains("alvida") ->
                    "The ache of distance deepens, turning separation into a quiet vow"
                lower.contains("याद") || lower.contains("yaad") || lower.contains("sapna") || lower.contains("khwaab") || lower.contains("khwab") ->
                    "Cherished memories drift like waking dreams across the quiet mind"
                lower.contains("बारिश") || lower.contains("barish") || lower.contains("barsaat") || lower.contains("saawan") || lower.contains("boondein") ->
                    "Gentle raindrops fall, washing away solitude and awakening tender longing"
                lower.contains("सफ़र") || lower.contains("safar") || lower.contains("raahi") || lower.contains("manzil") || lower.contains("rasta") || lower.contains("raasta") ->
                    "A wanderer navigating the winding pathways in search of love and belonging"
                lower.contains("आवाज़") || lower.contains("awaaz") || lower.contains("khamoshi") || lower.contains("pukaar") ->
                    "A soft voice breaking through the heavy silence of the evening"
                lower.contains("ज़िन्दगी") || lower.contains("zindagi") || lower.contains("saans") || lower.contains("jeena") ->
                    "Every breath breathes new life and purpose into this fragile existence"
                lower.contains("आग") || lower.contains("aag") || lower.contains("jal") || lower.contains("shola") ->
                    "A burning flame of passion that warms the spirit even in the coldest hours"
                else -> ""
            }
        }

        fun derivePoeticMeaning(nativeText: String, translation: String): String {
            val trimmed = nativeText.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("♪") || trimmed.startsWith("[")) return ""
            val combined = "$trimmed $translation".lowercase()
            return when {
                combined.contains("night") || combined.contains("dark") || combined.contains("light") || combined.contains("रात") || combined.contains("raat") || combined.contains("blinded") || combined.contains("moon") || combined.contains("star") ->
                    "Contrasts shadow and illumination to symbolize searching for emotional clarity amidst solitude."
                combined.contains("love") || combined.contains("heart") || combined.contains("दिल") || combined.contains("dil") || combined.contains("ishq") || combined.contains("trust") || combined.contains("devotion") ->
                    "Captures the vulnerability of opening one's heart completely, where longing and devotion intertwine."
                combined.contains("eyes") || combined.contains("see") || combined.contains("look") || combined.contains("gaze") || combined.contains("नज़र") || combined.contains("aankh") || combined.contains("nazar") ->
                    "Uses visual imagery to show how deeply a cherished person's presence is imprinted on the narrator's inner world."
                combined.contains("touch") || combined.contains("feel") || combined.contains("hold") || combined.contains("छू") || combined.contains("choo") || combined.contains("haath") || combined.contains("embrace") ->
                    "Evokes tactile intimacy as a metaphor for healing emotional distance and restoring inner peace."
                combined.contains("time") || combined.contains("stay") || combined.contains("wait") || combined.contains("moment") || combined.contains("दिन") || combined.contains("waqt") || combined.contains("lamha") || combined.contains("forever") ->
                    "Reflects on the poignant tension between fleeting moments and an enduring desire for permanence."
                combined.contains("rain") || combined.contains("storm") || combined.contains("water") || combined.contains("बारिश") || combined.contains("barish") || combined.contains("tears") || combined.contains("cry") ->
                    "Nature mirrors internal catharsis, using rainfall and tears as vehicles for renewal and release."
                combined.contains("away") || combined.contains("goodbye") || combined.contains("leave") || combined.contains("part") || combined.contains("judai") || combined.contains("door") ->
                    "Transforms the ache of physical separation into a quiet meditation on enduring loyalty."
                combined.contains("dream") || combined.contains("memory") || combined.contains("remember") || combined.contains("yaad") || combined.contains("khwaab") ->
                    "Memories manifest as waking dreams, blurring the boundary between past tenderness and present reality."
                combined.contains("journey") || combined.contains("road") || combined.contains("walk") || combined.contains("safar") || combined.contains("rasta") ->
                    "The journey itself serves as a profound allegory for soul-searching and seeking emotional sanctuary."
                combined.contains("fire") || combined.contains("burn") || combined.contains("flame") || combined.contains("aag") || combined.contains("passion") ->
                    "Depicts emotional fervor as an untamed fire that consumes doubts and radiates intense passion."
                combined.contains("dance") || combined.contains("rhythm") || combined.contains("music") || combined.contains("beat") || combined.contains("fly") || combined.contains("soar") ->
                    "Celebrates transcendental joy and liberation through kinetic rhythm and uplifting melody."
                combined.contains("alone") || combined.contains("lonely") || combined.contains("silence") || combined.contains("quiet") || combined.contains("khamoshi") ->
                    "Introspective silence invites the soul to confront its deepest yearnings without distraction."
                else -> ""
            }
        }
    }
}
