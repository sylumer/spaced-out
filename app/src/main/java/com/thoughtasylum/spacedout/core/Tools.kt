// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.core

enum class Tool { PEN, ERASER, LASSO, SHAPE }

/** PARTIAL removes only the touched part of a stroke; STROKE removes whole strokes it touches. */
enum class EraserMode { PARTIAL, STROKE }

/** Pen sizes are chosen in millimetres like NOTE; the canvas works in world units (1 unit = 1 px at 300 ppi). */
object Units {
    const val PX_PER_MM = 300f / 25.4f
    fun mm(mm: Float) = mm * PX_PER_MM
    fun toMm(units: Float) = units / PX_PER_MM
}

object Presets {
    /** Pen size presets in mm, as in NOTE's pen popup. Fine adjust steps by [PEN_STEP_MM]. */
    val PEN_MM = floatArrayOf(0.1f, 0.3f, 0.6f, 1.0f)
    const val PEN_STEP_MM = 0.1f
    const val PEN_MIN_MM = 0.1f
    const val PEN_MAX_MM = 5.0f
    /** Eraser radius presets in mm (four rows in the eraser popup). */
    val ERASER_MM = floatArrayOf(1f, 2.5f, 5f, 10f)
    val GRAYS = intArrayOf(Ink.WHITE, Ink.LIGHT_GREY, Ink.DARK_GREY, Ink.BLACK)

    /** Three quick pen slots, like NOTE's toolbar. */
    fun defaultSlots() = listOf(
        Style(PenType.FINELINER, Units.mm(0.3f), Ink.BLACK),
        Style(PenType.FOUNTAIN, Units.mm(0.6f), Ink.BLACK),
        Style(PenType.HIGHLIGHTER, Units.mm(3.0f), Ink.LIGHT_GREY),
    )
}
