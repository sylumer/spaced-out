package com.thoughtasylum.spacedout

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Point
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import io.github.mpdairy.fasteink.FastEink
import io.github.mpdairy.fasteink.Mode
import io.github.mpdairy.fasteink.Session
import java.io.File

// ponytail: throwaway Phase 0 spike. Measures pen input and compares display paths; replaced by the real app.

private const val TAG = "SOSpike"

enum class Path { ANDROID, GRAY, BINARY }

class SpikeActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var ink: InkView
    private val report by lazy { File(getExternalFilesDir(null), "spike-report.txt") }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply { setTextColor(Color.BLACK); textSize = 13f; setPadding(16, 8, 16, 8) }
        ink = InkView(this)
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun button(label: String, action: () -> Unit) = bar.addView(Button(this).apply {
            text = label; isAllCaps = false; stateListAnimator = null; setOnClickListener { action() }
        })
        button("Android") { ink.setPath(Path.ANDROID) }
        button("Gray") { ink.setPath(Path.GRAY) }
        button("Binary") { ink.setPath(Path.BINARY) }
        button("Grey ink") { ink.greyInk = !ink.greyInk; say("grey ink = ${ink.greyInk}") }
        button("Clear") { ink.clear() }
        button("Refresh") { ink.refreshAll() }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            addView(bar)
            addView(status)
            addView(ink, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        })
        report.writeText(deviceInfo() + "\n")
        say("FastEink supported=${FastEink.supported()} fastBinary=${FastEink.supportsFastBinary()}  firmware=${Build.DISPLAY}")
    }

    fun say(text: String) { status.text = text; log(text) }

    fun log(text: String) {
        Log.i(TAG, text)
        runCatching { report.appendText(text + "\n") }
    }

    private fun deviceInfo(): String = buildString {
        appendLine("=== Spaced Out spike ${java.time.LocalDateTime.now()}")
        appendLine("Build.DISPLAY=${Build.DISPLAY} MODEL=${Build.MODEL} DEVICE=${Build.DEVICE} SDK=${Build.VERSION.SDK_INT} RELEASE=${Build.VERSION.RELEASE}")
        val size = Point().also { @Suppress("DEPRECATION") windowManager.defaultDisplay.getRealSize(it) }
        appendLine("realSize=${size.x}x${size.y} density=${resources.displayMetrics.density} dpi=${resources.displayMetrics.densityDpi}")
        appendLine("FastEink supported=${FastEink.supported()} fastBinary=${FastEink.supportsFastBinary()} buffer=${FastEink.bufferSize()}")
        appendLine("FastEink describe=${runCatching { FastEink.describe() }.getOrElse { it.toString() }}")
        for (id in InputDevice.getDeviceIds()) {
            val d = InputDevice.getDevice(id) ?: continue
            appendLine("input '${d.name}' sources=0x${Integer.toHexString(d.sources)}")
            for (r in d.motionRanges) appendLine("   axis=${MotionEvent.axisToString(r.axis)} src=0x${Integer.toHexString(r.source)} min=${r.min} max=${r.max} res=${r.resolution} fuzz=${r.fuzz}")
        }
    }
}

class InkView(private val activity: SpikeActivity) : View(activity) {
    private var bitmap: Bitmap? = null
    private var canvas: Canvas? = null
    private var path = Path.ANDROID
    private var gray: Session? = null
    private var binary: Session? = null
    var greyInk = false

    private val paint = Paint().apply { isAntiAlias = false; strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
    private val strokes = mutableListOf<Stroke>()
    private var current: Stroke? = null
    private val pending = Rect()
    private var lastX = 0f
    private var lastY = 0f
    private var lastW = 0f

    // Stats for the current stroke.
    private var events = 0; private var samples = 0; private var busy = 0
    private var pMin = 1f; private var pMax = 0f; private var tiltMax = 0f; private var buttons = 0
    private var tools = mutableSetOf<Int>(); private var cpuNs = 0L; private var downAt = 0L

    // Finger pan test.
    private var panX = 0f; private var panY = 0f; private var panStartX = 0f; private var panStartY = 0f

    class Stroke(val color: Int) { val pts = ArrayList<Float>() } // x, y, width triples

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        closeSessions()
        bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
            it.eraseColor(Color.WHITE); it.setHasAlpha(false); canvas = Canvas(it)
        }
        strokes.clear()
        post { setPath(path) }
    }

    fun setPath(p: Path) {
        closeSessions()
        path = p
        val bmp = bitmap ?: return
        try {
            if (p == Path.GRAY || p == Path.BINARY) gray = Session.forView(this, bmp, Matrix(), Mode.GRAY)
            if (p == Path.BINARY) binary = Session.forView(this, bmp, Matrix(), Mode.FAST_BINARY)
            activity.say("path=$p gray=${gray != null} binary=${binary != null}")
        } catch (e: Throwable) {
            activity.say("path=$p session failed: $e (gray=${gray != null} binary=${binary != null})")
            if (gray == null && binary == null) path = Path.ANDROID
        }
    }

    private fun closeSessions() { gray?.close(); binary?.close(); gray = null; binary = null }

    override fun onDetachedFromWindow() { closeSessions(); super.onDetachedFromWindow() }

    override fun onDraw(c: Canvas) { bitmap?.let { c.drawBitmap(it, panX, panY, null) } }

    fun clear() {
        val bmp = bitmap ?: return
        strokes.clear(); bmp.eraseColor(Color.WHITE)
        val all = Rect(0, 0, bmp.width, bmp.height)
        binary?.refresh(bmp, all)
        invalidate()
    }

    fun refreshAll() {
        val bmp = bitmap ?: return
        val all = Rect(0, 0, bmp.width, bmp.height)
        binary?.refresh(bmp, all)
        val r = gray?.refresh(bmp, all)
        if (r == null) invalidate()
        activity.say("refresh gray=$r")
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val tool = e.getToolType(0)
        return if (tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER) pen(e) else finger(e)
    }

    private fun pen(e: MotionEvent): Boolean {
        val bmp = bitmap ?: return false
        val c = canvas ?: return false
        val t0 = System.nanoTime()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                requestUnbufferedDispatch(e)
                events = 0; samples = 0; busy = 0; pMin = 1f; pMax = 0f; tiltMax = 0f; buttons = 0; tools.clear(); cpuNs = 0
                downAt = e.eventTime
                current = Stroke(if (greyInk) Color.rgb(128, 128, 128) else Color.BLACK).also { strokes += it }
                lastX = e.x; lastY = e.y; lastW = width(e.pressure)
                pending.setEmpty()
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                events++
                for (h in 0 until e.historySize) segment(c, e.getHistoricalX(h), e.getHistoricalY(h), e.getHistoricalPressure(h), e)
                segment(c, e.x, e.y, e.pressure, e)
            }
        }
        buttons = buttons or e.buttonState; tools += e.getToolType(0); lastPenAt = e.eventTime
        tiltMax = maxOf(tiltMax, e.getAxisValue(MotionEvent.AXIS_TILT))
        present(bmp)
        cpuNs += System.nanoTime() - t0
        if (e.actionMasked == MotionEvent.ACTION_UP) penUp(bmp, c, e)
        return true
    }

    private fun width(p: Float) = 2f + 10f * p.coerceIn(0f, 1f)

    private fun segment(c: Canvas, x: Float, y: Float, p: Float, e: MotionEvent) {
        samples++; pMin = minOf(pMin, p); pMax = maxOf(pMax, p)
        val w = width(p)
        // Live ink is always black: FAST_BINARY only takes opaque black/white.
        paint.color = if (path == Path.BINARY) Color.BLACK else current!!.color
        paint.strokeWidth = w
        c.drawLine(lastX, lastY, x, y, paint)
        current!!.pts.apply { add(x); add(y); add(w) }
        val pad = (maxOf(w, lastW) / 2 + 2).toInt()
        pending.union(minOf(lastX, x).toInt() - pad, minOf(lastY, y).toInt() - pad, maxOf(lastX, x).toInt() + pad, maxOf(lastY, y).toInt() + pad)
        lastX = x; lastY = y; lastW = w
    }

    private fun present(bmp: Bitmap) {
        if (pending.isEmpty) return
        if (!pending.intersect(0, 0, bmp.width, bmp.height)) { pending.setEmpty(); return }
        val session = if (path == Path.BINARY) binary else if (path == Path.GRAY) gray else null
        if (session == null) { invalidate(pending); pending.setEmpty(); return }
        val r = try { session.present(bmp, pending) } catch (e: IllegalStateException) { activity.say("present failed: $e"); Session.PRESENTED }
        if (r == Session.BUSY) busy++ else pending.setEmpty() // BUSY: keep damage, retry next sample
    }

    private fun penUp(bmp: Bitmap, c: Canvas, e: MotionEvent) {
        val stroke = current ?: return
        val box = bounds(stroke)
        if (path == Path.BINARY && stroke.color != Color.BLACK) {
            // Settle a grey stroke: erase its black live ink through FAST_BINARY, then redraw in true grey via GRAY.
            c.save(); c.clipRect(box); c.drawColor(Color.WHITE); c.restore()
            val rb = binary?.refresh(bmp, box)
            c.save(); c.clipRect(box); strokes.forEach { draw(c, it) }; c.restore()
            val rg = gray?.refresh(bmp, box)
            activity.log("grey settle binary=$rb gray=$rg")
        }
        // No invalidate() on GRAY/BINARY: the panel already shows the ink and the bitmap holds it,
        // so any later Android redraw is already correct. Redrawing here caused a flash per stroke.
        if (path == Path.ANDROID) invalidate()
        val ms = (e.eventTime - downAt).coerceAtLeast(1)
        activity.log(
            "path=$path events=$events samples=$samples (${samples * 1000 / ms}/s, ${"%.1f".format(samples.toFloat() / maxOf(events, 1))}/event) " +
                "pressure=${"%.3f".format(pMin)}..${"%.3f".format(pMax)} tiltMax=${"%.2f".format(tiltMax)} buttons=0x${Integer.toHexString(buttons)} tools=$tools " +
                "busy=$busy cpu/event=${"%.2f".format(cpuNs / 1e6 / maxOf(events, 1))}ms"
        )
        current = null
    }

    private fun draw(c: Canvas, s: Stroke) {
        paint.color = s.color
        val p = s.pts
        var i = 3
        while (i + 2 < p.size) { paint.strokeWidth = p[i + 2]; c.drawLine(p[i - 3], p[i - 2], p[i], p[i + 1], paint); i += 3 }
    }

    private fun bounds(s: Stroke): Rect {
        val r = Rect(); val p = s.pts
        var i = 0
        while (i + 2 < p.size) { val pad = (p[i + 2] / 2 + 3).toInt(); r.union(p[i].toInt() - pad, p[i + 1].toInt() - pad, p[i].toInt() + pad, p[i + 1].toInt() + pad); i += 3 }
        return r
    }

    // Palm rejection: fingers are ignored while the pen hovers or was used in the last 800 ms,
    // and a touch only becomes a pan after moving past a slop distance.
    private var hovering = false
    private var lastPenAt = 0L
    private var panning = false
    private var fingerLive = false
    private var palms = 0

    override fun onHoverEvent(e: MotionEvent): Boolean {
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
            hovering = e.actionMasked != MotionEvent.ACTION_HOVER_EXIT
            lastPenAt = e.eventTime
        }
        return true
    }

    private fun finger(e: MotionEvent): Boolean {
        val bmp = bitmap ?: return false
        val c = canvas ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                fingerLive = !hovering && e.eventTime - lastPenAt > 800
                if (!fingerLive) { palms++; activity.log("palm ignored (#$palms) hovering=$hovering sincePen=${e.eventTime - lastPenAt}ms major=${e.touchMajor}") }
                panStartX = e.x; panStartY = e.y; panning = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!fingerLive) return true
                if (!panning && Math.hypot((e.x - panStartX).toDouble(), (e.y - panStartY).toDouble()) < 40) return true
                if (!panning) {
                    panning = true
                    // FAST_BINARY pixels survive Android redraws: wipe them once the view really starts moving.
                    binary?.refresh(Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE); setHasAlpha(false) }, Rect(0, 0, bmp.width, bmp.height))
                }
                panX = e.x - panStartX; panY = e.y - panStartY; invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!panning) return true
                panning = false
                // Bake the offset into the same bitmap (sessions hold it) and shift the strokes.
                val copy = bmp.copy(Bitmap.Config.ARGB_8888, false)
                bmp.eraseColor(Color.WHITE); c.drawBitmap(copy, panX, panY, null); copy.recycle()
                strokes.forEach { s -> for (i in s.pts.indices step 3) { s.pts[i] += panX; s.pts[i + 1] += panY } }
                panX = 0f; panY = 0f
                invalidate()
                activity.log("pan done")
            }
        }
        return true
    }
}
