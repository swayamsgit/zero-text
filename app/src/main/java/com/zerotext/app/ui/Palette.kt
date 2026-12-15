package com.zerotext.app.ui

import androidx.compose.ui.graphics.Color

/**
 * One palette for everything that draws. With no text on screen, colour and stroke weight are
 * the entire vocabulary.
 *
 * The patch is the only saturated colour on the display, which is what makes it automatically the
 * loudest thing in view. Everything else is ink.
 */
object Palette {
    /** Marks, rules, brackets, connectors: ink on top of the photograph. */
    val INK = Color(0xFF14181B)

    /** The one saturated colour: the patch, and nothing else. */
    val PATCH = Color(0xFFFF5A1F)

    /** Quiet marks, used when something is present but not the thing being pointed at. */
    val QUIET = Color(0x9914181B)

    /** Paper: the same marks on a light editor theme. Chosen from the frame's luminance. */
    val PAPER = Color(0xFFF2F5F7)

    const val STROKE_DP = 2.5f
    const val QUIET_STROKE_DP = 1.25f
    const val RULE_DP = 2f

    const val INK_HEX = "#14181B"
    const val PAPER_HEX = "#F2F5F7"
    const val QUIET_HEX = "#9914181B"
    const val PATCH_HEX = "#FF5A1F"
}
