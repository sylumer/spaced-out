// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.ui

import android.content.Context
import com.thoughtasylum.spacedout.core.EraserMode
import com.thoughtasylum.spacedout.core.PenType
import com.thoughtasylum.spacedout.core.Presets
import com.thoughtasylum.spacedout.core.ShapeCategory
import com.thoughtasylum.spacedout.core.ShapeKind
import com.thoughtasylum.spacedout.core.Style

/** Toolbar and tool settings that survive restarts. */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("spacedout_ui", Context.MODE_PRIVATE)

    var lastPath: String?
        get() = sp.getString("lastPath", null)
        set(v) = sp.edit().putString("lastPath", v).apply()
    var imageDir: String?
        get() = sp.getString("imageDir", null)
        set(v) = sp.edit().putString("imageDir", v).apply()
    var stickerPack: String?
        get() = sp.getString("stickerPack", null)
        set(v) = sp.edit().putString("stickerPack", v).apply()
    var shape: ShapeKind
        get() = ShapeKind.entries.firstOrNull { it.name == sp.getString("shape", null) } ?: ShapeKind.RECTANGLE
        set(v) = sp.edit().putString("shape", v.name).apply()
    var shapeCategory: ShapeCategory
        get() = ShapeCategory.entries.getOrElse(sp.getInt("shapeCategory", 0)) { ShapeCategory.BASIC }
        set(v) = sp.edit().putInt("shapeCategory", v.ordinal).apply()
    var edge: Edge
        get() = Edge.entries.getOrElse(sp.getInt("edge", 0)) { Edge.LEFT }
        set(v) = sp.edit().putInt("edge", v.ordinal).apply()
    var collapsed: Boolean
        get() = sp.getBoolean("collapsed", false)
        set(v) = sp.edit().putBoolean("collapsed", v).apply()
    var activeSlot: Int
        get() = sp.getInt("slot", 0).coerceIn(0, 2)
        set(v) = sp.edit().putInt("slot", v).apply()
    var eraserMode: EraserMode
        get() = EraserMode.entries.getOrElse(sp.getInt("eraserMode", 0)) { EraserMode.PARTIAL }
        set(v) = sp.edit().putInt("eraserMode", v.ordinal).apply()
    var eraserIndex: Int
        get() = sp.getInt("eraserIndex", 1).coerceIn(0, Presets.ERASER_MM.size - 1)
        set(v) = sp.edit().putInt("eraserIndex", v).apply()

    var smartLine: Boolean
        get() = sp.getBoolean("smartLine", true)
        set(v) = sp.edit().putBoolean("smartLine", v).apply()
    var snapLine: Boolean
        get() = sp.getBoolean("snapLine", true)
        set(v) = sp.edit().putBoolean("snapLine", v).apply()

    /** Whether Fit keeps the canvas clear of the toolbar and bottom bar, rather than using the whole screen. */
    var fitClear: Boolean
        get() = sp.getBoolean("fitClear", true)
        set(v) = sp.edit().putBoolean("fitClear", v).apply()

    var exportFormat: Int
        get() = sp.getInt("exportFormat", 0)
        set(v) = sp.edit().putInt("exportFormat", v).apply()
    var exportArea: Int
        get() = sp.getInt("exportArea", 0)
        set(v) = sp.edit().putInt("exportArea", v).apply()

    fun slots(): MutableList<Style> {
        val d = Presets.defaultSlots()
        return MutableList(3) { i ->
            if (!sp.contains("pen$i")) d[i]
            else Style(PenType.entries.firstOrNull { it.id == sp.getInt("pen$i", 0) } ?: d[i].pen,
                sp.getFloat("w$i", d[i].width), sp.getInt("g$i", d[i].gray))
        }
    }

    fun saveSlot(i: Int, s: Style) {
        sp.edit().putInt("pen$i", s.pen.id).putFloat("w$i", s.width).putInt("g$i", s.gray).apply()
    }
}
