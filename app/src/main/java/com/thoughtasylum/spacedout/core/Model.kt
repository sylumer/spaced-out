// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.core

// Pure Kotlin: no android.* imports anywhere in core/, so it runs in plain JVM unit tests.

/** Axis-aligned box in world units. An empty box has minX > maxX. */
data class Box(val minX: Float, val minY: Float, val maxX: Float, val maxY: Float) {
    val isEmpty: Boolean get() = minX > maxX || minY > maxY
    val width: Float get() = if (isEmpty) 0f else maxX - minX
    val height: Float get() = if (isEmpty) 0f else maxY - minY
    val centerX: Float get() = (minX + maxX) / 2
    val centerY: Float get() = (minY + maxY) / 2

    fun union(o: Box): Box = when {
        o.isEmpty -> this
        isEmpty -> o
        else -> Box(minOf(minX, o.minX), minOf(minY, o.minY), maxOf(maxX, o.maxX), maxOf(maxY, o.maxY))
    }
    fun union(x: Float, y: Float): Box =
        if (isEmpty) Box(x, y, x, y) else Box(minOf(minX, x), minOf(minY, y), maxOf(maxX, x), maxOf(maxY, y))
    /** True when the boxes overlap or touch. Empty boxes never intersect. */
    fun intersects(o: Box): Boolean =
        !isEmpty && !o.isEmpty && minX <= o.maxX && o.minX <= maxX && minY <= o.maxY && o.minY <= maxY
    fun contains(x: Float, y: Float): Boolean = !isEmpty && x >= minX && x <= maxX && y >= minY && y <= maxY
    /** Grows each side by [d]; empty stays empty. */
    fun inflate(d: Float): Box = if (isEmpty) this else Box(minX - d, minY - d, maxX + d, maxY + d)

    companion object {
        val EMPTY = Box(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY)
    }
}

enum class PenType(val id: Int) {
    FINELINER(0), BALLPOINT(1), FOUNTAIN(2), MARKER(3), HIGHLIGHTER(4);
    companion object { fun of(id: Int) = entries.first { it.id == id } }
}

/** Supernote's four ink levels, as 8-bit grey values. */
object Ink {
    const val BLACK = 0x00
    const val DARK_GREY = 0x9D
    const val LIGHT_GREY = 0xC9
    const val WHITE = 0xFE
}

/** [width] is the nominal width in world units; [gray] is 0 (black) .. 255. */
data class Style(val pen: PenType, val width: Float, val gray: Int)

/**
 * A committed stroke. [points] holds x, y, pressure triples in world units (pressure 0..1).
 * Strokes are immutable; edits produce new strokes with new ids.
 */
class Stroke(val id: Long, val style: Style, val points: FloatArray, val image: ByteArray? = null) {
    /** An image is 4 points (corners TL, TR, BR, BL) plus encoded greyscale PNG bytes, shared between copies. */
    val isImage: Boolean get() = image != null
    val size: Int get() = points.size / 3
    fun x(i: Int) = points[i * 3]
    fun y(i: Int) = points[i * 3 + 1]
    fun p(i: Int) = points[i * 3 + 2]

    /** Bounds of the points inflated by half the widest drawn width (see [Pens.maxWidth]). Cached. */
    val bounds: Box by lazy {
        if (size == 0) {
            Box.EMPTY
        } else {
            var x0 = Float.POSITIVE_INFINITY; var y0 = Float.POSITIVE_INFINITY
            var x1 = Float.NEGATIVE_INFINITY; var y1 = Float.NEGATIVE_INFINITY
            for (i in 0 until size) {
                val px = x(i); val py = y(i)
                if (px < x0) x0 = px
                if (px > x1) x1 = px
                if (py < y0) y0 = py
                if (py > y1) y1 = py
            }
            Box(x0, y0, x1, y1).inflate(Pens.maxWidth(style) / 2)
        }
    }

    /** New stroke with id [newId], every point offset by (dx, dy). */
    fun moved(newId: Long, dx: Float, dy: Float): Stroke {
        val out = points.copyOf()
        for (i in 0 until size) { out[i * 3] += dx; out[i * 3 + 1] += dy }
        return Stroke(newId, style, out, image)
    }
    /** New stroke with id [newId], scaled by [s] about (cx, cy); width scales too. */
    fun scaled(newId: Long, cx: Float, cy: Float, s: Float): Stroke {
        val out = points.copyOf()
        for (i in 0 until size) {
            out[i * 3] = cx + (out[i * 3] - cx) * s
            out[i * 3 + 1] = cy + (out[i * 3 + 1] - cy) * s
        }
        return Stroke(newId, style.copy(width = style.width * s), out, image)
    }
}
