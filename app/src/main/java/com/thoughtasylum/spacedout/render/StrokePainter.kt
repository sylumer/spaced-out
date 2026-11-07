package com.thoughtasylum.spacedout.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.thoughtasylum.spacedout.core.PenType
import com.thoughtasylum.spacedout.core.Pens
import com.thoughtasylum.spacedout.core.Stroke
import com.thoughtasylum.spacedout.core.Viewport

/** Draws committed strokes onto an Android Canvas through a [Viewport]. */
object StrokePainter {
    // No antialiasing: soft edge pixels change value as later segments overlap them, and every grey
    // change makes the e-ink panel flash that pixel. Hard edges keep overlapping pixels identical.
    fun newPaint() = Paint().apply { isAntiAlias = false; style = Paint.Style.STROKE }

    fun color(gray: Int) = Color.rgb(gray, gray, gray)

    fun cap(pen: PenType) = if (pen == PenType.MARKER) Paint.Cap.SQUARE else Paint.Cap.ROUND

    /** Highlighters first so they sit beneath ink; otherwise [strokes] order (ascending id). */
    fun drawAll(c: Canvas, strokes: List<Stroke>, vp: Viewport, paint: Paint) {
        for (s in strokes) if (s.style.pen == PenType.HIGHLIGHTER) draw(c, s, vp, paint)
        for (s in strokes) if (s.style.pen != PenType.HIGHLIGHTER) draw(c, s, vp, paint)
    }

    // ponytail: one drawLine per segment; fine for hand-written pages. Cache tiles if full-screen
    // re-renders get slow on dense canvases.
    fun draw(c: Canvas, s: Stroke, vp: Viewport, paint: Paint) {
        val n = s.size
        if (n == 0) return
        val w = Pens.widths(s)
        paint.color = color(s.style.gray)
        paint.strokeCap = cap(s.style.pen)
        if (n == 1) {
            paint.style = Paint.Style.FILL
            c.drawCircle(vp.toScreenX(s.x(0)), vp.toScreenY(s.y(0)), maxOf(0.5f, w[0] * vp.scale / 2), paint)
            paint.style = Paint.Style.STROKE
            return
        }
        for (i in 1 until n) {
            paint.strokeWidth = maxOf(1f, (w[i - 1] + w[i]) / 2 * vp.scale)
            c.drawLine(vp.toScreenX(s.x(i - 1)), vp.toScreenY(s.y(i - 1)), vp.toScreenX(s.x(i)), vp.toScreenY(s.y(i)), paint)
        }
    }
}
