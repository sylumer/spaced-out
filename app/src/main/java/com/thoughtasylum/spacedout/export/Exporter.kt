// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import com.thoughtasylum.spacedout.core.Box
import com.thoughtasylum.spacedout.core.Stroke
import com.thoughtasylum.spacedout.core.Viewport
import com.thoughtasylum.spacedout.render.StrokePainter
import com.thoughtasylum.spacedout.store.Library
import java.io.File
import kotlin.math.ceil
import kotlin.math.max

enum class ExportArea { ALL, VIEW, SELECTION }

enum class ExportFormat(val ext: String) { PNG("png"), PDF("pdf"), SVG("svg") }

object Exporter {
    fun bounds(strokes: List<Stroke>, margin: Float): Box {
        var b = Box.EMPTY
        for (s in strokes) b = b.union(s.bounds)
        return b.inflate(margin)
    }

    /** `<name>.<ext>`, or `<name> (2).<ext>` etc. when taken. */
    fun target(dir: File, name: String, ext: String): File =
        Library.unique(dir, name, ".$ext") { if (it == 1) "" else " ($it)" }

    fun png(strokes: List<Stroke>, area: Box, out: File, maxSide: Int = 8000) {
        val s = minOf(1f, maxSide / max(area.width, area.height).coerceAtLeast(1f))
        val bmp = Bitmap.createBitmap(max(1, ceil(area.width * s).toInt()), max(1, ceil(area.height * s).toInt()), Bitmap.Config.ARGB_8888)
        try {
            val c = Canvas(bmp)
            c.drawColor(Color.WHITE)
            StrokePainter.drawAll(c, strokes, Viewport(area.minX, area.minY, s), StrokePainter.newPaint())
            out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally { bmp.recycle() }
    }

    fun pdf(strokes: List<Stroke>, area: Box, out: File) {
        val k = 72f / 300f
        val doc = PdfDocument()
        try {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(max(1, Math.round(area.width * k)), max(1, Math.round(area.height * k)), 1).create())
            val c = page.canvas
            c.drawColor(Color.WHITE)
            c.scale(k, k)
            StrokePainter.drawAll(c, strokes, Viewport(area.minX, area.minY, 1f), StrokePainter.newPaint())
            doc.finishPage(page)
            out.outputStream().use { doc.writeTo(it) }
        } finally { doc.close() }
    }

    fun svg(strokes: List<Stroke>, area: Box, out: File) = out.writeText(Svg.render(strokes, area))
}
