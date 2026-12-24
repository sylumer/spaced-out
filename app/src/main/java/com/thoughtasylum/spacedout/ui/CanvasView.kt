// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.Paint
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
import com.thoughtasylum.spacedout.core.ShapeKind
import com.thoughtasylum.spacedout.core.StraightLine
import com.thoughtasylum.spacedout.core.Stroke
import com.thoughtasylum.spacedout.core.outline
import com.thoughtasylum.spacedout.core.Style
import com.thoughtasylum.spacedout.core.Viewport
import com.thoughtasylum.spacedout.core.Tool
import com.thoughtasylum.spacedout.core.EraserMode
import com.thoughtasylum.spacedout.core.Units
import com.thoughtasylum.spacedout.core.Geometry
import com.thoughtasylum.spacedout.ink.PenEngine
import io.github.mpdairy.fasteink.PanelCoordinates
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
    /** Pen style used when [tool] is PEN. */
    var style = Style(PenType.BALLPOINT, 4f, Ink.BLACK)
        set(v) { field = v; syncEngine() }
    /** Shape placed when [tool] is SHAPE. */
    var shape = ShapeKind.RECTANGLE
    var tool = Tool.PEN
        set(v) { if (field != v) { field = v; clearSelection(); syncEngine() } }

    /**
     * Supernote's built-in handwriting engine, when the device has one. While the pen tool is active it
     * draws live ink itself (clean greys, no trail); we only record the points and keep our bitmap in step.
     */
    var engine: PenEngine? = null
        set(v) { field = v; syncEngine() }
    /** True while a popup or the activity being in the background means the pen must not ink. */
    var enginePaused = false
        set(v) { if (field != v) { field = v; syncEngine() } }
    private val engineInking get() = engine != null && tool == Tool.PEN && !enginePaused && !straightening

    /** Hold the pen still at the end of a roughly straight stroke to straighten it. */
    var smartLine = true
    /** Straightened lines snap level or upright. */
    var snapLine = true

    /** Pushes the current pen, zoom and no-draw areas to the engine. Cheap; call on any change. */
    fun syncEngine() {
        val e = engine ?: return
        if (live != null) { engineDirty = true; return } // never change the engine mid-stroke
        val writable = tool == Tool.PEN && !enginePaused && !straightening && isAttachedToWindow
        val state = if (!writable) "off" else {
            val toPanel = PanelCoordinates.fromView(this)
            val areas = exclusions.map { r -> RectF(r).also { toPanel.mapRect(it) }.let { f -> Rect().also { f.roundOut(it) } } }
            "${style.pen},${style.width * viewport.scale},${style.gray},$areas".also {
                if (it != engineState) {
                    e.setPen(style.pen, style.width * viewport.scale, style.gray)
                    e.setNoDraw(areas)
                }
            }
        }
        if (state == engineState) return
        if (!writable) e.setWritable(false) else e.setWritable(true)
        engineState = state
    }
    private var engineState: String? = null
    private var engineDirty = false

    /**
     * Areas where the engine's ink is on the panel but Android's frame hasn't been redrawn yet. Redrawing
     * them after every stroke made the panel flash (our pixels never exactly match the engine's), so they
     * are folded into the next redraw that happens anyway.
     */
    private val frameStale = Rect()

    /** After our pixels change, bring Android's frame and then the engine's copy of the screen up to date. */
    private fun engineScreenChanged(r: Rect?) {
        val e = engine ?: return
        if (r == null) invalidate() else invalidate(Rect(r).apply { union(frameStale) })
        frameStale.setEmpty()
        removeCallbacks(engineSync)
        postDelayed(engineSync, ENGINE_SYNC_DELAY_MS)
    }
    private val engineSync = Runnable { engine?.syncBackground() }
    var eraserMode = EraserMode.PARTIAL
    /** Eraser radius in screen pixels (physical size on the panel, whatever the zoom). */
    var eraserRadius = Units.mm(2.5f)

    /** Called whenever the viewport changes (toolbar shows the zoom level). */
    var onViewportChanged: ((Viewport) -> Unit)? = null
    /** Called after any edit, undo or redo (toolbar updates undo/redo enabled state from [doc]). */
    var onHistoryChanged: (() -> Unit)? = null
    /** Selection box in view pixels, or null when the selection is cleared. The lasso action bar sits above it. */
    var onSelectionChanged: ((Rect?) -> Unit)? = null
    /** Lasso tool tapped empty canvas while something is copied: offer Paste at view point (x, y). */
    var onPasteOffer: ((Float, Float) -> Unit)? = null

    /**
     * View-pixel areas covered by overlays (toolbar, bottom bar). The canvas still renders beneath them,
     * but never pushes those pixels to the panel directly, so fast ink can't draw over the toolbar.
     */
    fun setInkExclusions(rects: List<Rect>) { exclusions = rects.map { Rect(it) }; syncEngine() }
    private var exclusions: List<Rect> = emptyList()

    val canPaste: Boolean get() = clipboard.isNotEmpty()
    private var clipboard: List<Stroke> = emptyList()

    /** Places an encoded greyscale PNG centred in the view (1 px = 1 world unit, shrunk to 80% of the view) and selects it. */
    fun insertImage(png: ByteArray, wPx: Int, hPx: Int) {
        val k = minOf(1f, 0.8f * width / viewport.scale / wPx, 0.8f * height / viewport.scale / hPx)
        val w = wPx * k; val h = hPx * k
        val x = viewport.toWorldX(width / 2f) - w / 2; val y = viewport.toWorldY(height / 2f) - h / 2
        val pts = floatArrayOf(x, y, 0f, x + w, y, 0f, x + w, y + h, 0f, x, y + h, 0f)
        val img = Stroke(doc.nextId(), Style(PenType.FINELINER, 0f, Ink.BLACK), pts, png)
        tool = Tool.LASSO // clears the selection, so select after
        doc.apply(Change(emptyList(), listOf(img)))
        select(listOf(img.id))
    }

    fun duplicateSelection() {
        val sel = selected()
        if (sel.isEmpty()) return
        val d = DUPLICATE_OFFSET / viewport.scale
        clearSelection()
        val copies = sel.map { it.moved(doc.nextId(), d, d) }
        doc.apply(Change(emptyList(), copies))
        select(copies.map { it.id })
    }

    fun copySelection() { clipboard = selected() }

    fun cutSelection() { copySelection(); deleteSelection() }

    fun deleteSelection() {
        val sel = selected()
        if (sel.isEmpty()) return
        clearSelection()
        doc.apply(Change(sel, emptyList()))
        refreshLastChange()
    }

    /** Pastes the clipboard centred on view point (x, y) and selects it. */
    fun paste(x: Float, y: Float) {
        if (clipboard.isEmpty()) return
        var b = Box.EMPTY
        for (s in clipboard) b = b.union(s.bounds)
        val dx = viewport.toWorldX(x) - b.centerX
        val dy = viewport.toWorldY(y) - b.centerY
        clearSelection()
        val added = clipboard.map { it.moved(doc.nextId(), dx, dy) }
        doc.apply(Change(emptyList(), added))
        select(added.map { it.id })
    }

    fun clearSelection() {
        if (selection.isEmpty()) return
        val r = selectionScreenRect()
        selection = emptyList()
        updateRegion(r)
        onSelectionChanged?.invoke(null)
    }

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

    // Strokes hidden from rendering and transient strokes drawn instead, while an eraser or
    // lasso drag is in progress. Committed to the document as one Change on pen-up.
    private val hidden = HashSet<Long>()
    private val extra = ArrayList<Stroke>()

    // Eraser gesture.
    private var erasing = false
    private val erasedOriginals = ArrayList<Stroke>()
    private var eraseLastX = 0f; private var eraseLastY = 0f

    // Lasso.
    private var selection: List<Long> = emptyList()
    private var lassoPts: ArrayList<Float>? = null
    private var lassoDist = 0f
    private var drag = Drag.NONE
    private var dragStartX = 0f; private var dragStartY = 0f
    private val dragMatrix = Matrix()
    private var dragBox = Box.EMPTY
    private var lastDragRender = 0L
    private var dragDirty = Rect()
    private enum class Drag { NONE, MOVE, SCALE, ROTATE }
    private var scaleAnchorX = 0f; private var scaleAnchorY = 0f

    fun setViewport(vp: Viewport) {
        viewport = vp
        if (bitmap != null) { renderAll(); invalidate(); engineScreenChanged(null) }
        onViewportChanged?.invoke(vp)
        syncEngine() // engine widths are in screen pixels, so they follow the zoom
        if (selection.isNotEmpty()) onSelectionChanged?.invoke(selectionScreenRect())
    }

    fun zoomBy(factor: Float) = setViewport(viewport.zoomAbout(width / 2f, height / 2f, factor))
    fun zoomTo(scale: Float) = setViewport(viewport.zoomTo(width / 2f, height / 2f, scale))
    fun exportStrokes(area: com.thoughtasylum.spacedout.export.ExportArea): Pair<List<Stroke>, Box> = when (area) {
        com.thoughtasylum.spacedout.export.ExportArea.ALL -> doc.index.all().let { it to com.thoughtasylum.spacedout.export.Exporter.bounds(it, 48f) }
        com.thoughtasylum.spacedout.export.ExportArea.VIEW -> viewport.visible(width, height).let { doc.index.query(it) to it }
        com.thoughtasylum.spacedout.export.ExportArea.SELECTION -> selected().let { it to com.thoughtasylum.spacedout.export.Exporter.bounds(it, 24f) }
    }

    /** Shows the whole canvas, in the space the bars leave free if [clearOfBars], otherwise across the full screen. */
    fun fitAll(clearOfBars: Boolean) {
        val free = Rect(0, 0, width, height)
        if (clearOfBars) for (r in exclusions) when {
            r.width() < r.height() -> if (r.left <= 0) free.left = maxOf(free.left, r.right) else free.right = minOf(free.right, r.left)
            r.top <= 0 -> free.top = maxOf(free.top, r.bottom)
            else -> free.bottom = minOf(free.bottom, r.top)
        }
        val box = doc.index.bounds()
        val vp = Viewport.fit(box, free.width(), free.height(), FIT_MARGIN)
        setViewport(if (box.isEmpty) vp else vp.panBy(free.left.toFloat(), free.top.toFloat()))
    }

    fun undo() { clearSelection(); if (doc.undo()) refreshLastChange() }
    fun redo() { clearSelection(); if (doc.redo()) refreshLastChange() }

    /** Re-renders and presents the area touched by the change just applied (set by [Document.onChange]). */
    private var lastChange: Change? = null
    fun noteChange(c: Change) { lastChange = c; onHistoryChanged?.invoke() }
    private fun refreshLastChange() {
        val c = lastChange ?: return
        var box = Box.EMPTY
        for (s in c.removed) box = box.union(s.bounds)
        for (s in c.added) box = box.union(s.bounds)
        updateRegion(screenRect(box), (c.removed + c.added).any { it.isImage })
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

    override fun onDetachedFromWindow() { removeCallbacks(holdStill); closeSession(); engine?.release(); engineState = null; super.onDetachedFromWindow() }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); post { syncEngine() } }

    private fun renderAll() { bitmap?.let { renderRegion(Rect(0, 0, it.width, it.height)) } }

    /** Redraws [r] (screen pixels) of the bitmap from the document. */
    private fun renderRegion(r: Rect) {
        val c = canvas ?: return
        c.save(); c.clipRect(r)
        c.drawColor(Color.WHITE)
        val world = Box(viewport.toWorldX(r.left.toFloat()), viewport.toWorldY(r.top.toFloat()),
            viewport.toWorldX(r.right.toFloat()), viewport.toWorldY(r.bottom.toFloat()))
        var strokes = doc.index.query(world)
        if (hidden.isNotEmpty() || extra.isNotEmpty()) {
            strokes = strokes.filter { it.id !in hidden } + extra.filter { it.bounds.intersects(world) }
        }
        StrokePainter.drawAll(c, strokes, viewport, paint)
        drawSelectionOverlay(c)
        c.restore()
    }

    /**
     * Puts [r] of the bitmap on the panel without an Android redraw when fast e-ink is available.
     * A BUSY queue (common after a burst of drag frames) is
     * retried shortly, otherwise the final frame is lost and the panel keeps showing an old one.
     */
    private fun present(r: Rect) {
        val bmp = bitmap ?: return
        if (!r.intersect(0, 0, bmp.width, bmp.height)) return
        val s = session
        if (s == null || enginePaused) { invalidate(r); return } // paused = popup open or app in background
        for (part in outsideExclusions(r)) {
            val res = try { s.present(bmp, part) } catch (e: IllegalStateException) { Log.w(TAG, "present failed", e); invalidate(part); Session.PRESENTED }
            if (res == Session.BUSY) {
                retryRect.union(part)
                removeCallbacks(retryPresent); postDelayed(retryPresent, RETRY_MS)
            }
        }
    }

    private val retryRect = Rect()
    private val retryPresent = Runnable {
        val r = Rect(retryRect)
        retryRect.setEmpty()
        if (!r.isEmpty) present(r)
    }

    /** [r] minus every exclusion rectangle, as up to a few rectangles. */
    private fun outsideExclusions(r: Rect): List<Rect> {
        var parts = listOf(Rect(r))
        for (x in exclusions) {
            parts = parts.flatMap { p ->
                if (!Rect.intersects(p, x)) listOf(p) else buildList {
                    if (x.top > p.top) add(Rect(p.left, p.top, p.right, x.top))
                    if (x.bottom < p.bottom) add(Rect(p.left, x.bottom, p.right, p.bottom))
                    val top = maxOf(p.top, x.top); val bottom = minOf(p.bottom, x.bottom)
                    if (x.left > p.left) add(Rect(p.left, top, x.left, bottom))
                    if (x.right < p.right) add(Rect(x.right, top, p.right, bottom))
                }
            }
        }
        return parts.filter { !it.isEmpty }
    }

    private fun updateRegion(r: Rect, flash: Boolean = false) {
        if (r.isEmpty) return
        renderRegion(r); present(r); engineScreenChanged(r)
        if (flash) { removeCallbacks(fullRefresh); postDelayed(fullRefresh, FULL_REFRESH_DELAY_MS) }
    }

    /**
     * Moved grey images leave ghosts that no mode-7 update clears (Regal waveform). The firmware's own
     * full-panel refresh (what the system refresh gesture calls: EinkManager.screenRefresh(false, 1)) does.
     */
    private val fullRefresh = Runnable {
        try {
            val eink = context.getSystemService("eink") ?: return@Runnable
            eink.javaClass.getMethod("screenRefresh", Boolean::class.javaPrimitiveType, Int::class.javaPrimitiveType).invoke(eink, false, 1)
        } catch (e: Throwable) { Log.w(TAG, "full refresh failed", e) }
    }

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
        if (e.actionMasked == MotionEvent.ACTION_DOWN) requestUnbufferedDispatch(e)
        if (tool == Tool.ERASER || e.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER) return eraser(e)
        if (tool == Tool.LASSO) return lasso(e)
        if (tool == Tool.SHAPE) return shape(e)
        if (straightening && e.actionMasked != MotionEvent.ACTION_DOWN) return straighten(e)
        val c = canvas ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (straightening) endStraighten()
                live = ArrayList(256)
                lastX = e.x; lastY = e.y; lastW = liveWidth(e.pressure)
                pending.setEmpty()
                add(c, e.x, e.y, e.pressure)
                startHold(e.x, e.y)
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                if (live == null) return true
                for (h in 0 until e.historySize) add(c, e.getHistoricalX(h), e.getHistoricalY(h), e.getHistoricalPressure(h))
                add(c, e.x, e.y, e.pressure)
                if (Math.hypot((e.x - holdX).toDouble(), (e.y - holdY).toDouble()) > HOLD_SLOP) startHold(e.x, e.y)
            }
            MotionEvent.ACTION_CANCEL -> { live = null; removeCallbacks(holdStill); renderAll(); invalidate(); return true }
        }
        if (!engineInking) flushLive() else pending.setEmpty()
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
        var busy = false
        for (part in outsideExclusions(pending)) {
            val r = try { s.present(bmp, part) } catch (e: IllegalStateException) { Log.w(TAG, "present failed", e); Session.PRESENTED }
            if (r == Session.BUSY) busy = true
        }
        if (!busy) pending.setEmpty() // BUSY: keep the damage and retry on the next sample
    }

    private fun commitLive() {
        val pts = live ?: return
        live = null
        removeCallbacks(holdStill)
        val stroke = Stroke(doc.nextId(), style, pts.toFloatArray())
        Log.d(TAG, "stroke ${stroke.id}: ${stroke.size} points")
        doc.apply(Change(emptyList(), listOf(stroke)))
        // Settle only when the model draws differently from live ink (fountain taper, highlighter beneath
        // ink). Live and final ink use the same widths without antialiasing, so for other pens the pixels
        // already match; re-presenting them would make the panel flash them.
        // With the engine, its live ink already matches; only the highlighter must move beneath existing ink.
        val settle = if (engineInking) style.pen == PenType.HIGHLIGHTER
            else style.pen == PenType.FOUNTAIN || style.pen == PenType.HIGHLIGHTER
        if (settle) updateRegion(screenRect(stroke.bounds))
        else if (engineInking) frameStale.union(screenRect(stroke.bounds))
        if (engineDirty) { engineDirty = false; syncEngine() }
    }

    // ---- Straight lines ---------------------------------------------------------------------

    private var straightening = false
    private var holdX = 0f; private var holdY = 0f
    private var lineX = 0f; private var lineY = 0f // fixed end, in world units
    private var linePressure = 0f
    private var lineMoved = false
    private val holdStill = Runnable { straightenLive() }

    /** (Re)starts the wait for the pen to rest at view point (x, y). */
    private fun startHold(x: Float, y: Float) {
        holdX = x; holdY = y
        removeCallbacks(holdStill)
        if (smartLine) postDelayed(holdStill, HOLD_MS)
    }

    /** The pen has rested: swaps the live stroke for a straight line if it was nearly one. The end then follows the pen. */
    private fun straightenLive() {
        val pts = live ?: return
        if (!StraightLine.isRough(pts, viewport.scale)) return
        val rough = Stroke(-1L, style, pts.toFloatArray())
        lineX = pts[0]; lineY = pts[1]
        linePressure = pts.filterIndexed { i, _ -> i % 3 == 2 }.average().toFloat()
        live = null; pending.setEmpty()
        straightening = true; lineMoved = false
        shapeDirty = screenRect(rough.bounds)
        syncEngine() // stops the engine inking, so the pen can move the end of the line
        showLine(lastX, lastY)
    }

    private fun straighten(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                // Until it clearly moves, the end stays where the pen rested.
                if (!lineMoved && Math.hypot((e.x - holdX).toDouble(), (e.y - holdY).toDouble()) <= HOLD_SLOP) return true
                lineMoved = true
                val now = System.currentTimeMillis()
                if (now - lastDragRender >= DRAG_FRAME_MS) showLine(e.x, e.y)
            }
            MotionEvent.ACTION_UP -> {
                if (lineMoved) showLine(e.x, e.y)
                val line = extra.single()
                extra.clear()
                doc.apply(Change(emptyList(), listOf(Stroke(doc.nextId(), line.style, line.points))))
                updateRegion(Rect(shapeDirty), flash = lineMoved) // dragging leaves ghosts only a full refresh clears
                endStraighten()
            }
            MotionEvent.ACTION_CANCEL -> { endStraighten(); renderAll(); invalidate() }
        }
        return true
    }

    /** Draws the line ending at view point (x, y), over the rough stroke or the line's last position. */
    private fun showLine(x: Float, y: Float) {
        lastDragRender = System.currentTimeMillis()
        var end = viewport.toWorldX(x) to viewport.toWorldY(y)
        if (snapLine) end = StraightLine.snap(lineX, lineY, end.first, end.second)
        extra.clear(); extra += Stroke(-1L, style, StraightLine.points(lineX, lineY, end.first, end.second, linePressure))
        showShape()
    }

    private fun endStraighten() { straightening = false; extra.clear(); engineDirty = false; syncEngine() }

    private fun finger(e: MotionEvent): Boolean {
        if (live != null || straightening || erasing || shaping || lassoPts != null || drag != Drag.NONE) return true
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

    // ---- Eraser -----------------------------------------------------------------------------

    private fun eraser(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                erasing = true
                hidden.clear(); extra.clear(); erasedOriginals.clear()
                eraseLastX = e.x; eraseLastY = e.y
                eraseAt(e.x, e.y)
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                if (!erasing) return true
                for (h in 0 until e.historySize) eraseAlong(e.getHistoricalX(h), e.getHistoricalY(h))
                eraseAlong(e.x, e.y)
                if (e.actionMasked == MotionEvent.ACTION_UP) commitErase()
            }
            MotionEvent.ACTION_CANCEL -> { erasing = false; hidden.clear(); extra.clear(); renderAll(); invalidate() }
        }
        return true
    }

    /** Erases along the segment from the last sample so fast strokes leave no gaps. */
    private fun eraseAlong(x: Float, y: Float) {
        val step = maxOf(2f, eraserRadius / 2)
        val d = Math.hypot((x - eraseLastX).toDouble(), (y - eraseLastY).toDouble()).toFloat()
        val n = (d / step).toInt()
        for (i in 1..n) eraseAt(eraseLastX + (x - eraseLastX) * i / (n + 1), eraseLastY + (y - eraseLastY) * i / (n + 1))
        eraseAt(x, y)
        eraseLastX = x; eraseLastY = y
    }

    private fun eraseAt(sx: Float, sy: Float) {
        val wx = viewport.toWorldX(sx); val wy = viewport.toWorldY(sy)
        val r = eraserRadius / viewport.scale
        val probe = Box(wx - r, wy - r, wx + r, wy + r)
        val candidates = doc.index.query(probe).filter { it.id !in hidden && !it.isImage } + extra.filter { it.bounds.intersects(probe) }
        var dirty = Box.EMPTY
        for (s in candidates) {
            if (!Geometry.hits(s, wx, wy, r)) continue
            val pieces = if (eraserMode == EraserMode.STROKE) emptyList()
                else Geometry.erase(s, wx, wy, r)?.map { Stroke(doc.nextId(), s.style, it) } ?: continue
            if (!extra.remove(s)) { hidden += s.id; erasedOriginals += s }
            extra += pieces
            dirty = dirty.union(s.bounds)
        }
        if (!dirty.isEmpty) updateRegion(screenRect(dirty))
    }

    private fun commitErase() {
        erasing = false
        val removed = ArrayList(erasedOriginals)
        val added = ArrayList(extra)
        hidden.clear(); extra.clear(); erasedOriginals.clear()
        if (removed.isNotEmpty()) doc.apply(Change(removed, added)) // one undo step per eraser stroke
    }

    // ---- Shapes -----------------------------------------------------------------------------

    private var shaping = false
    private var shapeX = 0f; private var shapeY = 0f
    private var shapeDirty = Rect()

    private fun shape(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { shaping = true; shapeX = e.x; shapeY = e.y; shapeDirty = Rect(); extra.clear(); lastDragRender = 0L }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                if (!shaping) return true
                if (e.actionMasked == MotionEvent.ACTION_UP) { commitShape(e.x, e.y); return true }
                val now = System.currentTimeMillis()
                if (now - lastDragRender < DRAG_FRAME_MS) return true
                lastDragRender = now
                extra.clear(); extra.addAll(shapeStrokes(e.x, e.y, preview = true) { -1L })
                showShape()
            }
            MotionEvent.ACTION_CANCEL -> { shaping = false; extra.clear(); renderAll(); invalidate() }
        }
        return true
    }

    /** The shape dragged from the pen-down point to view point (x, y); a tap places a 15 mm one centred there. */
    private fun shapeStrokes(x: Float, y: Float, preview: Boolean = false, id: () -> Long): List<Stroke> {
        var sx = shapeX; var sy = shapeY; var ex = x; var ey = y
        // Preview always follows the pen; only a finished tap gets the default size.
        if (!preview && Math.hypot((x - sx).toDouble(), (y - sy).toDouble()) < Units.mm(3f)) {
            val h = Units.mm(7.5f) // tap places a 15 mm shape
            ex = sx + h; ey = if (shape.isLine) sy else sy + h
            sx -= h; sy = if (shape.isLine) sy else sy - h
        }
        val st = if (style.pen == PenType.HIGHLIGHTER || style.pen == PenType.MARKER) style else style.copy(pen = PenType.FINELINER)
        return outline(shape, viewport.toWorldX(sx), viewport.toWorldY(sy), viewport.toWorldX(ex), viewport.toWorldY(ey))
            .map { Stroke(id(), st, it) }
    }

    /** Re-renders over the old and new preview bounds. */
    private fun showShape() {
        var b = Box.EMPTY
        for (s in extra) b = b.union(s.bounds)
        val dirty = Rect(shapeDirty).apply { union(screenRect(b)) }
        shapeDirty = screenRect(b)
        updateRegion(dirty)
    }

    private fun commitShape(x: Float, y: Float) {
        shaping = false
        extra.clear()
        val strokes = shapeStrokes(x, y) { doc.nextId() }
        doc.apply(Change(emptyList(), strokes)) // one undo step
        var b = Box.EMPTY
        for (s in strokes) b = b.union(s.bounds)
        val r = Rect(shapeDirty).apply { union(screenRect(b)) }
        updateRegion(r, flash = true) // preview frames leave ghosts only a full refresh clears
    }

    // ---- Lasso ------------------------------------------------------------------------------

    private fun selected(): List<Stroke> = selection.mapNotNull { doc.index.get(it) }

    private fun select(ids: List<Long>) {
        selection = ids
        val r = selectionScreenRect()
        updateRegion(r)
        onSelectionChanged?.invoke(if (ids.isEmpty()) null else r)
    }

    private fun selectionBox(): Box {
        if (drag != Drag.NONE) return dragBox
        var b = Box.EMPTY
        for (s in selected()) b = b.union(s.bounds)
        return b
    }

    /** The selection rectangle in view pixels (box plus padding, not including handles). */
    private fun selectionFrame(): RectF {
        val b = selectionBox()
        if (b.isEmpty) return RectF()
        return RectF(viewport.toScreenX(b.minX) - BOX_PAD, viewport.toScreenY(b.minY) - BOX_PAD,
            viewport.toScreenX(b.maxX) + BOX_PAD, viewport.toScreenY(b.maxY) + BOX_PAD)
    }

    /** Area the selection overlay occupies, including handles. */
    private fun selectionScreenRect(): Rect {
        val f = selectionFrame()
        if (f.isEmpty) return Rect()
        val r = Rect(); f.roundOut(r); r.inset(-(HANDLE / 2 + 4).toInt(), -(HANDLE / 2 + 4).toInt())
        return r
    }

    private val overlayPaint = Paint().apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 2f }
    private val handleFill = Paint().apply { color = Color.WHITE; style = Paint.Style.FILL }

    /** NOTE-style selection: thin box, square corner handles, round rotate handle on the top edge. */
    private fun drawSelectionOverlay(c: Canvas) {
        if (selection.isEmpty()) return
        val f = selectionFrame()
        if (f.isEmpty) return
        c.drawRect(f, overlayPaint)
        val h = HANDLE / 2
        for ((x, y) in listOf(f.left to f.top, f.right to f.top, f.left to f.bottom, f.right to f.bottom)) {
            c.drawRect(x - h, y - h, x + h, y + h, handleFill)
            c.drawRect(x - h, y - h, x + h, y + h, overlayPaint)
        }
        c.drawCircle(f.centerX(), f.top, h, handleFill)
        c.drawCircle(f.centerX(), f.top, h, overlayPaint)
        c.drawArc(f.centerX() - h / 2, f.top - h / 2, f.centerX() + h / 2, f.top + h / 2, -60f, 300f, false, overlayPaint)
    }

    private fun lasso(e: MotionEvent): Boolean {
        val c = canvas ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (selection.isNotEmpty() && startDrag(e.x, e.y)) return true
                clearSelection()
                lassoPts = arrayListOf(e.x, e.y)
                lassoDist = 0f
                pending.setEmpty()
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                if (drag != Drag.NONE) {
                    updateDrag(e.x, e.y, e.actionMasked == MotionEvent.ACTION_UP)
                    if (e.actionMasked == MotionEvent.ACTION_UP) endDrag()
                    return true
                }
                val pts = lassoPts ?: return true
                for (h in 0 until e.historySize) lassoAdd(c, pts, e.getHistoricalX(h), e.getHistoricalY(h))
                lassoAdd(c, pts, e.x, e.y)
                flushLive()
                if (e.actionMasked == MotionEvent.ACTION_UP) endLasso(pts, e.x, e.y)
            }
            MotionEvent.ACTION_CANCEL -> { lassoPts = null; drag = Drag.NONE; hidden.clear(); extra.clear(); renderAll(); invalidate() }
        }
        return true
    }

    /** Dotted trail like NOTE: draws 8 px dashes with 8 px gaps along the path. */
    private fun lassoAdd(c: Canvas, pts: ArrayList<Float>, x: Float, y: Float) {
        val lx = pts[pts.size - 2]; val ly = pts[pts.size - 1]
        val d = Math.hypot((x - lx).toDouble(), (y - ly).toDouble()).toFloat()
        if (d < 1f) return
        if ((lassoDist % 16f) < 8f) {
            overlayPaint.strokeWidth = 3f
            c.drawLine(lx, ly, x, y, overlayPaint)
            overlayPaint.strokeWidth = 2f
            pending.union(minOf(lx, x).toInt() - 3, minOf(ly, y).toInt() - 3, maxOf(lx, x).toInt() + 4, maxOf(ly, y).toInt() + 4)
        }
        lassoDist += d
        pts.add(x); pts.add(y)
    }

    private fun endLasso(pts: ArrayList<Float>, x: Float, y: Float) {
        lassoPts = null
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        val poly = FloatArray(pts.size)
        for (i in pts.indices step 2) {
            minX = minOf(minX, pts[i]); maxX = maxOf(maxX, pts[i]); minY = minOf(minY, pts[i + 1]); maxY = maxOf(maxY, pts[i + 1])
            poly[i] = viewport.toWorldX(pts[i]); poly[i + 1] = viewport.toWorldY(pts[i + 1])
        }
        val trail = Rect(minX.toInt() - 4, minY.toInt() - 4, maxX.toInt() + 5, maxY.toInt() + 5)
        if (lassoDist < TAP_PATH) {
            updateRegion(trail)
            if (canPaste) onPasteOffer?.invoke(x, y)
            return
        }
        val world = Box(viewport.toWorldX(minX), viewport.toWorldY(minY), viewport.toWorldX(maxX), viewport.toWorldY(maxY))
        val ids = doc.index.query(world).filter { Geometry.lassoed(it, poly) }.map { it.id }
        updateRegion(trail) // wipe the dotted trail
        if (ids.isNotEmpty()) select(ids)
    }

    /** Pen down on a selection: picks move, scale (corner) or rotate (top handle). False if outside. */
    private fun startDrag(x: Float, y: Float): Boolean {
        val f = selectionFrame()
        val h = HANDLE / 2 + 8
        fun near(px: Float, py: Float) = Math.abs(x - px) <= h && Math.abs(y - py) <= h
        val corners = listOf(f.left to f.top, f.right to f.top, f.left to f.bottom, f.right to f.bottom)
        val opposite = listOf(f.right to f.bottom, f.left to f.bottom, f.right to f.top, f.left to f.top)
        drag = when {
            near(f.centerX(), f.top) -> Drag.ROTATE
            corners.indexOfFirst { near(it.first, it.second) }.let { i -> if (i >= 0) { scaleAnchorX = opposite[i].first; scaleAnchorY = opposite[i].second; true } else false } -> Drag.SCALE
            f.contains(x, y) -> Drag.MOVE
            else -> Drag.NONE
        }
        if (drag == Drag.NONE) return false
        dragStartX = x; dragStartY = y
        dragMatrix.reset()
        dragBox = selectionBox()
        dragDirty = selectionScreenRect()
        hidden.clear(); hidden.addAll(selection)
        extra.clear(); extra.addAll(selected())
        lastDragRender = 0L
        onSelectionChanged?.invoke(null) // hide the action bar while dragging
        return true
    }

    /** Builds the screen-space transform for the drag, re-renders at most every [DRAG_FRAME_MS]. */
    private fun updateDrag(x: Float, y: Float, force: Boolean) {
        dragMatrix.reset()
        when (drag) {
            Drag.MOVE -> dragMatrix.setTranslate(x - dragStartX, y - dragStartY)
            Drag.SCALE -> {
                val d0 = Math.hypot((dragStartX - scaleAnchorX).toDouble(), (dragStartY - scaleAnchorY).toDouble())
                val d1 = Math.hypot((x - scaleAnchorX).toDouble(), (y - scaleAnchorY).toDouble())
                val k = (d1 / maxOf(d0, 1.0)).toFloat().coerceIn(0.05f, 20f)
                dragMatrix.setScale(k, k, scaleAnchorX, scaleAnchorY)
            }
            Drag.ROTATE -> {
                val f = selectionFrame(); val cx = f.centerX(); val cy = f.centerY()
                val a0 = Math.atan2((dragStartY - cy).toDouble(), (dragStartX - cx).toDouble())
                val a1 = Math.atan2((y - cy).toDouble(), (x - cx).toDouble())
                dragMatrix.setRotate(Math.toDegrees(a1 - a0).toFloat(), cx, cy)
            }
            Drag.NONE -> return
        }
        val now = System.currentTimeMillis()
        if (!force && now - lastDragRender < DRAG_FRAME_MS) return
        lastDragRender = now
        extra.clear(); extra.addAll(selected().map { transformed(it, it.id, dragMatrix) })
        val before = dragDirty
        var b = Box.EMPTY
        for (s in extra) b = b.union(s.bounds)
        dragBox = b
        val after = selectionScreenRect()
        val dirty = Rect(before).apply { union(after) }
        dragDirty = after
        updateRegion(dirty)
    }

    private fun endDrag() {
        val originals = selected()
        val moved = originals.map { transformed(it, doc.nextId(), dragMatrix) }
        drag = Drag.NONE
        hidden.clear(); extra.clear()
        if (!dragMatrix.isIdentity) {
            doc.apply(Change(originals, moved))
            selection = moved.map { it.id }
        }
        val r = Rect(dragDirty).apply { union(selectionScreenRect()) }
        // Drag frames leave ghosts only a full refresh clears (even a drag that ends where it started).
        updateRegion(r, flash = lastDragRender != 0L)
        onSelectionChanged?.invoke(selectionScreenRect())
    }

    /** Applies a screen-space matrix to a stroke via world <-> screen; widths scale with the transform. */
    private fun transformed(s: Stroke, id: Long, m: Matrix): Stroke {
        val n = s.size
        val pts = FloatArray(n * 2)
        for (i in 0 until n) { pts[i * 2] = viewport.toScreenX(s.x(i)); pts[i * 2 + 1] = viewport.toScreenY(s.y(i)) }
        m.mapPoints(pts)
        val out = FloatArray(n * 3)
        for (i in 0 until n) { out[i * 3] = viewport.toWorldX(pts[i * 2]); out[i * 3 + 1] = viewport.toWorldY(pts[i * 2 + 1]); out[i * 3 + 2] = s.p(i) }
        val k = m.mapRadius(1f)
        return Stroke(id, s.style.copy(width = s.style.width * k), out, s.image)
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
        private const val ENGINE_SYNC_DELAY_MS = 120L
        private const val DUPLICATE_OFFSET = 40f
        private const val HANDLE = 44f
        private const val BOX_PAD = 10f
        private const val DRAG_FRAME_MS = 60
        private const val HOLD_MS = 1000L // as NOTE
        private const val HOLD_SLOP = 12.0 // 1 mm: a resting hand still trembles
        private const val TAP_PATH = 24f
        private const val RETRY_MS = 40L
        private const val FULL_REFRESH_DELAY_MS = 150L
    }
}
