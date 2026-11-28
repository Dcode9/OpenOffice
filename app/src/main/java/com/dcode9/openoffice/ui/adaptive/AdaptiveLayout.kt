package com.dcode9.openoffice.ui.adaptive

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Material 3 Adaptive breakpoint classification covering phones, foldables,
 * landscape mode, tablets, and ChromeOS/DeX freeform windows.
 */
enum class WindowWidthTier {
    COMPACT,  // < 600dp (Portrait Phone)
    MEDIUM,   // 600..839dp (Landscape Phone / Small Foldable)
    EXPANDED  // >= 840dp (Tablet / Unfolded Foldable / Desktop)
}

@Immutable
data class AdaptiveWindowInfo(
    val widthDp: Dp,
    val heightDp: Dp
) {
    val widthTier: WindowWidthTier = when {
        widthDp >= 840.dp -> WindowWidthTier.EXPANDED
        widthDp >= 600.dp -> WindowWidthTier.MEDIUM
        else -> WindowWidthTier.COMPACT
    }

    val isLandscape: Boolean = widthDp > heightDp
    val isCompactHeight: Boolean = heightDp < 480.dp

    /** Use VerticalFloatingToolbar at CenterEnd on landscape, foldables, and tablets */
    val preferVerticalToolbar: Boolean = widthTier != WindowWidthTier.COMPACT || isCompactHeight

    /** Show side-by-side multi-pane layouts on expanded screens */
    val isExpanded: Boolean = widthTier == WindowWidthTier.EXPANDED

    /** Show side-by-side slide + notes on landscape/medium/expanded */
    val canSplitSlideAndNotes: Boolean = widthTier != WindowWidthTier.COMPACT || isLandscape
}
