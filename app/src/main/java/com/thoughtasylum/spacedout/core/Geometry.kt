// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.core

object Geometry {
    /** Distance from (px, py) to segment (ax, ay)-(bx, by). Zero-length segment => point distance. */
    fun distanceToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val vx = bx - ax; val vy = by - ay
        val len2 = vx * vx + vy * vy
        var t = if (len2 == 0f) 0f else ((px - ax) * vx + (py - ay) * vy) / len2
        if (t < 0f) t = 0f else if (t > 1f) t = 1f
        val dx = px - (ax + t * vx); val dy = py - (ay + t * vy)
        return Math.sqrt((dx * dx + dy * dy).toDouble()).toFloat()
    }

    /**
     * True if a circle of [radius] at (x, y) touches the stroke's drawn path, i.e. distance to any segment
     * (or the single point of a 1-point stroke) <= radius + that point's width / 2 (use [Pens.maxWidth] / 2).
     * Check [Stroke.bounds] first for speed.
     */
    fun hits(stroke: Stroke, x: Float, y: Float, radius: Float): Boolean {
        val n = stroke.size
        if (n == 0 || !stroke.bounds.inflate(radius).contains(x, y)) return false
        val reach = radius + Pens.maxWidth(stroke.style) / 2
        if (n == 1) return distanceToSegment(x, y, stroke.x(0), stroke.y(0), stroke.x(0), stroke.y(0)) <= reach
        for (i in 0 until n - 1) {
            if (distanceToSegment(x, y, stroke.x(i), stroke.y(i), stroke.x(i + 1), stroke.y(i + 1)) <= reach) return true
        }
        return false
    }

    /**
     * Partial erase. Removes every point within [radius] of (x, y) and splits the stroke where points were
     * removed. Returns the remaining runs as point arrays (x, y, p triples), dropping runs with fewer than
     * 2 points. If nothing is within radius, returns null (stroke untouched).
     */
    fun erase(stroke: Stroke, x: Float, y: Float, radius: Float): List<FloatArray>? {
        val n = stroke.size
        val r2 = radius * radius
        val gone = BooleanArray(n)
        var any = false
        for (i in 0 until n) {
            val dx = stroke.x(i) - x; val dy = stroke.y(i) - y
            if (dx * dx + dy * dy <= r2) { gone[i] = true; any = true }
        }
        if (!any) return null
        val runs = ArrayList<FloatArray>()
        var start = 0
        for (i in 0..n) {
            if (i == n || gone[i]) {
                if (i - start >= 2) runs.add(stroke.points.copyOfRange(start * 3, i * 3))
                start = i + 1
            }
        }
        return runs
    }

    /** Even-odd point-in-polygon. [poly] is x, y pairs; fewer than 3 vertices => false. */
    fun inPolygon(poly: FloatArray, x: Float, y: Float): Boolean {
        val n = poly.size / 2
        if (n < 3) return false
        var inside = false
        var j = n - 1
        for (i in 0 until n) {
            val xi = poly[i * 2]; val yi = poly[i * 2 + 1]
            val xj = poly[j * 2]; val yj = poly[j * 2 + 1]
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }

    /** A stroke is lassoed when more than half its points lie inside [poly]. */
    fun lassoed(stroke: Stroke, poly: FloatArray): Boolean {
        var inside = 0
        for (i in 0 until stroke.size) if (inPolygon(poly, stroke.x(i), stroke.y(i))) inside++
        return inside * 2 > stroke.size
    }
}
