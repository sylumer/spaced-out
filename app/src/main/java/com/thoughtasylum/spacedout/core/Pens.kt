// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.core

/** How each pen turns pressure into drawn width. Pressure is clamped to 0..1 first. */
object Pens {
    /**
     * Drawn width at one point, before tapering.
     * FINELINER, MARKER, HIGHLIGHTER: w.
     * BALLPOINT: w * (0.8 + 0.4p).
     * FOUNTAIN: w * (0.3 + 1.4p).
     */
    fun width(style: Style, pressure: Float): Float {
        val p = if (pressure < 0f) 0f else if (pressure > 1f) 1f else pressure
        return when (style.pen) {
            PenType.BALLPOINT -> style.width * (0.8f + 0.4f * p)
            PenType.FOUNTAIN -> style.width * (0.3f + 1.4f * p)
            else -> style.width
        }
    }

    /** Largest width [width] can return for [style] (pressure 1). Used for bounds. */
    fun maxWidth(style: Style): Float = width(style, 1f)

    /**
     * Width at every point of [stroke]. FOUNTAIN only: points within 3 * nominal width (measured along
     * the path) of either end are scaled linearly from 0.25 at the end to 1.0, so a stroke shorter
     * than that is tapered from both ends, using whichever factor is smaller. Other pens: [width] per point.
     */
    fun widths(stroke: Stroke): FloatArray {
        val n = stroke.size
        val out = FloatArray(n)
        val style = stroke.style
        for (i in 0 until n) out[i] = width(style, stroke.p(i))
        val taper = 3f * style.width
        if (style.pen != PenType.FOUNTAIN || n == 0 || taper <= 0f) return out
        // cumulative path length per point
        val d = FloatArray(n)
        for (i in 1 until n) {
            val dx = stroke.x(i) - stroke.x(i - 1)
            val dy = stroke.y(i) - stroke.y(i - 1)
            d[i] = d[i - 1] + Math.sqrt((dx * dx + dy * dy).toDouble()).toFloat()
        }
        val total = d[n - 1]
        for (i in 0 until n) {
            val m = minOf(d[i], total - d[i])
            if (m < taper) out[i] *= 0.25f + 0.75f * (m / taper)
        }
        return out
    }
}
