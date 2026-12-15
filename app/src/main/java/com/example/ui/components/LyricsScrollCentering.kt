package com.example.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Computes the symmetric vertical content padding for a scrolling lyrics LazyColumn
 * so that even the first line (index 0) and the very last line can be scrolled into
 * the vertical center of the container without pinning to the top or bottom edge.
 */
fun computeLyricsCenterContentPaddingDp(containerHeightDp: Dp): Dp {
    return (containerHeightDp / 2f).coerceAtLeast(20.dp)
}

/**
 * Computes the negative `scrollOffset` argument for `LazyListState.animateScrollToItem`
 * and `scrollToItem`, accounting for `beforeContentPaddingPx`.
 *
 * In Jetpack Compose LazyList, `scrollOffset = 0` aligns an item's top edge with
 * `beforeContentPaddingPx`. Subtracting `beforeContentPaddingPx` from the target center
 * coordinate ensures items sit dead-center inside `[0..viewportHeightPx]` instead of
 * being pushed downward by `beforeContentPaddingPx`.
 */
fun computeCenterScrollOffsetPx(
    viewportHeightPx: Int,
    beforeContentPaddingPx: Int,
    itemSizePx: Int
): Int {
    if (viewportHeightPx <= 0) return 0
    val desiredTopFromViewportStart = (viewportHeightPx / 2) - (itemSizePx / 2)
    val desiredOffsetFromContentStart = desiredTopFromViewportStart - beforeContentPaddingPx
    return -desiredOffsetFromContentStart
}

/**
 * Resolves which background/visualizer effect should render on AOD based on user opt-in,
 * the AOD effect selection, and the in-app effect selection.
 */
fun resolveEffectiveAodEffect(
    aodEffectsEnabled: Boolean,
    aodBackgroundEffect: String,
    inAppEffect: String
): String {
    if (!aodEffectsEnabled) return "None"
    val cleanAod = aodBackgroundEffect.trim()
    if (cleanAod.equals("None", ignoreCase = true) ||
        cleanAod.equals("Off", ignoreCase = true) ||
        cleanAod.equals("OLED Black", ignoreCase = true) ||
        cleanAod.equals("Pure OLED Black", ignoreCase = true)
    ) {
        return "None"
    }
    if (cleanAod.equals("Sync with In-App", ignoreCase = true)) {
        return inAppEffect.ifBlank { "None" }
    }
    return cleanAod
}
