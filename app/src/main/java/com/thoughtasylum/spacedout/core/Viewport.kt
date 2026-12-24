// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.core

/**
 * Maps world to screen: screen = (world - offset) * scale. Immutable.
 * (offsetX, offsetY) is the world point at the screen's top-left corner.
 */
data class Viewport(val offsetX: Float = 0f, val offsetY: Float = 0f, val scale: Float = 1f) {
    fun toScreenX(wx: Float): Float = (wx - offsetX) * scale
    fun toScreenY(wy: Float): Float = (wy - offsetY) * scale
    fun toWorldX(sx: Float): Float = sx / scale + offsetX
    fun toWorldY(sy: Float): Float = sy / scale + offsetY

    /** World box visible on a screen of [w] x [h] pixels. */
    fun visible(w: Int, h: Int): Box = Box(offsetX, offsetY, offsetX + w / scale, offsetY + h / scale)

    /** Moves content by (dx, dy) screen pixels (finger drag right => content moves right). */
    fun panBy(dx: Float, dy: Float): Viewport = copy(offsetX = offsetX - dx / scale, offsetY = offsetY - dy / scale)

    /**
     * Multiplies scale by [factor], clamped to [MIN_SCALE]..[MAX_SCALE], keeping the world point
     * under screen point (sx, sy) fixed.
     */
    fun zoomAbout(sx: Float, sy: Float, factor: Float): Viewport = zoomTo(sx, sy, scale * factor)

    /** Same as [zoomAbout] but sets an absolute scale (clamped), anchored at (sx, sy). */
    fun zoomTo(sx: Float, sy: Float, newScale: Float): Viewport {
        val ns = newScale.coerceIn(MIN_SCALE, MAX_SCALE)
        return Viewport(toWorldX(sx) - sx / ns, toWorldY(sy) - sy / ns, ns)
    }

    companion object {
        const val MIN_SCALE = 0.05f
        const val MAX_SCALE = 8f

        /**
         * Viewport showing all of [box] centred on a [w] x [h] screen with [margin] pixels free on
         * every side, scale clamped. Empty box => Viewport() (origin, scale 1).
         * A degenerate box (zero width/height) uses scale 1 if that fits, centred on the box.
         */
        fun fit(box: Box, w: Int, h: Int, margin: Float): Viewport {
            if (box.isEmpty) return Viewport()
            val availW = w - 2 * margin
            val availH = h - 2 * margin
            // a zero-extent axis asks for scale 1 at most, so a point or line is not blown up
            val sx = if (box.width > 0f) availW / box.width else 1f
            val sy = if (box.height > 0f) availH / box.height else 1f
            val s = minOf(sx, sy).coerceIn(MIN_SCALE, MAX_SCALE)
            return Viewport(box.centerX - w / 2f / s, box.centerY - h / 2f / s, s)
        }
    }
}
