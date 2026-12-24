// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import com.thoughtasylum.spacedout.R
import com.thoughtasylum.spacedout.core.EraserMode
import com.thoughtasylum.spacedout.core.PenType
import com.thoughtasylum.spacedout.core.Presets
import com.thoughtasylum.spacedout.core.ShapeKind
import com.thoughtasylum.spacedout.core.Style
import com.thoughtasylum.spacedout.core.Tool
import com.thoughtasylum.spacedout.core.Units
import java.util.Locale

enum class Edge { LEFT, RIGHT, TOP, BOTTOM; val vertical: Boolean get() = this == LEFT || this == RIGHT }

enum class Open { PEN, ERASER, SETTINGS, EXPORT, IMAGE, STICKER, SHAPES }

class MoreEntry(val icon: Ic, val name: String, val run: () -> Unit)

/** Sizes are specified in Manta pixels (density 1.875) and scaled on other displays. */
internal fun Context.u(v: Float): Float = v * resources.displayMetrics.density / 1.875f
internal fun Context.ui(v: Float): Int = u(v).toInt()

internal fun mmLabel(units: Float): String = String.format(Locale.US, "%.1f", Units.toMm(units))

/** One toolbar button: icon, optional size label, selection outline, popup triangle. No pressed state (e-ink). */
class Cell(ctx: Context) : View(ctx) {
    var label: String? = null
        set(v) { if (field != v) { field = v; invalidate() } }
    var isOn = false
        set(v) { if (field != v) { field = v; invalidate() } }
    var hint = false
    var iconSize = 60f
    private var ic: Ic? = null
    private var icon: Drawable? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tri = Path()

    init { isClickable = true }

    fun setIcon(res: Int) = setIcon(Ic(null, res))

    fun setIcon(i: Ic) {
        if (i == ic) return
        ic = i
        icon = i.drawable(context)
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val u = context.u(1f)
        p.color = Color.BLACK
        if (isOn) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 3 * u
            c.drawRoundRect(1.5f * u, 1.5f * u, w - 1.5f * u, h - 1.5f * u, 10 * u, 10 * u, p)
        }
        p.style = Paint.Style.FILL
        icon?.let {
            val s = (iconSize * u).toInt()
            val cx = (w / 2).toInt()
            val cy = (if (label != null) h / 2 - 8 * u else h / 2).toInt()
            drawFit(it, c, cx.toFloat(), cy.toFloat(), s.toFloat())
        }
        label?.let {
            p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 18 * u; p.textAlign = Paint.Align.CENTER
            c.drawText(it, w / 2, h - 10 * u, p)
        }
        if (hint) {
            tri.reset()
            tri.moveTo(w - 4 * u, h - 4 * u); tri.lineTo(w - 18 * u, h - 4 * u); tri.lineTo(w - 4 * u, h - 18 * u); tri.close()
            c.drawPath(tri, p)
        }
    }
}

private class Sep(ctx: Context, private val vertical: Boolean) : View(ctx) {
    private val p = Paint().apply { color = Color.BLACK; strokeWidth = ctx.u(2f) }
    override fun onDraw(c: Canvas) {
        val u = context.u(1f)
        if (vertical) c.drawLine((width - 60 * u) / 2, height / 2f, (width + 60 * u) / 2, height / 2f, p)
        else c.drawLine(width / 2f, (height - 60 * u) / 2, width / 2f, (height + 60 * u) / 2, p)
    }
}

private class Item(
    val name: String,
    val icon: () -> Ic,
    val label: () -> String? = { null },
    val hint: Boolean = false,
    val on: () -> Boolean = { false },
    val tap: (Cell) -> Unit,
)

/** The tool bar. LEFT/RIGHT: a column; TOP/BOTTOM: a row. Items that do not fit move into a "more" cell. */
class ToolbarView(ctx: Context, private val canvas: CanvasView, private val prefs: Prefs) : LinearLayout(ctx) {
    var edge: Edge = prefs.edge
        set(v) { field = v; rebuild() }
    var onOpen: ((Open, View) -> Unit)? = null
    var onMore: ((List<MoreEntry>, View) -> Unit)? = null
    var onCollapse: (() -> Unit)? = null
    /** Back to the file list (NOTE has the same entry at the top of its bar). */
    var onFiles: (() -> Unit)? = null

    val slots: MutableList<Style> = prefs.slots()
    var active: Int = prefs.activeSlot
        private set
    val eraserIndex: Int get() = prefs.eraserIndex
    val eraserMode: EraserMode get() = canvas.eraserMode

    private var cells = listOf<Pair<Cell, Item>>()
    private var lastLen = -1

    private val groups: List<List<Item>> = listOf(
        listOf(Item("Files", { Ic("ic_to_folder_svg", R.drawable.ic_lib_folder) }) { onFiles?.invoke() }),
        List(3) { pen(it) },
        listOf(
            Item("Eraser", { if (canvas.eraserMode == EraserMode.STROKE) Ic("ic_stroke_eraser_svg", R.drawable.ic_eraser) else Ic("ic_regular_eraser_svg", R.drawable.ic_eraser) }, hint = true, on = { canvas.tool == Tool.ERASER }) { c ->
                if (canvas.tool == Tool.ERASER) onOpen?.invoke(Open.ERASER, c) else pick(Tool.ERASER)
            },
            Item("Lasso", { Ic("ic_region_svg", R.drawable.ic_lasso) }, on = { canvas.tool == Tool.LASSO }) { pick(Tool.LASSO) },
        ),
        listOf(
            Item("Undo", { if (canvas.doc.canUndo) Ic("ic_undo_svg", R.drawable.ic_undo) else Ic("ic_undo_un_clickable_svg", R.drawable.ic_undo_disabled) }) { canvas.undo(); refresh() },
            Item("Redo", { if (canvas.doc.canRedo) Ic("ic_redo_svg", R.drawable.ic_redo) else Ic("ic_redo_un_clickable_svg", R.drawable.ic_redo_disabled) }) { canvas.redo(); refresh() },
        ),
        listOf(
            Item("Sticker", { Ic(null, R.drawable.ic_sticker) }) { c -> onOpen?.invoke(Open.STICKER, c) },
            Item("Image", { Ic(null, R.drawable.ic_image) }) { c -> onOpen?.invoke(Open.IMAGE, c) },
            Item("Shapes", { Ic(null, R.drawable.ic_shapes) }, hint = true, on = { canvas.tool == Tool.SHAPE }) { c ->
                if (canvas.tool == Tool.SHAPE) onOpen?.invoke(Open.SHAPES, c) else pick(Tool.SHAPE)
            },
        ),
        listOf(
            Item("Fit", { Ic("ic_full_screen_svg", R.drawable.ic_fit) }) { canvas.fitAll(prefs.fitClear) },
            Item("Export", { Ic("ic_export_svg", R.drawable.ic_export) }, hint = true) { c -> onOpen?.invoke(Open.EXPORT, c) },
        ),
        listOf(Item("Settings", { Ic("ic_pen_setting_svg", R.drawable.ic_settings) }, hint = true) { c -> onOpen?.invoke(Open.SETTINGS, c) }),
    )

    init {
        setBackgroundColor(Color.WHITE); isClickable = true
        rebuild()
    }

    private fun pen(i: Int) = Item("Pen ${i + 1}", { penIc(slots[i].pen, slots[i].gray) }, { mmLabel(slots[i].width) }, true,
        { canvas.tool == Tool.PEN && active == i }) { c ->
        if (canvas.tool == Tool.PEN && active == i) onOpen?.invoke(Open.PEN, c)
        else { active = i; prefs.activeSlot = i; canvas.style = slots[i]; pick(Tool.PEN) }
    }

    /** Chooses [k] (from the shapes popup) and switches to the shape tool. */
    fun setShape(k: ShapeKind) { prefs.shape = k; prefs.shapeCategory = k.category; canvas.shape = k; pick(Tool.SHAPE) }

    private fun pick(t: Tool) { canvas.tool = t; refresh() }

    /** Applies the stored tool settings to the canvas (call once after creating the canvas). */
    fun restore() {
        canvas.eraserMode = prefs.eraserMode
        canvas.eraserRadius = Units.mm(Presets.ERASER_MM[prefs.eraserIndex])
        canvas.style = slots[active]
        canvas.shape = prefs.shape
        canvas.smartLine = prefs.smartLine
        canvas.snapLine = prefs.snapLine
        canvas.tool = Tool.PEN
        refresh()
    }

    fun updateSlot(i: Int, s: Style) {
        slots[i] = s
        prefs.saveSlot(i, s)
        if (i == active) canvas.style = s
        refresh()
    }

    fun setEraser(mode: EraserMode, index: Int) {
        prefs.eraserMode = mode; prefs.eraserIndex = index
        canvas.eraserMode = mode
        canvas.eraserRadius = Units.mm(Presets.ERASER_MM[index])
    }

    val smartLine: Boolean get() = canvas.smartLine
    val snapLine: Boolean get() = canvas.snapLine
    fun setLines(smart: Boolean, snap: Boolean) {
        prefs.smartLine = smart; prefs.snapLine = snap
        canvas.smartLine = smart; canvas.snapLine = snap
    }

    fun refresh() {
        for ((c, it) in cells) { c.setIcon(it.icon()); c.label = it.label(); c.isOn = it.on() }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        val len = if (edge.vertical) h else w
        if (len != lastLen) { lastLen = len; post { rebuild() } }
    }

    private fun rebuild() {
        removeAllViews()
        val vertical = edge.vertical
        orientation = if (vertical) VERTICAL else HORIZONTAL
        gravity = if (vertical) Gravity.CENTER_HORIZONTAL else Gravity.CENTER_VERTICAL
        val len = if (vertical) height else width
        lastLen = len
        val cell = ui(122f); val sep = ui(22f); val bar = ui(122f)
        val flat = groups.flatMapIndexed { gi, g -> g.mapIndexed { i, it -> it to (i == 0 && gi > 0) } }
        fun count(budget: Int): Int {
            var used = 0; var n = 0
            for ((_, first) in flat) {
                val c = cell + if (first) sep else 0
                if (used + c > budget) break
                used += c; n++
            }
            return n
        }
        val collapseLen = if (vertical) bar else 0
        var n = if (len <= 0) flat.size else count(len - collapseLen)
        if (n < flat.size) n = count(len - collapseLen - cell)
        fun lp(w: Int, h: Int) = LayoutParams(w, h)
        val made = ArrayList<Pair<Cell, Item>>()
        for ((it, first) in flat.take(n)) {
            if (first) addView(Sep(context, vertical), if (vertical) lp(bar, sep) else lp(sep, bar))
            val c = Cell(context).apply { hint = it.hint; contentDescription = it.name }
            c.setOnClickListener { _ -> it.tap(c) }
            addView(c, lp(cell, cell))
            made.add(c to it)
        }
        cells = made
        addView(View(context), if (vertical) LayoutParams(1, 0, 1f) else LayoutParams(0, 1, 1f))
        if (n < flat.size) {
            val more = Cell(context).apply { setIcon(Ic("ic_more_svg", R.drawable.ic_more)); contentDescription = "More" }
            val hidden = flat.drop(n).map { it.first }
            more.setOnClickListener {
                onMore?.invoke(hidden.map { h -> MoreEntry(h.icon(), h.name) { h.tap(more) } }, more)
            }
            addView(more, lp(cell, cell))
        }
        if (vertical) {
            val c = Cell(context).apply {
                setIcon(if (edge == Edge.RIGHT) R.drawable.ic_expand else R.drawable.ic_collapse)
                contentDescription = "Collapse"
            }
            c.setOnClickListener { onCollapse?.invoke() }
            addView(c, lp(bar, bar))
        }
        refresh()
    }
}

internal fun View.ui(v: Float): Int = context.ui(v)
