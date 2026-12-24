// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.thoughtasylum.spacedout.R
import kotlin.math.roundToInt

/** NOTE's bottom bar: [handle]  ⊖ 100% ⊕ ........ canvas name. */
class BottomBar(ctx: Context, private val canvas: CanvasView) : LinearLayout(ctx) {
    var onHandle: (() -> Unit)? = null
    private val handle = Cell(ctx)
    private val pct = text(ctx, "100%", 34f)
    private val name = text(ctx, "", 34f)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(Color.WHITE)
        isClickable = true
        val c = ui(100f)
        handle.contentDescription = "Toolbar"
        handle.setOnClickListener { onHandle?.invoke() }
        addView(handle, LayoutParams(c, c).apply { leftMargin = ui(7f); rightMargin = ui(30f) })
        val out = Cell(ctx).apply { setIcon(Ic("ic_pen_size_reduce_svg", R.drawable.ic_zoom_out)); contentDescription = "Zoom out" }
        out.setOnClickListener { canvas.zoomBy(1 / ZOOM_STEP) }
        val inn = Cell(ctx).apply { setIcon(Ic("ic_pen_size_add_svg", R.drawable.ic_zoom_in)); contentDescription = "Zoom in" }
        inn.setOnClickListener { canvas.zoomBy(ZOOM_STEP) }
        pct.paintFlags = pct.paintFlags or Paint.UNDERLINE_TEXT_FLAG
        pct.gravity = Gravity.CENTER
        pct.setOnClickListener { canvas.zoomTo(1f) }
        addView(out, LayoutParams(c, c).apply { leftMargin = ui(20f) })
        addView(pct, LayoutParams(ui(150f), c))
        addView(inn, LayoutParams(c, c))
        name.gravity = Gravity.END or Gravity.CENTER_VERTICAL
        name.maxLines = 1
        name.ellipsize = TextUtils.TruncateAt.END
        addView(name, LayoutParams(0, c, 1f).apply { leftMargin = ui(30f); rightMargin = ui(60f) })
    }

    /** Shows the toolbar handle with [icon], or hides it when null. */
    fun setHandle(icon: Int?) {
        if (icon == null) handle.visibility = View.GONE else { handle.visibility = View.VISIBLE; handle.setIcon(icon) }
    }

    fun setZoom(scale: Float) { pct.text = "${(scale * 100).roundToInt()}%" }
    fun setName(s: String) { name.text = s }
    /** Tapping the canvas name goes back to the file list. */
    fun onNameTap(f: () -> Unit) { name.setOnClickListener { f() } }

    private fun text(ctx: Context, s: String, size: Float) = TextView(ctx).apply {
        text = s; setTextColor(Color.BLACK); typeface = Typeface.DEFAULT_BOLD
        setTextSize(TypedValue.COMPLEX_UNIT_PX, ctx.u(size)); includeFontPadding = false
    }

    companion object { private const val ZOOM_STEP = 1.25f }
}
