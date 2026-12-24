// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.export

import com.thoughtasylum.spacedout.core.Box
import com.thoughtasylum.spacedout.core.PenType
import com.thoughtasylum.spacedout.core.Pens
import com.thoughtasylum.spacedout.core.Stroke
import java.util.Locale

/** Pure Kotlin SVG writer (no android.*), so it runs in JVM unit tests. World units are 300 dpi pixels. */
object Svg {
    private fun n(v: Float): String {
        val s = String.format(Locale.US, "%.2f", v)
        val t = if (s.contains('.')) s.trimEnd('0').trimEnd('.') else s
        return if (t == "-0") "0" else t
    }

    private fun mm(units: Float) = String.format(Locale.US, "%.2fmm", units * 25.4f / 300f)

    fun render(strokes: List<Stroke>, area: Box): String {
        val w = area.width; val h = area.height
        val sb = StringBuilder()
        sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"").append(mm(w)).append("\" height=\"").append(mm(h))
            .append("\" viewBox=\"0 0 ").append(n(w)).append(' ').append(n(h)).append("\">\n")
        sb.append("<rect width=\"").append(n(w)).append("\" height=\"").append(n(h)).append("\" fill=\"white\"/>\n")
        for (s in strokes.filter { it.isImage }.sortedBy { it.id }) image(sb, s, area)
        val vec = strokes.filter { !it.isImage }
        val ordered = vec.filter { it.style.pen == PenType.HIGHLIGHTER }.sortedBy { it.id } +
            vec.filter { it.style.pen != PenType.HIGHLIGHTER }.sortedBy { it.id }
        for (s in ordered) if (s.size > 0) stroke(sb, s, area)
        sb.append("</svg>\n")
        return sb.toString()
    }

    /** Maps the PNG's (0,0), (w,0), (0,h) onto the image's TL, TR, BL corners. */
    private fun image(sb: StringBuilder, s: Stroke, a: Box) {
        val png = s.image ?: return
        val bb = java.nio.ByteBuffer.wrap(png, 16, 8) // PNG IHDR width, height (big-endian)
        val pw = bb.getInt().toFloat(); val ph = bb.getInt().toFloat()
        val tx = s.x(0) - a.minX; val ty = s.y(0) - a.minY
        sb.append("<image width=\"").append(n(pw)).append("\" height=\"").append(n(ph))
            .append("\" href=\"data:image/png;base64,").append(java.util.Base64.getEncoder().encodeToString(png))
            .append("\" transform=\"matrix(").append(n((s.x(1) - s.x(0)) / pw)).append(' ').append(n((s.y(1) - s.y(0)) / pw))
            .append(' ').append(n((s.x(3) - s.x(0)) / ph)).append(' ').append(n((s.y(3) - s.y(0)) / ph))
            .append(' ').append(n(tx)).append(' ').append(n(ty)).append(")\"/>\n")
    }

    private fun stroke(sb: StringBuilder, s: Stroke, a: Box) {
        val g = s.style.gray
        val col = "rgb($g,$g,$g)"
        val ws = Pens.widths(s)
        if (s.size == 1) {
            sb.append("<g><circle cx=\"").append(n(s.x(0) - a.minX)).append("\" cy=\"").append(n(s.y(0) - a.minY))
                .append("\" r=\"").append(n(ws[0] / 2)).append("\" fill=\"").append(col).append("\" stroke=\"none\"/></g>\n")
            return
        }
        val cap = if (s.style.pen == PenType.MARKER) "square" else "round"
        sb.append("<g stroke=\"").append(col).append("\" fill=\"none\" stroke-linecap=\"").append(cap)
            .append("\" stroke-linejoin=\"round\">")
        when (s.style.pen) {
            PenType.BALLPOINT, PenType.FOUNTAIN -> for (i in 1 until s.size) {
                sb.append("<line x1=\"").append(n(s.x(i - 1) - a.minX)).append("\" y1=\"").append(n(s.y(i - 1) - a.minY))
                    .append("\" x2=\"").append(n(s.x(i) - a.minX)).append("\" y2=\"").append(n(s.y(i) - a.minY))
                    .append("\" stroke-width=\"").append(n((ws[i - 1] + ws[i]) / 2)).append("\"/>")
            }
            else -> {
                sb.append("<polyline stroke-width=\"").append(n(ws[0])).append("\" points=\"")
                for (i in 0 until s.size) {
                    if (i > 0) sb.append(' ')
                    sb.append(n(s.x(i) - a.minX)).append(',').append(n(s.y(i) - a.minY))
                }
                sb.append("\"/>")
            }
        }
        sb.append("</g>\n")
    }
}
