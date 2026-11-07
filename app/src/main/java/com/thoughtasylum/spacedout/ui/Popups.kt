package com.thoughtasylum.spacedout.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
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
import com.thoughtasylum.spacedout.core.Units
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

private fun Card.title(s: String) {
    addView(context.label(s, 34f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(MATCH, ui(104f)))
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

private class Circle(ctx: Context, private val on: Boolean, private val draw: (Canvas, Float, Float, Float) -> Unit) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.BLACK }
    init { isClickable = true }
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
            addView(c, LayoutParams(w, h).apply { leftMargin = x; topMargin = y })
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

class PenPopup(private val ctx: Context, private val tb: ToolbarView) {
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

        top.title("Pens")
        (top.getChildAt(0) as TextView).apply {
            val d = Ic("ic_perference_set_svg", R.drawable.ic_settings).drawable(ctx)
            val k = ctx.ui(48f); d.setBounds(0, 0, k, k)
            setCompoundDrawables(null, null, d, null)
            setPadding(ctx.ui(48f) + ctx.ui(40f), 0, ctx.ui(40f), 0)
        }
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

// ---------------------------------------------------------------- eraser popup

private val ERASER_ICONS = listOf("ic_regular_eraser_size1_svg", "ic_regular_eraser_size2_svg", "ic_regular_eraser_size3_svg", "ic_regular_eraser_size_svg")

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
            card.addView(Preview(ctx, i, i == idx, ERASER_ICONS[i]).apply { setOnClickListener { tb.setEraser(mode, i); fill() } },
                LinearLayout.LayoutParams(MATCH, ctx.ui(120f)).apply { leftMargin = ctx.ui(50f); rightMargin = ctx.ui(50f) })
        }
        card.addView(View(ctx), LinearLayout.LayoutParams(1, ctx.ui(30f)))
    }

    /** Outlined, tapered stroke whose thickness follows the eraser size. */
    private class Preview(ctx: Context, private val i: Int, private val on: Boolean, name: String) : View(ctx) {
        private val native = if (NativeIcons.has(ctx, name)) NativeIcons.get(ctx, name, R.drawable.ic_eraser) else null
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.BLACK }
        init { isClickable = true }
        override fun onDraw(c: Canvas) {
            val u = context.u(1f); val w = width.toFloat(); val h = height.toFloat()
            if (native != null) {
                drawFit(native, c, w / 2, h / 2, h - 16 * u)
                if (on) { p.strokeWidth = 4 * u; c.drawRoundRect(RectF(2 * u, 2 * u, w - 2 * u, h - 2 * u), 10 * u, 10 * u, p) }
                return
            }
            val maxT = (6 + i * 9) * u; val n = 40
            val top = Path(); val bot = Path()
            val pts = (0..n).map { k ->
                val t = k / n.toFloat()
                val cy = h / 2 + sin(t * 2 * PI).toFloat() * h * 0.12f
                val th = maxOf(1f, maxT * Math.pow(sin(t * PI), 0.6).toFloat())
                Triple(12 * u + t * (w - 24 * u), cy - th / 2, cy + th / 2)
            }
            pts.forEachIndexed { k, q -> if (k == 0) top.moveTo(q.first, q.second) else top.lineTo(q.first, q.second) }
            pts.asReversed().forEach { bot.lineTo(it.first, it.third) }
            top.addPath(bot); top.close()
            p.strokeWidth = 2 * u; c.drawPath(top, p)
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

// ---------------------------------------------------------------- settings / more

class SettingsPopup(ctx: Context, current: Edge, onPick: (Edge) -> Unit) {
    private val card = Card(ctx)
    val cards: List<Card> = listOf(card)
    init {
        card.title("Settings")
        card.heading("Toolbar position")
        val r = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        for (e in Edge.entries) {
            val t = ctx.label(e.name.lowercase().replaceFirstChar { it.uppercase() }, 28f).apply {
                gravity = Gravity.CENTER; background = ctx.box(e == current)
                setPadding(0, ctx.ui(24f), 0, ctx.ui(24f)); setOnClickListener { onPick(e) }
            }
            r.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = ctx.ui(6f); rightMargin = ctx.ui(6f) })
        }
        card.addView(r, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(ctx.ui(40f), 0, ctx.ui(40f), ctx.ui(40f)) })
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
