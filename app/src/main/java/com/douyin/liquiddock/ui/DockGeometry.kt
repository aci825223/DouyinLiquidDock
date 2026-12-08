package com.douyin.liquiddock.ui
private const val K_DOCK_BODY = 4.5800f      // W_base / H_base (plump 393/412dp native calibration)
private const val K_DOCK_FAB = 1.0000f       // D_fab / H_base
private const val K_DOCK_GAP = 0.1860f       // gap / H_base
private const val K_DOCK_TOTAL = K_DOCK_BODY + K_DOCK_FAB + K_DOCK_GAP // 5.7660f
private const val K_STRIP_FILL = 0.9000f     // W_total / W_screen (~64.2dp @ 411.4dp, ~65.9dp @ 430dp)
private const val K_INSET_H = 0.2150f        // listInsetH / H_base (slotWidth = 1.0375 * H_base)
private const val K_PILL_H = 0.8560f         // H_pill / H_base (concentric margin 0.0720 * H_base)
private const val K_PILL_INSET_Y = (1f - K_PILL_H) * 0.5f // 0.0720f
private const val K_LENS_H = 1.1940f         // H_lens / H_base (223.5 / 187.2)
private const val K_SLOT_4 = (K_DOCK_BODY - 2f * K_INSET_H) / 4f       // 1.0375f
private const val K_REST_WIDTH_RATIO = (2f * (K_INSET_H + K_SLOT_4 * 0.5f - K_PILL_INSET_Y)) / K_SLOT_4 // 1.27566f -> W_pill / H_pill == 1.5461, pillInsetX == pillInsetY
private const val K_PRESSED_WIDTH_RATIO = (1.4150f * K_LENS_H) / K_SLOT_4 // 1.62844f -> W_lens / H_lens == 1.4150

/** Single-scale responsive geometry driven by H_base(stripWidth), locking plump aspect ratios across widths. */
internal data class DockGeometry(
    val stripWidth: Float,
    val bodyWidth: Float,
    val height: Float = 64f,
    val fabSize: Float = height,
    val listInsetH: Float = height * K_INSET_H,
    val pillHeight: Float = height * K_PILL_H,
    val actionGap: Float = height * K_DOCK_GAP,
    val hasAction: Boolean = true,
) {
    val baseExpansionX: Float get() = 0.045f
    val baseExpansionY: Float get() = 0.045f
    val pressedPillHeight: Float get() = height * K_LENS_H
    val restWidthRatio: Float get() = K_REST_WIDTH_RATIO
    val pressedWidthRatio: Float get() = K_PRESSED_WIDTH_RATIO
    val maxPanelShift: Float get() = height * 0.055f
    val maxVelocityStretch: Float get() {
        val totalWidth = if (hasAction) bodyWidth + actionGap + fabSize else bodyWidth
        val sideRoom = (stripWidth - totalWidth) / 2
        val endExpansionShift = slotWidth(4) * (1.5f * baseExpansionX)
        val safeWidth = slotWidth(4) + (sideRoom + listInsetH - maxPanelShift - endExpansionShift - 0.5f) * 2
        return (safeWidth / (slotWidth(4) * pressedWidthRatio) - 1f).coerceIn(0f, 0.157f)
    }
    val opticalInset: Float get() = (height * 0.145f + 9.0f).coerceAtLeast(18f)
    val layoutHeight: Float get() = height + opticalInset * 2
    val maxPillHeight: Float get() = pressedPillHeight * 1.04f
    fun maxPillWidth(tabCount: Int): Float = slotWidth(tabCount) * pressedWidthRatio * (1f + maxVelocityStretch)
    fun horizontalOverhang(tabCount: Int): Float = ((maxPillWidth(tabCount) - slotWidth(tabCount)) / 2 - listInsetH).coerceAtLeast(0f)
    val pillInsetY: Float get() = (height - pillHeight) / 2
    fun slotWidth(tabCount: Int): Float = (bodyWidth - listInsetH * 2) / tabCount
}

internal fun dockGeometry(stripWidth: Float, hasAction: Boolean = true): DockGeometry {
    // Keep the calibrated 308..422dp scale on standard phones; scale down cleanly on narrower panes
    // (e.g., split-screen or cover screens) so the dock never overflows its container.
    val effectiveStrip = stripWidth.coerceIn(160f, 422f)
    val h = effectiveStrip * (K_STRIP_FILL / K_DOCK_TOTAL)
    return DockGeometry(
        stripWidth = stripWidth,
        bodyWidth = h * K_DOCK_BODY,
        height = h,
        fabSize = h * K_DOCK_FAB,
        listInsetH = h * K_INSET_H,
        pillHeight = h * K_PILL_H,
        actionGap = h * K_DOCK_GAP,
        hasAction = hasAction,
    )
}

internal val DockBottomGap = 12f
internal fun dockOccupiedHeight(stripWidth: Float): Float = dockGeometry(stripWidth).layoutHeight + DockBottomGap
internal fun dockClear(stripWidth: Float): Float = dockOccupiedHeight(stripWidth) + 30f
