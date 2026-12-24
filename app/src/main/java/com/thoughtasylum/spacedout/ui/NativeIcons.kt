// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import com.thoughtasylum.spacedout.core.PenType

/** Loads drawables from the device's NOTE app at runtime (never bundled); falls back to our own. */
object NativeIcons {
    const val PKG = "com.ratta.supernote.note"
    const val LAUNCHER = "com.ratta.supernote.launcher"
    private val cache = HashMap<String, Drawable.ConstantState?>()

    private fun state(ctx: Context, name: String, pkg: String = PKG): Drawable.ConstantState? = cache.getOrPut("$pkg/$name") {
        try {
            val r = ctx.createPackageContext(pkg, 0).resources
            val id = r.getIdentifier(name, "drawable", pkg)
            if (id == 0) null else r.getDrawable(id, null)?.constantState
        } catch (e: Exception) { null }
    }

    fun has(ctx: Context, name: String, pkg: String = PKG) = state(ctx, name, pkg) != null

    fun get(ctx: Context, name: String, fallback: Int, pkg: String = PKG): Drawable =
        state(ctx, name, pkg)?.newDrawable()?.mutate() ?: ctx.getDrawable(fallback)!!.mutate()
}

/** An icon reference: NOTE resource [name] (or null) plus our own [res] fallback. */
data class Ic(val name: String?, val res: Int, val pkg: String = NativeIcons.PKG) {
    fun drawable(ctx: Context): Drawable = if (name == null) ctx.getDrawable(res)!!.mutate() else NativeIcons.get(ctx, name, res, pkg)
}

/** Draws [d] fitted inside an s x s square centred at (cx, cy), keeping aspect ratio. */
internal fun drawFit(d: Drawable, c: Canvas, cx: Float, cy: Float, s: Float) {
    var w = d.intrinsicWidth.toFloat(); var h = d.intrinsicHeight.toFloat()
    if (w <= 0 || h <= 0) { w = 1f; h = 1f }
    val k = s / maxOf(w, h)
    val hw = w * k / 2; val hh = h * k / 2
    d.setBounds((cx - hw).toInt(), (cy - hh).toInt(), (cx + hw).toInt(), (cy + hh).toInt())
    d.draw(c)
}

private fun greyName(gray: Int) = when {
    gray < 0x4E -> "black"
    gray < 0xB3 -> "dark_gray"
    gray < 0xE4 -> "light_gray"
    else -> "white"
}

internal fun penIc(p: PenType, gray: Int = 0): Ic {
    val g = greyName(gray)
    return when (p) {
        PenType.FINELINER -> Ic("ic_needle_pen_${g}_3_svg", com.thoughtasylum.spacedout.R.drawable.ic_pen_fineliner)
        PenType.BALLPOINT -> Ic("ic_ink_pen_${g}_2_svg", com.thoughtasylum.spacedout.R.drawable.ic_pen_ballpoint)
        PenType.FOUNTAIN -> Ic("ic_calligraphy_pen_${g}_right_svg", com.thoughtasylum.spacedout.R.drawable.ic_pen_fountain)
        PenType.MARKER -> Ic("ic_mark_pen_${g}_svg", com.thoughtasylum.spacedout.R.drawable.ic_pen_marker)
        PenType.HIGHLIGHTER -> Ic("ic_highlight_pen_grey_svg", com.thoughtasylum.spacedout.R.drawable.ic_pen_highlighter)
    }
}
