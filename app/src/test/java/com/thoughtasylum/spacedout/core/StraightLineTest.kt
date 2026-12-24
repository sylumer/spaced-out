// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

class StraightLineTest {
    private fun path(n: Int = 60, f: (Float) -> Pair<Float, Float>) =
        (0..n).flatMap { val (x, y) = f(it / n.toFloat()); listOf(x, y, .5f) }

    @Test fun acceptsAWobblyLineAndRejectsOtherMarks() {
        assertTrue(StraightLine.isRough(path { t -> 600 * t to 300 * t + 12 * sin(t * 15) }, 1f))
        assertFalse("arc", StraightLine.isRough(path { t -> 300 * cos(t * PI.toFloat()) to 300 * sin(t * PI.toFloat()) }, 1f))
        assertFalse("circle", StraightLine.isRough(path { t -> 300 * cos(t * 6.28f) to 300 * sin(t * 6.28f) }, 1f))
        assertFalse("there and back", StraightLine.isRough(path { t -> (if (t < .7f) 900 * t else 900 * (1.4f - t)) to 0f }, 1f))
        assertFalse("dot", StraightLine.isRough(listOf(1f, 1f, .5f), 1f))
        assertFalse("empty", StraightLine.isRough(emptyList(), 1f))
    }

    @Test fun lengthIsJudgedOnTheScreen() {
        val short = path { t -> 60 * t to 0f }
        assertFalse(StraightLine.isRough(short, 1f)) // 5 mm
        assertTrue(StraightLine.isRough(short, 4f)) // 20 mm when zoomed in
    }

    @Test fun snapsWithinThreeDegreesInEveryDirection() {
        val near = 1000 * tan(Math.toRadians(2.9)).toFloat(); val far = 1000 * tan(Math.toRadians(3.1)).toFloat()
        for (s in listOf(1, -1)) for (o in listOf(1, -1)) {
            assertEquals(10f + s * 1000 to 20f, StraightLine.snap(10f, 20f, 10f + s * 1000, 20f + o * near))
            assertEquals(10f to 20f + s * 1000, StraightLine.snap(10f, 20f, 10f + o * near, 20f + s * 1000))
            assertEquals(10f + s * 1000 to 20f + o * far, StraightLine.snap(10f, 20f, 10f + s * 1000, 20f + o * far))
        }
    }

    @Test fun pointsRunFromEndToEnd() {
        val p = StraightLine.points(0f, 0f, 300f, 400f, .7f)
        assertArrayEquals(floatArrayOf(0f, 0f, .7f), p.copyOfRange(0, 3), 0f)
        assertArrayEquals(floatArrayOf(300f, 400f, .7f), p.copyOfRange(p.size - 3, p.size), .01f)
        assertTrue(p.size / 3 > 50)
        assertEquals(6, StraightLine.points(5f, 5f, 5f, 5f, .5f).size)
    }
}
