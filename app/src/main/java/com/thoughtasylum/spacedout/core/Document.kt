// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.core

/**
 * Uniform-grid spatial index of strokes by [Stroke.bounds]. A stroke is registered in every
 * [CELL]-sized cell its bounds overlap.
 */
class SpatialIndex {
    private val cells = HashMap<Long, MutableSet<Long>>()
    private val byId = HashMap<Long, Stroke>()

    private fun cell(v: Float): Int = Math.floor((v / CELL).toDouble()).toInt()
    private fun key(cx: Int, cy: Int): Long = (cx.toLong() shl 32) or (cy.toLong() and 0xFFFFFFFFL)

    val count: Int get() = byId.size
    fun add(s: Stroke) {
        remove(s)
        byId[s.id] = s
        val b = s.bounds
        if (b.isEmpty) return
        for (cx in cell(b.minX)..cell(b.maxX)) for (cy in cell(b.minY)..cell(b.maxY)) {
            cells.getOrPut(key(cx, cy)) { HashSet() }.add(s.id)
        }
    }
    /** No-op if absent. */
    fun remove(s: Stroke) {
        val st = byId.remove(s.id) ?: return
        val b = st.bounds
        if (b.isEmpty) return
        for (cx in cell(b.minX)..cell(b.maxX)) for (cy in cell(b.minY)..cell(b.maxY)) {
            val k = key(cx, cy)
            val set = cells[k] ?: continue
            set.remove(st.id)
            if (set.isEmpty()) cells.remove(k)
        }
    }
    fun get(id: Long): Stroke? = byId[id]
    /** Strokes whose bounds intersect [box], each once, ordered by id ascending (= drawing order). */
    fun query(box: Box): List<Stroke> {
        if (box.isEmpty) return emptyList()
        val x0 = cell(box.minX); val x1 = cell(box.maxX)
        val y0 = cell(box.minY); val y1 = cell(box.maxY)
        val cellCount = (x1.toDouble() - x0 + 1) * (y1.toDouble() - y0 + 1)
        val out = ArrayList<Stroke>()
        if (cellCount > byId.size) {
            // huge box: scanning every stroke beats walking every cell
            for (s in byId.values) if (s.bounds.intersects(box)) out.add(s)
        } else {
            val seen = HashSet<Long>()
            for (cx in x0..x1) for (cy in y0..y1) {
                val ids = cells[key(cx, cy)] ?: continue
                for (id in ids) {
                    if (!seen.add(id)) continue
                    val s = byId[id] ?: continue
                    if (s.bounds.intersects(box)) out.add(s)
                }
            }
        }
        out.sortBy { it.id }
        return out
    }
    /** All strokes, ordered by id ascending. */
    fun all(): List<Stroke> = byId.values.sortedBy { it.id }
    /** Union of all stroke bounds; [Box.EMPTY] when no strokes. */
    fun bounds(): Box {
        var b = Box.EMPTY
        for (s in byId.values) b = b.union(s.bounds)
        return b
    }

    companion object { const val CELL = 1024f }
}

/**
 * One change to the document. [removed] and [added] are applied in that order; the inverse
 * swaps them. Add-only, remove-only, eraser splits and lasso transforms are all this one shape.
 */
class Change(val removed: List<Stroke>, val added: List<Stroke>) {
    fun inverse() = Change(added, removed)
}

/**
 * Strokes plus undo history. Every edit goes through [apply], which updates the index,
 * records history (clearing redo) and notifies [onChange] (storage listens to persist).
 */
class Document(private val historyLimit: Int = 200) {
    val index = SpatialIndex()
    /** Called after every apply/undo/redo with the change actually applied. */
    var onChange: ((Change) -> Unit)? = null

    /** Next unused stroke id; starts at 1, always > every id in the document. */
    private var next = 1L
    private val undoStack = ArrayDeque<Change>()
    private val redoStack = ArrayDeque<Change>()

    fun nextId(): Long = next++

    private fun run(c: Change) {
        for (s in c.removed) index.remove(s)
        for (s in c.added) { index.add(s); if (s.id >= next) next = s.id + 1 }
    }

    /** Loads strokes without recording history or notifying (used when opening a file). */
    fun load(strokes: List<Stroke>) {
        for (s in strokes) { index.add(s); if (s.id >= next) next = s.id + 1 }
    }

    /** Applies [c], pushes it on the undo stack (dropping oldest past [historyLimit]), clears redo. */
    fun apply(c: Change) {
        run(c)
        undoStack.addLast(c)
        while (undoStack.size > historyLimit) undoStack.removeFirst()
        redoStack.clear()
        onChange?.invoke(c)
    }

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    /** Applies the inverse of the last change; returns false if nothing to undo. */
    fun undo(): Boolean {
        val c = undoStack.removeLastOrNull() ?: return false
        val inv = c.inverse()
        run(inv)
        redoStack.addLast(c)
        onChange?.invoke(inv)
        return true
    }
    fun redo(): Boolean {
        val c = redoStack.removeLastOrNull() ?: return false
        run(c)
        undoStack.addLast(c)
        onChange?.invoke(c)
        return true
    }
}
