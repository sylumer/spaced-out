// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max

/** Turns a roughly straight stroke into a straight line, as NOTE's Smart Straight Line does. */
object StraightLine {
    private const val MIN_MM = 8f
    private const val MAX_BEND = 0.08f // furthest point from the line, as a share of its length...
    private const val MAX_BEND_MM = 1.2f // ...but short lines may wobble at least this much
    private const val MAX_WANDER = 1.25f // path length against the straight distance: rejects scribbles
    private const val SNAP_DEGREES = 3f

    /** True if [pts] (x, y, pressure triples) was probably meant as a straight line. [scale] turns its units into screen pixels. */
    fun isRough(pts: List<Float>, scale: Float): Boolean {
        val n = pts.size / 3
        if (n < 2) return false
        val ax = pts[0]; val ay = pts[1]; val bx = pts[n * 3 - 3]; val by = pts[n * 3 - 2]
        val length = hypot(bx - ax, by - ay)
        if (length * scale < Units.mm(MIN_MM)) return false
        val bend = max(length * MAX_BEND, Units.mm(MAX_BEND_MM) / scale)
        var path = 0f
        for (i in 1 until n) {
            val x = pts[i * 3]; val y = pts[i * 3 + 1]
            if (Geometry.distanceToSegment(x, y, ax, ay, bx, by) > bend) return false
            path += hypot(x - pts[i * 3 - 3], y - pts[i * 3 - 2])
        }
        return path <= length * MAX_WANDER
    }

    /** (x, y), moved level with or directly above or below (ax, ay) if the line between them is within 3 degrees of that. */
    fun snap(ax: Float, ay: Float, x: Float, y: Float): Pair<Float, Float> {
        val off = Math.toDegrees(atan2(abs(y - ay), abs(x - ax)).toDouble()) // 0 is level, 90 upright
        return when {
            off <= SNAP_DEGREES -> x to ay
            off >= 90 - SNAP_DEGREES -> ax to y
            else -> x to y
        }
    }

    /** Evenly spaced points from (ax, ay) to (bx, by): close enough to taper a fountain pen and to rub out part of the line. */
    fun points(ax: Float, ay: Float, bx: Float, by: Float, pressure: Float): FloatArray {
        val n = max(1, ceil(hypot(bx - ax, by - ay) / Units.mm(0.5f)).toInt()).coerceAtMost(4000)
        return FloatArray((n + 1) * 3) { i ->
            val t = (i / 3) / n.toFloat()
            when (i % 3) { 0 -> ax + (bx - ax) * t; 1 -> ay + (by - ay) * t; else -> pressure }
        }
    }
}
