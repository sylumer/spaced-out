// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Environment
import android.os.Handler
import java.io.File
import android.os.Looper
import android.text.StaticLayout
import android.util.TypedValue
import android.widget.Toast
import com.thoughtasylum.spacedout.export.ExportArea
import com.thoughtasylum.spacedout.export.ExportFormat
import com.thoughtasylum.spacedout.export.Exporter
import com.thoughtasylum.spacedout.store.Library
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.thoughtasylum.spacedout.R
import com.thoughtasylum.spacedout.core.EraserMode
import com.thoughtasylum.spacedout.core.PenType
import com.thoughtasylum.spacedout.core.Presets
import com.thoughtasylum.spacedout.core.ShapeCategory
import com.thoughtasylum.spacedout.core.ShapeKind
import com.thoughtasylum.spacedout.core.outline
import com.thoughtasylum.spacedout.core.Units
import com.thoughtasylum.spacedout.render.readSticker
import com.thoughtasylum.spacedout.render.render
import com.thoughtasylum.spacedout.render.stickerEntries
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

// ---------------------------------------------------------------- shared pieces

internal fun Context.label(s: String, size: Float = 30f, bold: Boolean = true) = TextView(this).apply {
    text = s; setTextColor(Color.BLACK)
    typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    setTextSize(TypedValue.COMPLEX_UNIT_PX, u(size)); includeFontPadding = false
}

private fun Context.box(on: Boolean) = GradientDrawable().apply {
    setColor(Color.WHITE); cornerRadius = u(10f)
    if (on) setStroke(ui(4f), Color.BLACK) else setStroke(ui(1.5f), Color.BLACK, u(2f), u(4f))
}

/** White rounded card with a black border. Swallows touches so the layer behind does not close. */
class Card(ctx: Context, widthU: Float = 680f) : LinearLayout(ctx) {
    val widthPx = ctx.ui(widthU)
    init {
        orientation = VERTICAL; isClickable = true
        background = GradientDrawable().apply { setColor(Color.WHITE); setStroke(ui(1.5f), Color.BLACK); cornerRadius = ctx.u(12f) }
    }
}

private class Rule(ctx: Context, private val dotted: Boolean) : View(ctx) {
    private val p = Paint().apply {
        color = if (dotted) Color.BLACK else Color.GRAY
        strokeWidth = ctx.u(if (dotted) 1.5f else 1.5f)
        if (dotted) pathEffect = DashPathEffect(floatArrayOf(ctx.u(2f), ctx.u(4f)), 0f)
    }
    override fun onDraw(c: Canvas) { c.drawLine(0f, height / 2f, width.toFloat(), height / 2f, p) }
}

private fun Card.rule(dotted: Boolean) {
    val m = if (dotted) ui(64f) else 0
    addView(Rule(context, dotted), LinearLayout.LayoutParams(MATCH, ui(3f)).apply { leftMargin = m; rightMargin = m; topMargin = ui(if (dotted) 14f else 0f); bottomMargin = ui(if (dotted) 14f else 0f) })
}

/** [button]: an icon at one end of the title, with its description and action. */
private fun Card.title(s: String, button: Ic? = null, side: Int = Gravity.END, about: String = "", onButton: () -> Unit = {}) {
    val f = FrameLayout(context)
    f.addView(context.label(s, 34f).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(MATCH, MATCH))
    if (button != null) f.addView(smallIcon(context, button, onButton).apply { iconSize = 48f; contentDescription = about },
        FrameLayout.LayoutParams(ui(128f), MATCH, side))
    addView(f, LinearLayout.LayoutParams(MATCH, ui(104f)))
    rule(false)
}

private fun Card.heading(s: String) {
    addView(context.label(s), LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = ui(50f); topMargin = ui(34f); bottomMargin = ui(18f) })
}

/** Equal-width cells in a row, each child centred. */
private fun Card.row(items: List<View>, h: Int, w: Int = WRAP, bottom: Float = 20f) {
    val r = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; setPadding(ui(30f), 0, ui(30f), 0) }
    for (v in items) r.addView(FrameLayout(context).apply { addView(v, FrameLayout.LayoutParams(w, h, Gravity.CENTER)) }, LinearLayout.LayoutParams(0, WRAP, 1f))
    addView(r, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = ui(bottom) })
}

// Not clickable itself: a tap goes to its own listener if it has one, or else to the cell around it.
private class Circle(ctx: Context, private val on: Boolean, private val draw: (Canvas, Float, Float, Float) -> Unit) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.BLACK }
    override fun onDraw(c: Canvas) {
        val u = context.u(1f); val cx = width / 2f; val cy = height / 2f; val r = minOf(width, height) / 2f
        draw(c, cx, cy, r - 12 * u)
        if (on) { p.pathEffect = null; p.strokeWidth = 5 * u }
        else { p.strokeWidth = 1.5f * u; p.pathEffect = DashPathEffect(floatArrayOf(2 * u, 4 * u), 0f) }
        c.drawCircle(cx, cy, r - 3 * u, p)
    }
}

private fun iconDraw(ctx: Context, ic: Ic): (Canvas, Float, Float, Float) -> Unit {
    val d = ic.drawable(ctx)
    val s = ctx.ui(56f).toFloat()
    return { c, cx, cy, _ -> drawFit(d, c, cx, cy, s) }
}

private fun smallIcon(ctx: Context, ic: Ic, onClick: () -> Unit) = Cell(ctx).apply {
    setIcon(ic); setOnClickListener { onClick() }
}

// ---------------------------------------------------------------- popup layer

/** Full-window layer that holds popup cards. A touch on the layer itself closes it and is consumed. */
class PopupLayer(ctx: Context) : FrameLayout(ctx) {
    init { visibility = INVISIBLE }
    val isOpen: Boolean get() = visibility == VISIBLE

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) close()
        return true
    }

    /** Told when a popup opens or closes (the pen engine must not ink under an open popup). */
    var onOpenChanged: ((Boolean) -> Unit)? = null

    fun close() { val was = isOpen; removeAllViews(); visibility = INVISIBLE; if (was) onOpenChanged?.invoke(false) }

    /** Shows [cards] stacked next to [anchor] (below/above/beside depending on [edge]), joined by short connectors. */
    fun show(anchor: View, edge: Edge, cards: List<Card>) {
        removeAllViews()
        visibility = VISIBLE
        onOpenChanged?.invoke(true)
        val link = ui(56f); val between = ui(40f); val margin = ui(16f)
        cards.forEach { it.measure(MeasureSpec.makeMeasureSpec(it.widthPx, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST)) }
        val a = IntArray(2); val l = IntArray(2)
        anchor.getLocationInWindow(a); getLocationInWindow(l)
        val ax = a[0] - l[0]; val ay = a[1] - l[1]; val aw = anchor.width; val ah = anchor.height
        val stack = cards.sumOf { it.measuredHeight } + between * (cards.size - 1)
        var top = when (edge) {
            Edge.LEFT, Edge.RIGHT -> ay
            Edge.TOP -> ay + ah + link
            Edge.BOTTOM -> ay - link - stack
        }
        top = top.coerceAtMost(height - stack - margin).coerceAtLeast(margin)
        var y = top
        var prevLeft = 0
        for ((i, c) in cards.withIndex()) {
            val w = c.widthPx; val h = c.measuredHeight
            val x = when (edge) {
                Edge.LEFT -> ax + aw + link
                Edge.RIGHT -> ax - link - w
                else -> ax + aw / 2 - w / 2
            }.coerceIn(margin, maxOf(margin, width - w - margin))
            addView(c, LayoutParams(w, LayoutParams.WRAP_CONTENT).apply { leftMargin = x; topMargin = y }) // grows if the card refills
            if (i > 0) addLink(false, prevLeft + ui(110f), y - between, between)
            val attach = if (edge == Edge.BOTTOM) cards.size - 1 else 0
            if (i == attach) when (edge) {
                Edge.LEFT -> addLink(true, ax + aw, ay + ah / 2 - ui(7f), link, x - (ax + aw))
                Edge.RIGHT -> addLink(true, x + w, ay + ah / 2 - ui(7f), ax - (x + w))
                Edge.TOP -> addLink(false, ax + aw / 2 - ui(7f), ay + ah, y - (ay + ah))
                Edge.BOTTOM -> addLink(false, ax + aw / 2 - ui(7f), y + h, ay - (y + h))
            }
            prevLeft = x
            y += h + between
        }
    }

    /** Line with a dot at each end. Horizontal: from x..x+len at row y; vertical: x column, y..y+len. */
    private fun addLink(horizontal: Boolean, x: Int, y: Int, len: Int, override: Int = -1) {
        val n = if (override >= 0) override else len
        if (n <= 0) return
        val t = ui(14f)
        addView(LinkView(context, horizontal), LayoutParams(if (horizontal) n else t, if (horizontal) t else n).apply { leftMargin = x; topMargin = y })
    }

    private class LinkView(ctx: Context, private val horizontal: Boolean) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; strokeWidth = ctx.u(2.5f) }
        override fun onDraw(c: Canvas) {
            val r = context.u(6f); val w = width.toFloat(); val h = height.toFloat()
            if (horizontal) {
                c.drawLine(r, h / 2, w - r, h / 2, p); c.drawCircle(r, h / 2, r, p); c.drawCircle(w - r, h / 2, r, p)
            } else {
                c.drawLine(w / 2, r, w / 2, h - r, p); c.drawCircle(w / 2, r, r, p); c.drawCircle(w / 2, h - r, r, p)
            }
        }
    }
}

// ---------------------------------------------------------------- pen popup

class PenPopup(private val ctx: Context, private val tb: ToolbarView, private val onPrefs: () -> Unit = {}) {
    private val slot = tb.active
    private val top = Card(ctx)
    private val bottom = Card(ctx)
    val cards: List<Card> = listOf(top, bottom)
    private val names = listOf("Fineliner", "Ballpoint", "Fountain Pen", "Marker", "Highlighter")
    private val grayNames = listOf("White", "Light Grey", "Dark Grey", "Black")

    init { fill() }

    private fun fill() {
        top.removeAllViews(); bottom.removeAllViews()
        val s = tb.slots[slot]
        val set = { n: com.thoughtasylum.spacedout.core.Style -> tb.updateSlot(slot, n); fill() }
        val circle = ctx.ui(100f)

        top.title("Pens", Ic("ic_perference_set_svg", R.drawable.ic_settings), about = "Pen preferences", onButton = onPrefs)
        top.heading(names[s.pen.id])
        top.row(PenType.entries.map { t ->
            Circle(ctx, t == s.pen, iconDraw(ctx, penIc(t))).apply { setOnClickListener { set(s.copy(pen = t)) } }
        }, circle, circle, 34f)

        val mm = Units.toMm(s.width)
        bottom.row(Presets.PEN_MM.map { m ->
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                addView(Circle(ctx, abs(mm - m) < 0.05f, iconDraw(ctx, penIc(s.pen, s.gray))), LinearLayout.LayoutParams(circle, circle))
                addView(ctx.label(String.format(java.util.Locale.US, "%.1f", m)).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = ctx.ui(8f) })
                setOnClickListener { set(s.copy(width = Units.mm(m))) }
            }
        }, WRAP, WRAP, 0f)
        (bottom.getChildAt(0).layoutParams as LinearLayout.LayoutParams).topMargin = ctx.ui(26f)
        bottom.rule(true)
        fun step(d: Float) {
            val n = ((mm + d) * 10).roundToInt() / 10f
            set(s.copy(width = Units.mm(n.coerceIn(Presets.PEN_MIN_MM, Presets.PEN_MAX_MM))))
        }
        val fine = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fine.addView(smallIcon(ctx, Ic("ic_pen_size_reduce_svg", R.drawable.ic_zoom_out)) { step(-Presets.PEN_STEP_MM) }, LinearLayout.LayoutParams(ctx.ui(80f), ctx.ui(80f)))
        fine.addView(Wave(ctx, s.width, s.gray), LinearLayout.LayoutParams(0, ctx.ui(80f), 1f))
        fine.addView(smallIcon(ctx, Ic("ic_pen_size_add_svg", R.drawable.ic_zoom_in)) { step(Presets.PEN_STEP_MM) }, LinearLayout.LayoutParams(ctx.ui(80f), ctx.ui(80f)))
        bottom.addView(fine, LinearLayout.LayoutParams(MATCH, WRAP).apply { leftMargin = ctx.ui(40f); rightMargin = ctx.ui(40f) })
        bottom.rule(true)

        val gi = Presets.GRAYS.indexOfFirst { it == s.gray }
        bottom.heading(if (gi >= 0) grayNames[gi] else "Custom")
        bottom.row(Presets.GRAYS.map { g ->
            Circle(ctx, g == s.gray) { c, cx, cy, r ->
                val f = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.rgb(g, g, g) }
                c.drawCircle(cx, cy, r + ctx.u(4f), f)
                if (g > 0xF0) { f.style = Paint.Style.STROKE; f.color = Color.GRAY; f.strokeWidth = ctx.u(2f); c.drawCircle(cx, cy, r + ctx.u(4f), f) }
            }.apply { setOnClickListener { set(s.copy(gray = g)) } }
        }, circle, circle, 6f)
        bottom.rule(true)
        bottom.addView(ctx.label("Restore Defaults", 32f).apply {
            gravity = Gravity.CENTER
            setOnClickListener { set(Presets.defaultSlots()[slot]) }
        }, LinearLayout.LayoutParams(MATCH, ctx.ui(100f)))
    }

    private class Wave(ctx: Context, private val w: Float, private val gray: Int) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = Color.rgb(gray, gray, gray)
        }
        override fun onDraw(c: Canvas) {
            val x0 = height * 0.3f; val x1 = width - height * 0.3f; val h = height.toFloat()
            p.strokeWidth = w.coerceIn(context.u(1f), h * 0.9f)
            val path = Path().apply {
                moveTo(x0, h * 0.4f)
                cubicTo(x0 + (x1 - x0) * 0.35f, h * 0.05f, x0 + (x1 - x0) * 0.65f, h * 0.95f, x1, h * 0.6f)
            }
            c.drawPath(path, p)
            if (gray > 0xF0) { p.color = Color.LTGRAY; p.strokeWidth = context.u(1f); c.drawPath(path, p); p.color = Color.rgb(gray, gray, gray) }
        }
    }
}

// ---------------------------------------------------------------- pen preferences

/** Switches for how the pens behave, opened from the Pens panel. */
class PenPrefsPopup(private val ctx: Context, private val tb: ToolbarView, private val onBack: () -> Unit) {
    private val card = Card(ctx, 760f)
    val cards: List<Card> = listOf(card)
    init { fill() }

    private fun fill() {
        card.removeAllViews()
        card.title("Pen Preferences", Ic(null, R.drawable.ic_lib_back), Gravity.START, "Back to Pens", onBack)
        val smart = tb.smartLine; val snap = tb.snapLine
        toggle(ctx, card, "Straighten lines", smart, true) { tb.setLines(!smart, snap); fill() }
        card.addView(ctx.label("Draw a line, then hold the pen still for a second. Keep holding to move its end.", 26f, false).apply { setLineSpacing(ctx.u(10f), 1f) },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { leftMargin = ctx.ui(50f); rightMargin = ctx.ui(50f); bottomMargin = ctx.ui(24f) })
        if (smart) { card.rule(true); toggle(ctx, card, "Snap level and upright", snap, false) { tb.setLines(true, !snap); fill() } }
        card.addView(View(ctx), LinearLayout.LayoutParams(1, ctx.ui(16f)))
    }
}

/** Adds a row to [card] with a name and a switch. */
private fun toggle(ctx: Context, card: Card, name: String, on: Boolean, bold: Boolean, tap: () -> Unit) {
    val r = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(ctx.ui(50f), 0, ctx.ui(50f), 0); setOnClickListener { tap() }
    }
    r.addView(ctx.label(name, 30f, bold), LinearLayout.LayoutParams(0, WRAP, 1f))
    r.addView(ctx.label(if (on) "ON" else "OFF", 28f, false), LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = ctx.ui(16f) })
    r.addView(Switch(ctx, on), LinearLayout.LayoutParams(ctx.ui(104f), ctx.ui(54f)))
    card.addView(r, LinearLayout.LayoutParams(MATCH, ctx.ui(110f)))
}

/** Black with the knob to the right when on, outlined with the knob to the left when off. */
private class Switch(ctx: Context, private val on: Boolean) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    override fun onDraw(c: Canvas) {
        val s = context.u(3f); val r = height / 2f
        p.style = if (on) Paint.Style.FILL else Paint.Style.STROKE; p.strokeWidth = s
        c.drawRoundRect(s, s, width - s, height - s, r, r, p)
        p.style = Paint.Style.FILL; p.color = if (on) Color.WHITE else Color.BLACK
        c.drawCircle(if (on) width - r else r, r, r - 4 * s, p)
        p.color = Color.BLACK
    }
}

// ---------------------------------------------------------------- eraser popup

class EraserPopup(private val ctx: Context, private val tb: ToolbarView) {
    private val card = Card(ctx)
    val cards: List<Card> = listOf(card)
    init { fill() }

    private fun opt(text: String, icon: android.graphics.drawable.Drawable, on: Boolean, click: () -> Unit) = ctx.label(text, 28f).apply {
        gravity = Gravity.CENTER; background = ctx.box(on)
        setPadding(ctx.ui(10f), ctx.ui(22f), ctx.ui(10f), ctx.ui(22f)); setOnClickListener { click() }
        val k = ctx.ui(56f); icon.setBounds(0, 0, k, k)
        setCompoundDrawables(null, icon, null, null); compoundDrawablePadding = ctx.ui(8f)
    }

    private fun fill() {
        card.removeAllViews()
        val mode = tb.eraserMode; val idx = tb.eraserIndex
        card.title("Eraser")
        val r = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val lp = { LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = ctx.ui(8f); rightMargin = ctx.ui(8f) } }
        r.addView(opt("Partial", Ic("ic_regular_eraser_svg", R.drawable.ic_eraser).drawable(ctx), mode == EraserMode.PARTIAL) { tb.setEraser(EraserMode.PARTIAL, idx); fill() }, lp())
        r.addView(opt("Whole stroke", Ic("ic_stroke_eraser_svg", R.drawable.ic_eraser).drawable(ctx), mode == EraserMode.STROKE) { tb.setEraser(EraserMode.STROKE, idx); fill() }, lp())
        card.addView(r, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(ctx.ui(40f), ctx.ui(30f), ctx.ui(40f), ctx.ui(16f)) })
        for (i in Presets.ERASER_MM.indices) {
            card.rule(true)
            card.addView(Preview(ctx, i, i == idx).apply { setOnClickListener { tb.setEraser(mode, i); fill() } },
                LinearLayout.LayoutParams(MATCH, ctx.ui(120f)).apply { leftMargin = ctx.ui(50f); rightMargin = ctx.ui(50f) })
        }
        card.addView(View(ctx), LinearLayout.LayoutParams(1, ctx.ui(30f)))
    }

    /** Outlined, tapered stroke, thicker for each eraser size. NOTE's own size icons look alike, so they aren't used. */
    private class Preview(ctx: Context, private val i: Int, private val on: Boolean) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.BLACK }
        init { isClickable = true }
        override fun onDraw(c: Canvas) {
            val u = context.u(1f); val w = width.toFloat(); val h = height.toFloat()
            val maxT = (10 + i * 18) * u; val n = 40
            val outline = Path()
            val pts = (0..n).map { k ->
                val t = k / n.toFloat()
                val cy = h / 2 + sin(t * 2 * PI).toFloat() * h * 0.12f
                val th = maxOf(1f, maxT * Math.pow(sin(t * PI), 0.6).toFloat())
                Triple(12 * u + t * (w - 24 * u), cy - th / 2, cy + th / 2)
            }
            pts.forEachIndexed { k, q -> if (k == 0) outline.moveTo(q.first, q.second) else outline.lineTo(q.first, q.second) }
            pts.asReversed().forEach { outline.lineTo(it.first, it.third) }
            outline.close()
            p.strokeWidth = 2 * u; c.drawPath(outline, p)
            if (on) { p.strokeWidth = 4 * u; c.drawRoundRect(RectF(2 * u, 2 * u, w - 2 * u, h - 2 * u), 10 * u, 10 * u, p) }
        }
    }
}

// ---------------------------------------------------------------- export popup

class ExportPopup(private val ctx: Context, private val canvas: CanvasView, private val prefs: Prefs, private val name: String, private val close: () -> Unit) {
    private val card = Card(ctx)
    val cards: List<Card> = listOf(card)
    private val hasSel = canvas.exportStrokes(ExportArea.SELECTION).first.isNotEmpty()
    private var fmt = ExportFormat.entries.getOrElse(prefs.exportFormat) { ExportFormat.PNG }
    private var area = ExportArea.entries.getOrElse(prefs.exportArea) { ExportArea.ALL }.let { if (it == ExportArea.SELECTION && !hasSel) ExportArea.ALL else it }
    init { fill() }

    private fun opt(text: String, on: Boolean, click: () -> Unit) = ctx.label(text, 28f).apply {
        gravity = Gravity.CENTER; background = ctx.box(on)
        setPadding(ctx.ui(8f), ctx.ui(22f), ctx.ui(8f), ctx.ui(22f)); setOnClickListener { click() }
    }

    private fun optRow(items: List<View>) {
        val r = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (v in items) r.addView(v, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = ctx.ui(6f); rightMargin = ctx.ui(6f) })
        card.addView(r, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(ctx.ui(40f), 0, ctx.ui(40f), ctx.ui(10f)) })
    }

    private fun fill() {
        card.removeAllViews()
        card.title("Export")
        card.heading("Format")
        optRow(ExportFormat.entries.map { f -> opt(f.name, f == fmt) { fmt = f; prefs.exportFormat = f.ordinal; fill() } })
        card.heading("Area")
        val areas = listOf(ExportArea.ALL to "Whole canvas", ExportArea.VIEW to "Current view") + if (hasSel) listOf(ExportArea.SELECTION to "Selection") else emptyList()
        optRow(areas.map { (a, t) -> opt(t, a == area) { area = a; prefs.exportArea = a.ordinal; fill() } })
        card.rule(true)
        card.addView(ctx.label("Export", 32f).apply {
            gravity = Gravity.CENTER; setOnClickListener { run() }
        }, LinearLayout.LayoutParams(MATCH, ctx.ui(100f)))
    }

    private fun run() {
        close()
        val (strokes, box) = canvas.exportStrokes(area)
        if (strokes.isEmpty() || box.isEmpty) { Toast.makeText(ctx, "Nothing to export", Toast.LENGTH_SHORT).show(); return }
        val f = fmt
        val app = ctx.applicationContext
        val main = Handler(Looper.getMainLooper())
        EXEC.execute {
            val msg = try {
                val dir = Library.exportDir(app)
                val out = Exporter.target(dir, name, f.ext)
                when (f) {
                    ExportFormat.PNG -> Exporter.png(strokes, box, out)
                    ExportFormat.PDF -> Exporter.pdf(strokes, box, out)
                    ExportFormat.SVG -> Exporter.svg(strokes, box, out)
                }
                "Saved to " + if (Library.granted(app)) "EXPORT/SpacedOut/${out.name}" else out.absolutePath
            } catch (e: Throwable) { "Export failed: ${e.message}" }
            main.post { Toast.makeText(app, msg, Toast.LENGTH_LONG).show() }
        }
    }

    private companion object { val EXEC: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newSingleThreadExecutor() }
}

// ---------------------------------------------------------------- insert popups

private val IMAGE_EXT = setOf("png", "jpg", "jpeg", "webp")

/** Paged (no scrolling, e-ink) browser of folders and images under /sdcard, in the popup style. */
class ImagePickerPopup(private val ctx: Context, start: File, private val onPick: (File) -> Unit) {
    private val card = Card(ctx, 760f)
    val cards: List<Card> = listOf(card)
    private val sdRoot = Environment.getExternalStorageDirectory()
    private var dir = start
    private var page = 0

    init { fill() }

    private fun fill() {
        card.removeAllViews()
        val all = dir.listFiles().orEmpty().filter { !it.name.startsWith(".") }
        val items = all.filter { it.isDirectory }.sortedBy { it.name.lowercase() } +
            all.filter { it.isFile && it.extension.lowercase() in IMAGE_EXT }.sortedBy { it.name.lowercase() }
        val per = 7
        val pages = maxOf(1, (items.size + per - 1) / per)
        page = page.coerceIn(0, pages - 1)
        card.title(if (dir == sdRoot) "Image" else dir.name)
        for (f in items.drop(page * per).take(per)) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(ctx.ui(40f), 0, ctx.ui(40f), 0)
                if (f.isDirectory) addView(ImageView(ctx).apply { setImageDrawable(Ic(null, R.drawable.ic_lib_folder).drawable(ctx)) }, LinearLayout.LayoutParams(ctx.ui(56f), ctx.ui(56f)).apply { rightMargin = ctx.ui(24f) })
                addView(ctx.label(f.name, 28f, false).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE }, LinearLayout.LayoutParams(0, WRAP, 1f))
                setOnClickListener { if (f.isDirectory) { dir = f; page = 0; fill() } else onPick(f) }
            }
            card.addView(row, LinearLayout.LayoutParams(MATCH, ctx.ui(100f)))
            card.rule(true)
        }
        if (items.isEmpty()) card.addView(ctx.label("No images", 28f, false).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(MATCH, ctx.ui(100f)))
        val nav = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val s = ctx.ui(90f)
        nav.addView(smallIcon(ctx, Ic(null, R.drawable.ic_lib_back)) { if (dir != sdRoot) { dir = dir.parentFile ?: sdRoot; page = 0; fill() } }.apply { visibility = if (dir == sdRoot) View.INVISIBLE else View.VISIBLE }, LinearLayout.LayoutParams(s, s))
        nav.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        nav.addView(smallIcon(ctx, Ic(null, R.drawable.ic_lib_prev)) { page--; fill() }.apply { visibility = if (page > 0) View.VISIBLE else View.INVISIBLE }, LinearLayout.LayoutParams(s, s))
        nav.addView(ctx.label("${page + 1} / $pages", 28f, false), LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = ctx.ui(20f); rightMargin = ctx.ui(20f) })
        nav.addView(smallIcon(ctx, Ic(null, R.drawable.ic_lib_next)) { page++; fill() }.apply { visibility = if (page < pages - 1) View.VISIBLE else View.INVISIBLE }, LinearLayout.LayoutParams(s, s))
        nav.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        nav.addView(View(ctx), LinearLayout.LayoutParams(s, s))
        card.addView(nav, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(ctx.ui(20f), ctx.ui(10f), ctx.ui(20f), ctx.ui(10f)) })
    }
}

/** Paged (no scrolling, e-ink) sticker browser: list of packs, then a grid of the sticker thumbnails in one pack. */
class StickerPopup(private val ctx: Context, private val packs: List<File>, private var pack: File?,
                   private val onPack: (File) -> Unit, private val onPick: (File, String) -> Unit) {
    private val card = Card(ctx, 760f)
    val cards: List<Card> = listOf(card)
    private var names = emptyList<String>()
    private val thumbs = HashMap<String, Bitmap>()
    private var page = 0

    init { pack?.let { open(it) } ?: fill() }

    private fun open(p: File) {
        pack = p; page = 0; thumbs.clear()
        names = try { stickerEntries(p) } catch (e: Exception) { Toast.makeText(ctx, "Can't open pack", Toast.LENGTH_SHORT).show(); pack = null; emptyList() }
        if (pack != null) onPack(p)
        fill()
    }

    private fun fill() {
        card.removeAllViews()
        val p = pack
        val cols = 3; val per = cols * 4
        val count = if (p == null) packs.size else names.size
        val pages = maxOf(1, (count + (if (p == null) 7 else per) - 1) / (if (p == null) 7 else per))
        page = page.coerceIn(0, pages - 1)
        card.title(p?.nameWithoutExtension ?: "Sticker")
        if (p == null) {
            for (f in packs.drop(page * 7).take(7)) {
                card.addView(ctx.label(f.nameWithoutExtension, 28f, false).apply {
                    maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                    setPadding(ctx.ui(40f), 0, ctx.ui(40f), 0); gravity = Gravity.CENTER_VERTICAL
                    setOnClickListener { open(f) }
                }, LinearLayout.LayoutParams(MATCH, ctx.ui(100f)))
                card.rule(true)
            }
            if (packs.isEmpty()) card.addView(ctx.label("No sticker packs", 28f, false).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(MATCH, ctx.ui(100f)))
        } else {
            val shown = names.drop(page * per).take(per)
            for (r in 0 until 4) {
                val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(ctx.ui(20f), 0, ctx.ui(20f), 0) }
                for (c in 0 until cols) {
                    val n = shown.getOrNull(r * cols + c)
                    val cell = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(ctx.ui(10f), ctx.ui(10f), ctx.ui(10f), ctx.ui(10f)) }
                    if (n != null) {
                        val box = ctx.ui(190f)
                        val iv = ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
                        cell.addView(iv, LinearLayout.LayoutParams(box, box))
                        cell.addView(ctx.label(n.substringAfterLast('/').removeSuffix(".sticker"), 22f, false).apply {
                            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE; gravity = Gravity.CENTER
                        }, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.ui(6f) })
                        cell.setOnClickListener { onPick(p, n) }
                        thumb(p, n, iv, box)
                    } else cell.visibility = View.INVISIBLE
                    row.addView(cell, LinearLayout.LayoutParams(0, WRAP, 1f))
                }
                card.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
            }
        }
        val nav = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val s = ctx.ui(90f)
        nav.addView(smallIcon(ctx, Ic(null, R.drawable.ic_lib_back)) { pack = null; page = 0; thumbs.clear(); fill() }.apply { visibility = if (p == null) View.INVISIBLE else View.VISIBLE }, LinearLayout.LayoutParams(s, s))
        nav.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        nav.addView(smallIcon(ctx, Ic(null, R.drawable.ic_lib_prev)) { page--; fill() }.apply { visibility = if (page > 0) View.VISIBLE else View.INVISIBLE }, LinearLayout.LayoutParams(s, s))
        nav.addView(ctx.label("${page + 1} / $pages", 28f, false), LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = ctx.ui(20f); rightMargin = ctx.ui(20f) })
        nav.addView(smallIcon(ctx, Ic(null, R.drawable.ic_lib_next)) { page++; fill() }.apply { visibility = if (page < pages - 1) View.VISIBLE else View.INVISIBLE }, LinearLayout.LayoutParams(s, s))
        nav.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        nav.addView(View(ctx), LinearLayout.LayoutParams(s, s))
        card.addView(nav, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(ctx.ui(20f), ctx.ui(10f), ctx.ui(20f), ctx.ui(10f)) })
    }

    /** Thumbnails are cached per open pack and rendered off the UI thread. */
    private fun thumb(p: File, name: String, iv: ImageView, box: Int) {
        thumbs[name]?.let { iv.setImageBitmap(it); return }
        EXEC.execute {
            val b = try { readSticker(p, name).let { it.render(box.toFloat() / maxOf(it.width, it.height)) } } catch (e: Exception) { null }
            if (b != null) iv.post { if (pack == p) { thumbs[name] = b; iv.setImageBitmap(b) } }
        }
    }

    private companion object { val EXEC: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newSingleThreadExecutor() }
}

// ---------------------------------------------------------------- shapes popup

/** Category toggles on top, a paged grid of that category's shapes below (two stacked cards like the pen popup). */
class ShapesPopup(private val ctx: Context, private val prefs: Prefs, private val onPick: (ShapeKind) -> Unit) {
    private val top = Card(ctx, 760f)
    private val grid = Card(ctx, 760f)
    val cards: List<Card> = listOf(top, grid)
    private var cat = prefs.shapeCategory
    private var page = ShapeKind.entries.filter { it.category == cat }.indexOf(prefs.shape).coerceAtLeast(0) / PER

    init { fill() }

    private fun fill() {
        top.removeAllViews(); grid.removeAllViews()
        top.title("Shapes")
        val tabs = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (c in ShapeCategory.entries) {
            tabs.addView(ctx.label(c.label, 28f).apply {
                gravity = Gravity.CENTER; background = ctx.box(c == cat)
                setPadding(0, ctx.ui(24f), 0, ctx.ui(24f))
                setOnClickListener { cat = c; prefs.shapeCategory = c; page = 0; fill() }
            }, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = ctx.ui(6f); rightMargin = ctx.ui(6f) })
        }
        top.addView(tabs, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(ctx.ui(40f), ctx.ui(30f), ctx.ui(40f), ctx.ui(30f)) })

        val kinds = ShapeKind.entries.filter { it.category == cat }
        val pages = maxOf(1, (kinds.size + PER - 1) / PER)
        page = page.coerceIn(0, pages - 1)
        val shown = kinds.drop(page * PER).take(PER)
        for (r in 0 until PER / COLS) {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(ctx.ui(20f), 0, ctx.ui(20f), 0) }
            for (c in 0 until COLS) {
                val k = shown.getOrNull(r * COLS + c)
                val cell = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(ctx.ui(10f), ctx.ui(10f), ctx.ui(10f), ctx.ui(10f)) }
                // Empty cells keep full size (invisible), so every page has the same height.
                cell.addView(ShapePreview(ctx, k ?: ShapeKind.RECTANGLE), LinearLayout.LayoutParams(ctx.ui(190f), ctx.ui(120f)))
                cell.addView(ctx.label(k?.label ?: " ", 22f, false).apply { maxLines = 1; gravity = Gravity.CENTER }, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.ui(6f) })
                if (k != null) {
                    if (k == prefs.shape) cell.background = ctx.box(true)
                    cell.setOnClickListener { onPick(k) }
                } else cell.visibility = View.INVISIBLE
                row.addView(cell, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = ctx.ui(6f); rightMargin = ctx.ui(6f); topMargin = ctx.ui(6f) })
            }
            grid.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
        val nav = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val s = ctx.ui(90f)
        nav.addView(smallIcon(ctx, Ic(null, R.drawable.ic_lib_prev)) { page--; fill() }.apply { visibility = if (page > 0) View.VISIBLE else View.INVISIBLE }, LinearLayout.LayoutParams(s, s))
        nav.addView(ctx.label("${page + 1} / $pages", 28f, false), LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = ctx.ui(20f); rightMargin = ctx.ui(20f) })
        nav.addView(smallIcon(ctx, Ic(null, R.drawable.ic_lib_next)) { page++; fill() }.apply { visibility = if (page < pages - 1) View.VISIBLE else View.INVISIBLE }, LinearLayout.LayoutParams(s, s))
        grid.addView(nav, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(ctx.ui(20f), ctx.ui(10f), ctx.ui(20f), ctx.ui(10f)) })
    }

    /** The shape drawn black and unfilled, like the grid thumbnails in NOTE. */
    private class ShapePreview(ctx: Context, private val kind: ShapeKind) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; color = Color.BLACK; strokeWidth = ctx.u(2.5f); strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
        }
        override fun onDraw(c: Canvas) {
            val l = width * 0.15f; val r = width * 0.85f; val t = height * 0.12f; val b = height * 0.88f
            // Curves are sampled per mm of world size, so build at 10x and scale down for smooth previews.
            val k = 10f
            val shapes = if (kind.isLine) outline(kind, l * k, height / 2f * k, r * k, height / 2f * k) else outline(kind, l * k, t * k, r * k, b * k)
            c.save(); c.scale(1 / k, 1 / k); p.strokeWidth *= k
            for (s in shapes) {
                val path = Path()
                for (i in 0 until s.size / 3) if (i == 0) path.moveTo(s[0], s[1]) else path.lineTo(s[i * 3], s[i * 3 + 1])
                c.drawPath(path, p)
            }
            p.strokeWidth /= k; c.restore()
        }
    }

    private companion object { const val COLS = 3; const val PER = 12 }
}

// ---------------------------------------------------------------- settings / more

class SettingsPopup(private val ctx: Context, private val prefs: Prefs, private val onLicences: () -> Unit, private val onPick: (Edge) -> Unit) {
    private val card = Card(ctx)
    val cards: List<Card> = listOf(card)
    init { fill() }

    private fun fill() {
        card.removeAllViews()
        card.title("Settings")
        card.heading("Toolbar position")
        val r = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (e in Edge.entries) {
            val t = ctx.label(e.name.lowercase().replaceFirstChar { it.uppercase() }, 28f).apply {
                gravity = Gravity.CENTER; background = ctx.box(e == prefs.edge)
                setPadding(0, ctx.ui(24f), 0, ctx.ui(24f)); setOnClickListener { onPick(e) }
            }
            r.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = ctx.ui(6f); rightMargin = ctx.ui(6f) })
        }
        card.addView(r, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(ctx.ui(40f), 0, ctx.ui(40f), ctx.ui(40f)) })

        card.rule(true)
        val clear = prefs.fitClear
        toggle(ctx, card, "Fit avoids the toolbar", clear, true) { prefs.fitClear = !clear; fill() }
        card.addView(ctx.label("When this is off, Fit uses the whole screen, and the bars can cover the edges.", 26f, false).apply { setLineSpacing(ctx.u(10f), 1f) },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { leftMargin = ctx.ui(50f); rightMargin = ctx.ui(50f); bottomMargin = ctx.ui(30f) })

        card.rule(true)
        val version = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
        card.heading("Spaced Out $version")
        // No links: the app has no internet permission, so the address is there to read.
        card.addView(ctx.label(ABOUT, 26f, false).apply { setLineSpacing(ctx.u(10f), 1f) },
            LinearLayout.LayoutParams(MATCH, WRAP).apply { leftMargin = ctx.ui(50f); rightMargin = ctx.ui(50f); bottomMargin = ctx.ui(30f) })
        card.addView(ctx.label("Licences", 28f).apply {
            gravity = Gravity.CENTER; background = ctx.box(false)
            setPadding(0, ctx.ui(24f), 0, ctx.ui(24f)); setOnClickListener { onLicences() }
        }, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(ctx.ui(46f), 0, ctx.ui(46f), ctx.ui(40f)) })
    }

    private companion object {
        const val ABOUT = "Copyright \u00a9 2026 Stephen Millard\nspacedout.thoughtasylum.com\n\n" +
            "Free software under the GNU AGPL v3, with additional attribution terms. It comes with no warranty. " +
            "Source code:\ngithub.com/sylumer/spaced-out\n\n" +
            "An independent project, not affiliated with or endorsed by Ratta or Supernote."
    }
}

/** The bundled licence texts, one page at a time (e-ink: no scrolling). [heightPx] is the room for the whole card. */
class LicencesPopup(ctx: Context, heightPx: Int) {
    private val card = Card(ctx, 1200f)
    val cards: List<Card> = listOf(card)
    internal val text = ctx.label("", 24f, false).apply { setLineSpacing(ctx.u(8f), 1f) }
    internal val count = ctx.label("", 28f, false).apply { gravity = Gravity.CENTER }
    private val textW = card.widthPx - 2 * ctx.ui(60f)
    private val textH = (heightPx - ctx.ui(107f + 40f + 110f + 40f)).coerceIn(ctx.ui(200f), ctx.ui(1500f))
    private val all: String = listOf("NOTICE", "LINEAGE-AND-ATTRIBUTION.md", "THIRD-PARTY-NOTICES.md", "LICENSE")
        .joinToString("\n\n\n") { f -> ctx.assets.open("licences/$f").bufferedReader().use { it.readText().trim('\n') } }
        .replace(Regex("(?<=[^\\n]{60})\\n(?=[A-Za-z(\"])"), " ") // the files are hard-wrapped; rejoin long lines so they fit the card
    /** Character offsets where each page starts, then the end of the text. */
    private val breaks: List<Int>
    internal val pages get() = breaks.size - 1
    private var page = 0

    init {
        card.title("Licences")
        val l = StaticLayout.Builder.obtain(all, 0, all.length, text.paint, textW)
            .setLineSpacing(ctx.u(8f), 1f).setIncludePad(false).build()
        breaks = buildList {
            add(0)
            var top = 0
            for (i in 0 until l.lineCount) if (l.getLineBottom(i) - top > textH) { add(l.getLineStart(i)); top = l.getLineTop(i) }
            add(all.length)
        }
        card.addView(text, LinearLayout.LayoutParams(textW, textH).apply { setMargins(ctx.ui(60f), ctx.ui(40f), ctx.ui(60f), 0) })
        val s = ctx.ui(90f)
        val nav = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        nav.addView(smallIcon(ctx, Ic(null, R.drawable.ic_lib_prev)) { show(page - 1) }, LinearLayout.LayoutParams(s, s))
        nav.addView(count, LinearLayout.LayoutParams(ctx.ui(200f), WRAP))
        nav.addView(smallIcon(ctx, Ic(null, R.drawable.ic_lib_next)) { show(page + 1) }, LinearLayout.LayoutParams(s, s))
        card.addView(nav, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = ctx.ui(10f); bottomMargin = ctx.ui(10f) })
        show(0)
    }

    internal fun pageText(p: Int) = all.substring(breaks[p], breaks[p + 1])

    internal fun show(p: Int) {
        page = p.coerceIn(0, pages - 1)
        text.text = pageText(page).removeSuffix("\n") // a trailing line end would lay out as an extra blank line
        count.text = "${page + 1} / $pages"
    }
}

class MorePopup(ctx: Context, entries: List<MoreEntry>, close: () -> Unit) {
    private val card = Card(ctx, 520f)
    val cards: List<Card> = listOf(card)
    init {
        entries.forEachIndexed { i, e ->
            if (i > 0) card.rule(true)
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(ctx.ui(40f), ctx.ui(16f), ctx.ui(40f), ctx.ui(16f))
                addView(ImageView(ctx).apply { setImageDrawable(e.icon.drawable(ctx)) }, LinearLayout.LayoutParams(ctx.ui(56f), ctx.ui(56f)))
                addView(ctx.label(e.name, 30f), LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = ctx.ui(30f) })
                setOnClickListener { close(); e.run() }
            }
            card.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
    }
}

// ---------------------------------------------------------------- floating bars

private fun View.moveTo(x: Int, y: Int) {
    (layoutParams as FrameLayout.LayoutParams).let { it.leftMargin = x; it.topMargin = y }
    requestLayout()
}

private fun offsetOf(v: View, host: View): IntArray {
    val a = IntArray(2); val b = IntArray(2)
    v.getLocationInWindow(a); host.getLocationInWindow(b)
    return intArrayOf(a[0] - b[0], a[1] - b[1])
}

private fun View.barBackground() {
    background = GradientDrawable().apply { setColor(Color.WHITE); setStroke(ui(1f).coerceAtLeast(1), Color.BLACK); cornerRadius = ui(10f).toFloat() }
}

/** Duplicate, copy, cut | delete. Sits above the selection box, below it if there is no room. Add to a FrameLayout. */
class LassoBar(ctx: Context, canvas: CanvasView) : LinearLayout(ctx) {
    init {
        orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; visibility = GONE
        barBackground()
        val s = ui(90f)
        fun add(ic: Ic, run: () -> Unit) = addView(smallIcon(ctx, ic) { run() }, LayoutParams(s, s))
        fun rule() = addView(View(ctx).apply { setBackgroundColor(Color.BLACK) }, LayoutParams(ui(1.5f), ui(50f)).apply { leftMargin = ui(6f); rightMargin = ui(6f) })
        add(Ic("ic_lasso_copy_to_svg", R.drawable.ic_duplicate)) { canvas.duplicateSelection() }
        add(Ic("ic_lasso_copy_svg", R.drawable.ic_copy)) { canvas.copySelection() }
        add(Ic("ic_lasso_cut_svg", R.drawable.ic_cut)) { canvas.cutSelection() }
        rule()
        add(Ic("ic_layer_delete_svg", R.drawable.ic_delete)) { canvas.deleteSelection() }
        setPadding(ui(6f), 0, ui(6f), 0)
    }

    /** [rect] is in [canvas] pixels; null hides the bar. */
    fun showFor(rect: Rect?, canvas: View, host: View) {
        if (rect == null) { visibility = GONE; return }
        visibility = VISIBLE
        measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
        val o = offsetOf(canvas, host)
        val gap = ui(90f) // clears the rotate handle above the box
        var y = rect.top + o[1] - measuredHeight - gap
        if (y < 0) y = rect.bottom + o[1] + gap
        val x = (rect.centerX() + o[0] - measuredWidth / 2).coerceIn(0, maxOf(0, host.width - measuredWidth))
        moveTo(x, y.coerceIn(0, maxOf(0, host.height - measuredHeight)))
    }
}

/** Single "Paste" item offered at a canvas point. */
class PasteBar(ctx: Context, private val canvas: CanvasView) : LinearLayout(ctx) {
    init {
        visibility = GONE; gravity = Gravity.CENTER
        barBackground()
        orientation = HORIZONTAL
        addView(ImageView(ctx).apply { setImageDrawable(Ic("ic_lasso_pasteable_svg", R.drawable.ic_paste).drawable(ctx)) }, LayoutParams(ui(48f), ui(48f)).apply { rightMargin = ui(16f) })
        addView(ctx.label("Paste", 32f), LayoutParams(WRAP, WRAP))
        setPadding(ui(40f), ui(24f), ui(40f), ui(24f))
    }

    fun showAt(px: Float, py: Float, host: View) {
        visibility = VISIBLE
        measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
        val o = offsetOf(canvas, host)
        val x = (px + o[0] - measuredWidth / 2).toInt().coerceIn(0, maxOf(0, host.width - measuredWidth))
        var y = (py + o[1]).toInt() - measuredHeight - ui(30f)
        if (y < 0) y = (py + o[1]).toInt() + ui(30f)
        moveTo(x, y)
        setOnClickListener { canvas.paste(px, py); visibility = GONE }
    }
}
