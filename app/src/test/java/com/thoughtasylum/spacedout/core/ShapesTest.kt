// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShapesTest {
    private fun bounds(o: List<FloatArray>): FloatArray {
        val b = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        for (p in o) for (i in p.indices step 3) {
            b[0] = minOf(b[0], p[i]); b[1] = minOf(b[1], p[i + 1]); b[2] = maxOf(b[2], p[i]); b[3] = maxOf(b[3], p[i + 1])
        }
        return b
    }

    @Test fun everyKindIsWellFormedAndInsideTheBox() {
        for (k in ShapeKind.entries) {
            val o = outline(k, 10f, 20f, 110f, 80f)
            assertTrue("$k empty", o.isNotEmpty())
            val slack = if (k.isLine) Units.mm(6f) + 0.5f else 0.5f
            for (p in o) {
                assertTrue("$k points", p.size >= 6 && p.size % 3 == 0)
                for (i in p.indices step 3) {
                    assertTrue("$k x ${p[i]}", p[i] >= 10 - slack && p[i] <= 110 + slack)
                    assertTrue("$k y ${p[i + 1]}", p[i + 1] >= 20 - slack && p[i + 1] <= 80 + slack)
                    assertEquals(1f, p[i + 2], 0f)
                }
            }
            if (o.size == 1 && !k.isLine) {
                val p = o[0]
                assertEquals("$k closed x", p[0], p[p.size - 3], 0f)
                assertEquals("$k closed y", p[1], p[p.size - 2], 0f)
            }
        }
    }

    @Test fun arrowTipIsAtTheEnd() {
        val tip = outline(ShapeKind.ARROW, 0f, 0f, 100f, 0f).any { p -> (0 until p.size / 3).any { p[it * 3] == 100f && p[it * 3 + 1] == 0f } }
        assertTrue(tip)
    }

    @Test fun reversedDragGivesTheSameBounds() {
        for (k in ShapeKind.entries.filter { !it.isLine }) {
            val a = bounds(outline(k, 10f, 20f, 110f, 80f)); val b = bounds(outline(k, 110f, 80f, 10f, 20f))
            for (i in 0..3) assertEquals("$k", a[i], b[i], 1e-3f)
        }
    }
}
