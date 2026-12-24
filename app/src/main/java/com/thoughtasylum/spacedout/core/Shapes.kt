// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class ShapeCategory(val label: String) { BASIC("Basic"), ARROWS("Arrows"), FLOWCHART("Flowchart") }

enum class ShapeKind(val category: ShapeCategory, val label: String) {
    RECTANGLE(ShapeCategory.BASIC, "Rectangle"), ROUNDED_RECT(ShapeCategory.BASIC, "Rounded"),
    PILL(ShapeCategory.BASIC, "Pill"), ELLIPSE(ShapeCategory.BASIC, "Ellipse"),
    SEMICIRCLE(ShapeCategory.BASIC, "Semicircle"), TRIANGLE(ShapeCategory.BASIC, "Triangle"),
    RIGHT_TRIANGLE(ShapeCategory.BASIC, "Right triangle"), DIAMOND(ShapeCategory.BASIC, "Diamond"),
    PENTAGON(ShapeCategory.BASIC, "Pentagon"), HEXAGON(ShapeCategory.BASIC, "Hexagon"),
    STAR(ShapeCategory.BASIC, "Star"), HEART(ShapeCategory.BASIC, "Heart"),

    LINE(ShapeCategory.ARROWS, "Line"), ARROW(ShapeCategory.ARROWS, "Arrow"),
    DOUBLE_ARROW(ShapeCategory.ARROWS, "Double arrow"), ARROW_RIGHT(ShapeCategory.ARROWS, "Block right"),
    ARROW_LEFT(ShapeCategory.ARROWS, "Block left"), ARROW_UP(ShapeCategory.ARROWS, "Block up"),
    ARROW_DOWN(ShapeCategory.ARROWS, "Block down"), ARROW_LEFT_RIGHT(ShapeCategory.ARROWS, "Left-right"),
    CHEVRON(ShapeCategory.ARROWS, "Chevron"),

    FC_PROCESS(ShapeCategory.FLOWCHART, "Process"), FC_ALTERNATE(ShapeCategory.FLOWCHART, "Alt. process"),
    FC_DECISION(ShapeCategory.FLOWCHART, "Decision"), FC_TERMINATOR(ShapeCategory.FLOWCHART, "Terminator"),
    FC_DATA(ShapeCategory.FLOWCHART, "Data"), FC_DOCUMENT(ShapeCategory.FLOWCHART, "Document"),
    FC_PREDEFINED(ShapeCategory.FLOWCHART, "Predefined"), FC_MANUAL_INPUT(ShapeCategory.FLOWCHART, "Manual input"),
    FC_PREPARATION(ShapeCategory.FLOWCHART, "Preparation"), FC_DATABASE(ShapeCategory.FLOWCHART, "Database"),
    FC_CONNECTOR(ShapeCategory.FLOWCHART, "Connector"), FC_OFFPAGE(ShapeCategory.FLOWCHART, "Off-page"),
    FC_DELAY(ShapeCategory.FLOWCHART, "Delay"), FC_MANUAL_OP(ShapeCategory.FLOWCHART, "Manual op.");

    /** Lines take their two drag points as the line's ends; every other kind takes them as box corners. */
    val isLine: Boolean get() = this == LINE || this == ARROW || this == DOUBLE_ARROW
}

private val STEP = Units.mm(2f)
private const val HALF_PI = (PI / 2).toFloat()
private const val TWO_PI = (PI * 2).toFloat()

/** Builds one polyline of x, y, pressure triples (pressure 1). */
private class Pts {
    val v = ArrayList<Float>()
    fun to(x: Float, y: Float) = apply { v.add(x); v.add(y); v.add(1f) }
    fun xy(vararg c: Float) = apply { for (i in c.indices step 2) to(c[i], c[i + 1]) }
    /** Elliptical arc from angle [a0] to [a1], about every 2 mm of arc and at least 12 segments per full turn. */
    fun arc(cx: Float, cy: Float, rx: Float, ry: Float, a0: Float, a1: Float) = apply {
        val da = abs(a1 - a0)
        val n = max(1, max(ceil(da * max(rx, ry) / STEP).toInt(), ceil(12 * da / TWO_PI).toInt()))
        for (i in 0..n) { val a = a0 + (a1 - a0) * i / n; to(cx + rx * cos(a), cy + ry * sin(a)) }
    }
    /** Ends exactly on the first point (snapping a last point that is already there). */
    fun close() = apply {
        val n = v.size
        if (n >= 6 && hypot(v[n - 3] - v[0], v[n - 2] - v[1]) < 1e-2f) { v[n - 3] = v[0]; v[n - 2] = v[1] } else to(v[0], v[1])
    }
    fun out() = v.toFloatArray()
}

private fun pts(f: Pts.() -> Unit) = Pts().apply(f).out()
private fun polygon(vararg c: Float) = pts { xy(*c); close() }

private fun roundRect(l: Float, t: Float, r: Float, b: Float, rad: Float) = pts {
    to(l + rad, t); to(r - rad, t); arc(r - rad, t + rad, rad, rad, -HALF_PI, 0f)
    to(r, b - rad); arc(r - rad, b - rad, rad, rad, 0f, HALF_PI)
    to(l + rad, b); arc(l + rad, b - rad, rad, rad, HALF_PI, PI.toFloat())
    to(l, t + rad); arc(l + rad, t + rad, rad, rad, PI.toFloat(), HALF_PI * 3); close()
}

private fun ellipse(l: Float, t: Float, r: Float, b: Float) =
    pts { arc((l + r) / 2, (t + b) / 2, (r - l) / 2, (b - t) / 2, 0f, TWO_PI); close() }

private fun diamond(l: Float, t: Float, r: Float, b: Float) = polygon((l + r) / 2, t, r, (t + b) / 2, (l + r) / 2, b, l, (t + b) / 2)

private fun hexagon(l: Float, t: Float, r: Float, b: Float) =
    (r - l).let { w -> polygon(l + w / 4, t, r - w / 4, t, r, (t + b) / 2, r - w / 4, b, l + w / 4, b, l, (t + b) / 2) }

/** Closed polygon through raw x, y pairs, stretched to fill the box. */
private fun fit(raw: FloatArray, l: Float, t: Float, r: Float, b: Float): FloatArray {
    var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
    for (i in raw.indices step 2) { x0 = min(x0, raw[i]); x1 = max(x1, raw[i]); y0 = min(y0, raw[i + 1]); y1 = max(y1, raw[i + 1]) }
    return pts {
        for (i in raw.indices step 2) to(l + (raw[i] - x0) / (x1 - x0) * (r - l), t + (raw[i + 1] - y0) / (y1 - y0) * (b - t))
        close()
    }
}

/** Points of a regular [n]-gon (or a star when [inner] > 0) with the first vertex at the top. */
private fun spokes(n: Int, inner: Float = 0f) = FloatArray(n * 2 * (if (inner > 0f) 2 else 1)) .also { o ->
    val m = o.size / 2
    for (i in 0 until m) {
        val a = (-90.0 + 360.0 * i / m) * PI / 180
        val k = if (inner > 0f && i % 2 == 1) inner else 1f
        o[i * 2] = k * cos(a).toFloat(); o[i * 2 + 1] = k * sin(a).toFloat()
    }
}

private fun heart(l: Float, t: Float, r: Float, b: Float): FloatArray {
    val n = max(24, ceil(2 * ((r - l) + (b - t)) / STEP).toInt())
    val raw = FloatArray(n * 2)
    for (i in 0 until n) {
        val a = TWO_PI * i / n
        raw[i * 2] = 16 * sin(a).let { it * it * it }
        raw[i * 2 + 1] = -(13 * cos(a) - 5 * cos(2 * a) - 2 * cos(3 * a) - cos(4 * a))
    }
    return fit(raw, l, t, r, b)
}

/** Block arrow along +u (length [len]) and across v (thickness [thick]); [map] places (u, v) on the canvas. */
private fun blockArrow(len: Float, thick: Float, map: (Float, Float) -> Pair<Float, Float>): FloatArray {
    val sh = thick / 4; val mid = thick / 2; val hl = min(len / 2, thick / 2)
    return pts {
        for ((u, v) in listOf(0f to mid - sh, len - hl to mid - sh, len - hl to 0f, len to mid, len - hl to thick, len - hl to mid + sh, 0f to mid + sh))
            map(u, v).let { to(it.first, it.second) }
        close()
    }
}

private fun lineShape(k: ShapeKind, x0: Float, y0: Float, x1: Float, y1: Float): List<FloatArray> {
    val len = hypot(x1 - x0, y1 - y0)
    val ux = if (len > 1e-3f) (x1 - x0) / len else 1f
    val uy = if (len > 1e-3f) (y1 - y0) / len else 0f
    val hs = min(len / 4, Units.mm(6f))
    val c = hs * cos(0.5236f); val s = hs * sin(0.5236f) // 30 degree barbs
    fun head(tx: Float, ty: Float, dx: Float, dy: Float) =
        pts { xy(tx - c * dx + s * dy, ty - c * dy - s * dx, tx, ty, tx - c * dx - s * dy, ty - c * dy + s * dx) }
    val out = arrayListOf(pts { xy(x0, y0, x1, y1) })
    if (k != ShapeKind.LINE) out += head(x1, y1, ux, uy)
    if (k == ShapeKind.DOUBLE_ARROW) out += head(x0, y0, -ux, -uy)
    return out
}

/**
 * The strokes of [kind] as polylines of x, y, pressure (1) triples in world units. For most kinds
 * (x0, y0)-(x1, y1) are opposite corners of the box in either order. For LINE, ARROW and DOUBLE_ARROW they are the
 * ends of the line, and arrow heads (at most 6 mm, a quarter of the length) reach outside the box. Closed outlines
 * end on their first point.
 */
fun outline(kind: ShapeKind, x0: Float, y0: Float, x1: Float, y1: Float): List<FloatArray> {
    if (kind.isLine) return lineShape(kind, x0, y0, x1, y1)
    val l = min(x0, x1); val r = max(x0, x1); val t = min(y0, y1); val b = max(y0, y1)
    val w = r - l; val h = b - t; val cx = (l + r) / 2; val cy = (t + b) / 2
    val one = { f: FloatArray -> listOf(f) }
    return when (kind) {
        ShapeKind.RECTANGLE, ShapeKind.FC_PROCESS -> one(polygon(l, t, r, t, r, b, l, b))
        ShapeKind.ROUNDED_RECT, ShapeKind.FC_ALTERNATE -> one(roundRect(l, t, r, b, min(w, h) * 0.2f))
        ShapeKind.PILL, ShapeKind.FC_TERMINATOR -> one(roundRect(l, t, r, b, min(w, h) / 2))
        ShapeKind.ELLIPSE, ShapeKind.FC_CONNECTOR -> one(ellipse(l, t, r, b))
        ShapeKind.SEMICIRCLE -> one(pts { arc(cx, b, w / 2, h, PI.toFloat(), TWO_PI); close() })
        ShapeKind.TRIANGLE -> one(polygon(cx, t, r, b, l, b))
        ShapeKind.RIGHT_TRIANGLE -> one(polygon(l, t, l, b, r, b))
        ShapeKind.DIAMOND, ShapeKind.FC_DECISION -> one(diamond(l, t, r, b))
        ShapeKind.PENTAGON -> one(fit(spokes(5), l, t, r, b))
        ShapeKind.HEXAGON, ShapeKind.FC_PREPARATION -> one(hexagon(l, t, r, b))
        ShapeKind.STAR -> one(fit(spokes(5, 0.382f), l, t, r, b))
        ShapeKind.HEART -> one(heart(l, t, r, b))
        ShapeKind.ARROW_RIGHT -> one(blockArrow(w, h) { u, v -> l + u to t + v })
        ShapeKind.ARROW_LEFT -> one(blockArrow(w, h) { u, v -> r - u to t + v })
        ShapeKind.ARROW_DOWN -> one(blockArrow(h, w) { u, v -> l + v to t + u })
        ShapeKind.ARROW_UP -> one(blockArrow(h, w) { u, v -> l + v to b - u })
        ShapeKind.ARROW_LEFT_RIGHT -> {
            val hl = min(w * 0.3f, h / 2); val sh = h / 4
            one(polygon(l, cy, l + hl, t, l + hl, cy - sh, r - hl, cy - sh, r - hl, t, r, cy, r - hl, b, r - hl, cy + sh, l + hl, cy + sh, l + hl, b))
        }
        ShapeKind.CHEVRON -> one(polygon(l, t, r - w * 0.3f, t, r, cy, r - w * 0.3f, b, l, b, l + w * 0.3f, cy))
        ShapeKind.FC_DATA -> one(polygon(l + w * 0.2f, t, r, t, r - w * 0.2f, b, l, b))
        ShapeKind.FC_DOCUMENT -> one(pts {
            val base = b - h * 0.1f; val amp = h * 0.1f
            xy(l, t, r, t)
            val n = max(12, ceil(w / STEP).toInt())
            for (i in 0..n) { val u = 1f - i.toFloat() / n; to(l + w * u, base + amp * sin(TWO_PI * u)) }
            close()
        })
        ShapeKind.FC_PREDEFINED -> listOf(polygon(l, t, r, t, r, b, l, b),
            pts { xy(l + w * 0.12f, t, l + w * 0.12f, b) }, pts { xy(r - w * 0.12f, t, r - w * 0.12f, b) })
        ShapeKind.FC_MANUAL_INPUT -> one(polygon(l, t + h * 0.2f, r, t, r, b, l, b))
        ShapeKind.FC_DATABASE -> {
            val ry = min(h * 0.15f, w / 2)
            listOf(ellipse(l, t, r, t + 2 * ry), pts { to(r, t + ry); to(r, b - ry); arc(cx, b - ry, w / 2, ry, 0f, PI.toFloat()); to(l, t + ry) })
        }
        ShapeKind.FC_OFFPAGE -> one(polygon(l, t, r, t, r, t + h * 0.7f, cx, b, l, t + h * 0.7f))
        ShapeKind.FC_DELAY -> one(pts { to(l, t); to(cx, t); arc(cx, cy, w / 2, h / 2, -HALF_PI, HALF_PI); to(l, b); close() })
        ShapeKind.FC_MANUAL_OP -> one(polygon(l, t, r, t, r - w * 0.2f, b, l + w * 0.2f, b))
        ShapeKind.LINE, ShapeKind.ARROW, ShapeKind.DOUBLE_ARROW -> error("handled above")
    }
}
