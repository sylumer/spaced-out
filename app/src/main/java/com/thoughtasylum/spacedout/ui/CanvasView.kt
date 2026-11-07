package com.thoughtasylum.spacedout.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.util.Log
import android.view.MotionEvent
import android.view.View
import com.thoughtasylum.spacedout.core.Box
import com.thoughtasylum.spacedout.core.Change
import com.thoughtasylum.spacedout.core.Document
import com.thoughtasylum.spacedout.core.Ink
import com.thoughtasylum.spacedout.core.PenType
import com.thoughtasylum.spacedout.core.Pens
import com.thoughtasylum.spacedout.core.Stroke
import com.thoughtasylum.spacedout.core.Style
import com.thoughtasylum.spacedout.core.Viewport
import com.thoughtasylum.spacedout.render.StrokePainter
import io.github.mpdairy.fasteink.FastEink
import io.github.mpdairy.fasteink.Mode
import io.github.mpdairy.fasteink.Session

/**
 * The infinite canvas. Pen draws; one finger pans; two fingers pan and zoom.
 *
 * E-ink rules (from the device spike):
 * - Live ink goes straight to the panel through a fasteink GRAY session, never through invalidate().
 * - Edits that change a small area (pen-up settle, undo) re-render that area and present only it.
 * - Only deliberate whole-view changes (pan, zoom, fit) use an Android redraw.
 * - Fingers are ignored while the pen hovers or was used recently (palm rejection).
 */
class CanvasView(context: Context, val doc: Document) : View(context) {
    var viewport = Viewport()
        private set
    var style = Style(PenType.BALLPOINT, 4f, Ink.BLACK)
    /** Called whenever the viewport changes (toolbar shows the zoom level). */
    var onViewportChanged: ((Viewport) -> Unit)? = null

    private var bitmap: Bitmap? = null
    private var canvas: Canvas? = null
    private var session: Session? = null
    private val paint = StrokePainter.newPaint()

    // Live stroke.
    private var live: ArrayList<Float>? = null
    private var lastX = 0f; private var lastY = 0f; private var lastW = 0f
    private val pending = Rect()

    // Palm rejection.
    private var hovering = false
    private var lastPenAt = 0L

    // Finger gesture.
    private var gesture = false
    private var fingerLive = false
    private var startVp = Viewport()
    private var preview: Viewport? = null
    private var startCx = 0f; private var startCy = 0f; private var startSpan = 0f

    fun setViewport(vp: Viewport) {
        viewport = vp
        if (bitmap != null) { renderAll(); invalidate() }
        onViewportChanged?.invoke(vp)
    }

    fun zoomBy(factor: Float) = setViewport(viewport.zoomAbout(width / 2f, height / 2f, factor))
    fun zoomTo(scale: Float) = setViewport(viewport.zoomTo(width / 2f, height / 2f, scale))
    fun fitAll() = setViewport(Viewport.fit(doc.index.bounds(), width, height, FIT_MARGIN))

    fun undo() { if (doc.undo()) refreshLastChange() }
    fun redo() { if (doc.redo()) refreshLastChange() }

    /** Re-renders and presents the area touched by the change just applied (set by [Document.onChange]). */
    private var lastChange: Change? = null
    fun noteChange(c: Change) { lastChange = c }
    private fun refreshLastChange() {
        val c = lastChange ?: return
        var box = Box.EMPTY
        for (s in c.removed) box = box.union(s.bounds)
        for (s in c.added) box = box.union(s.bounds)
        updateRegion(screenRect(box))
    }

    // ---- Rendering --------------------------------------------------------------------------

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        closeSession()
        bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { it.setHasAlpha(false); canvas = Canvas(it) }
        renderAll()
        post { openSession() }
    }

    private fun openSession() {
        val bmp = bitmap ?: return
        if (!isAttachedToWindow || !FastEink.supported()) return
        session = try { Session.forView(this, bmp, Matrix(), Mode.GRAY) } catch (e: Throwable) {
            Log.w(TAG, "fast e-ink unavailable, using Android drawing", e); null
        }
    }

    private fun closeSession() { session?.close(); session = null }

    override fun onDetachedFromWindow() { closeSession(); super.onDetachedFromWindow() }

    private fun renderAll() { bitmap?.let { renderRegion(Rect(0, 0, it.width, it.height)) } }

    /** Redraws [r] (screen pixels) of the bitmap from the document. */
    private fun renderRegion(r: Rect) {
        val c = canvas ?: return
        c.save(); c.clipRect(r)
        c.drawColor(Color.WHITE)
        val world = Box(viewport.toWorldX(r.left.toFloat()), viewport.toWorldY(r.top.toFloat()),
            viewport.toWorldX(r.right.toFloat()), viewport.toWorldY(r.bottom.toFloat()))
        StrokePainter.drawAll(c, doc.index.query(world), viewport, paint)
        c.restore()
    }

    /** Puts [r] of the bitmap on the panel without an Android redraw when fast e-ink is available. */
    private fun present(r: Rect) {
        val bmp = bitmap ?: return
        if (!r.intersect(0, 0, bmp.width, bmp.height)) return
        val s = session
        if (s == null) { invalidate(r); return }
        try { s.present(bmp, r) } catch (e: IllegalStateException) { Log.w(TAG, "present failed", e); invalidate(r) }
    }

    private fun updateRegion(r: Rect) { if (r.isEmpty) return; renderRegion(r); present(r) }

    private fun screenRect(b: Box): Rect {
        if (b.isEmpty) return Rect()
        return Rect(viewport.toScreenX(b.minX).toInt() - 2, viewport.toScreenY(b.minY).toInt() - 2,
            viewport.toScreenX(b.maxX).toInt() + 3, viewport.toScreenY(b.maxY).toInt() + 3)
    }

    override fun onDraw(c: Canvas) {
        val bmp = bitmap ?: return
        val p = preview
        if (p == null) { c.drawBitmap(bmp, 0f, 0f, null); return }
        // Gesture preview: move/scale the last rendered frame. Exact re-render happens on release.
        val k = p.scale / viewport.scale
        val m = Matrix().apply { setScale(k, k); postTranslate((viewport.offsetX - p.offsetX) * p.scale, (viewport.offsetY - p.offsetY) * p.scale) }
        c.drawColor(Color.WHITE)
        c.drawBitmap(bmp, m, null)
    }

    // ---- Input ------------------------------------------------------------------------------

    override fun onHoverEvent(e: MotionEvent): Boolean {
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
            hovering = e.actionMasked != MotionEvent.ACTION_HOVER_EXIT
            lastPenAt = e.eventTime
        }
        return true
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val tool = e.getToolType(0)
        if (e.actionMasked == MotionEvent.ACTION_DOWN) Log.d(TAG, "down tool=$tool source=0x${Integer.toHexString(e.source)}")
        return if (tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER) pen(e) else finger(e)
    }

    private fun pen(e: MotionEvent): Boolean {
        lastPenAt = e.eventTime
        if (gesture) return true
        val c = canvas ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                requestUnbufferedDispatch(e)
                live = ArrayList(256)
                lastX = e.x; lastY = e.y; lastW = liveWidth(e.pressure)
                pending.setEmpty()
                add(c, e.x, e.y, e.pressure)
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                if (live == null) return true
                for (h in 0 until e.historySize) add(c, e.getHistoricalX(h), e.getHistoricalY(h), e.getHistoricalPressure(h))
                add(c, e.x, e.y, e.pressure)
            }
            MotionEvent.ACTION_CANCEL -> { live = null; renderAll(); invalidate(); return true }
        }
        flushLive()
        if (e.actionMasked == MotionEvent.ACTION_UP) commitLive()
        return true
    }

    private fun liveWidth(p: Float) = maxOf(1f, Pens.width(style, p) * viewport.scale)

    private fun add(c: Canvas, x: Float, y: Float, p: Float) {
        val pts = live ?: return
        pts.add(viewport.toWorldX(x)); pts.add(viewport.toWorldY(y)); pts.add(p.coerceIn(0f, 1f))
        val w = liveWidth(p)
        paint.color = StrokePainter.color(style.gray)
        paint.strokeCap = StrokePainter.cap(style.pen)
        paint.strokeWidth = (w + lastW) / 2
        c.drawLine(lastX, lastY, x, y, paint)
        val pad = (maxOf(w, lastW) / 2 + 2).toInt()
        pending.union(minOf(lastX, x).toInt() - pad, minOf(lastY, y).toInt() - pad, maxOf(lastX, x).toInt() + pad + 1, maxOf(lastY, y).toInt() + pad + 1)
        lastX = x; lastY = y; lastW = w
    }

    private fun flushLive() {
        if (pending.isEmpty) return
        val bmp = bitmap ?: return
        val s = session
        if (s == null) { invalidate(pending); pending.setEmpty(); return }
        if (!pending.intersect(0, 0, bmp.width, bmp.height)) { pending.setEmpty(); return }
        val r = try { s.present(bmp, pending) } catch (e: IllegalStateException) { Log.w(TAG, "present failed", e); Session.PRESENTED }
        if (r != Session.BUSY) pending.setEmpty() // BUSY: keep the damage and retry on the next sample
    }

    private fun commitLive() {
        val pts = live ?: return
        live = null
        val stroke = Stroke(doc.nextId(), style, pts.toFloatArray())
        Log.d(TAG, "stroke ${stroke.id}: ${stroke.size} points")
        doc.apply(Change(emptyList(), listOf(stroke)))
        // Settle: redraw from the model (fountain taper, highlighter beneath ink).
        updateRegion(screenRect(stroke.bounds))
    }

    private fun finger(e: MotionEvent): Boolean {
        if (live != null) return true
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // A missed HOVER_EXIT must not lock fingers out forever, so hovering expires too.
                val sincePen = e.eventTime - lastPenAt
                fingerLive = sincePen > PALM_WINDOW_MS && !(hovering && sincePen < HOVER_EXPIRY_MS)
                gesture = false
                startGesture(e, viewport)
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                if (!fingerLive) return true
                // Re-anchor on the pointers that remain after this event.
                startGesture(e, preview ?: viewport, if (e.actionMasked == MotionEvent.ACTION_POINTER_UP) e.actionIndex else -1)
                if (e.actionMasked == MotionEvent.ACTION_POINTER_DOWN) gesture = true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!fingerLive) return true
                val (cx, cy, span) = centroid(e, -1)
                if (!gesture && Math.hypot((cx - startCx).toDouble(), (cy - startCy).toDouble()) < PAN_SLOP) return true
                gesture = true
                var vp = startVp
                if (span > 0f && startSpan > 0f) vp = vp.zoomAbout(startCx, startCy, span / startSpan)
                preview = vp.panBy(cx - startCx, cy - startCy)
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val p = preview
                preview = null
                if (gesture && p != null) setViewport(p)
                gesture = false
            }
        }
        return true
    }

    private fun startGesture(e: MotionEvent, vp: Viewport, skip: Int = -1) {
        val (cx, cy, span) = centroid(e, skip)
        startVp = vp; startCx = cx; startCy = cy; startSpan = span
    }

    /** Centroid of the pointers (excluding [skip]) and the span of the first two of them (0 if one). */
    private fun centroid(e: MotionEvent, skip: Int): Triple<Float, Float, Float> {
        var sx = 0f; var sy = 0f; var n = 0
        val xs = FloatArray(2); val ys = FloatArray(2)
        for (i in 0 until e.pointerCount) {
            if (i == skip) continue
            if (n < 2) { xs[n] = e.getX(i); ys[n] = e.getY(i) }
            sx += e.getX(i); sy += e.getY(i); n++
        }
        if (n == 0) return Triple(0f, 0f, 0f)
        val span = if (n >= 2) Math.hypot((xs[0] - xs[1]).toDouble(), (ys[0] - ys[1]).toDouble()).toFloat() else 0f
        return Triple(sx / n, sy / n, span)
    }

    /** Draws the whole document into [c] (w x h) fitted with a margin; used for thumbnails. */
    fun renderFitted(c: Canvas, w: Int, h: Int) {
        c.drawColor(Color.WHITE)
        val vp = Viewport.fit(doc.index.bounds(), w, h, w * 0.05f)
        StrokePainter.drawAll(c, doc.index.query(vp.visible(w, h)), vp, StrokePainter.newPaint())
    }

    companion object {
        private const val TAG = "SpacedOut"
        private const val PALM_WINDOW_MS = 800
        private const val HOVER_EXPIRY_MS = 3000
        private const val PAN_SLOP = 40.0
        private const val FIT_MARGIN = 48f
    }
}
