// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.ui

import android.app.Activity
import android.os.SystemClock
import android.view.MotionEvent
import com.thoughtasylum.spacedout.core.Document
import com.thoughtasylum.spacedout.core.PenType
import com.thoughtasylum.spacedout.core.Stroke
import com.thoughtasylum.spacedout.core.Style
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1024dp-h1365dp-300dpi", shadows = [HoldToStraightenTest.NoFastEink::class], instrumentedPackages = ["io.github.mpdairy.fasteink"])
class HoldToStraightenTest {
    @org.robolectric.annotation.Implements(io.github.mpdairy.fasteink.FastEink::class)
    class NoFastEink {
        companion object {
            @JvmStatic @org.robolectric.annotation.Implementation fun __staticInitializer__() {}
            @JvmStatic @org.robolectric.annotation.Implementation fun supported() = false
        }
    }

    private val ctx = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val doc = Document()
    private val view = CanvasView(ctx, doc).also { ctx.setContentView(it); ShadowLooper.idleMainLooper(); it.style = Style(PenType.FOUNTAIN, 7f, 0) }

    private fun pen(action: Int, x: Float, y: Float) {
        val t = SystemClock.uptimeMillis()
        val p = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
        val c = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = .5f }
        MotionEvent.obtain(t, t, action, 1, arrayOf(p), arrayOf(c), 0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_STYLUS, 0).also { view.onTouchEvent(it); it.recycle() }
    }
    private fun pause(ms: Long) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)

    /** A wobbly line from (300, 500) to (900, 520): 2 degrees off level. */
    private fun rough() {
        pen(MotionEvent.ACTION_DOWN, 300f, 500f)
        for (i in 1..30) { pen(MotionEvent.ACTION_MOVE, 300f + i * 20, 500f + i * 20f / 30 + (if (i in 1..29) i % 3 * 4 else 0)); pause(10) }
    }
    /** Every point lies on the line between the ends, unlike the wobbly stroke as drawn. */
    private fun straight(s: Stroke): Boolean {
        val (ax, ay, bx, by) = ends(s)
        return (0 until s.size).all { com.thoughtasylum.spacedout.core.Geometry.distanceToSegment(s.x(it), s.y(it), ax, ay, bx, by) < .1f }
    }
    private fun only(): Stroke = doc.index.all().single()
    private fun ends(s: Stroke) = listOf(s.x(0), s.y(0), s.x(s.size - 1), s.y(s.size - 1))

    @Test fun holdingStillStraightensAndLevels() {
        rough()
        for (i in 1..5) { pause(150); pen(MotionEvent.ACTION_MOVE, 900f + i % 2 * 5, 520f - i % 2 * 5) } // a trembling hand
        pause(400)
        pen(MotionEvent.ACTION_UP, 903f, 524f)
        val s = only()
        assertTrue((0 until s.size).all { s.y(it) == 500f })
        assertEquals(900f, s.x(s.size - 1), 6f)
        assertEquals(PenType.FOUNTAIN, s.style.pen)
        assertTrue(doc.undo()); assertEquals(0, doc.index.count) // one step
    }

    @Test fun keepHoldingToMoveTheEnd() {
        rough(); pause(1100)
        pen(MotionEvent.ACTION_MOVE, 700f, 900f); pen(MotionEvent.ACTION_UP, 700f, 900f)
        assertEquals(listOf(300f, 500f, 700f, 900f), ends(only())); assertTrue(straight(only()))
        // The next stroke is ordinary ink again.
        pen(MotionEvent.ACTION_DOWN, 100f, 1500f); pen(MotionEvent.ACTION_MOVE, 130f, 1560f); pen(MotionEvent.ACTION_UP, 130f, 1560f)
        assertEquals(2, doc.index.count)
    }

    @Test fun switchesTurnItOff() {
        view.snapLine = false
        rough(); pause(1100); pen(MotionEvent.ACTION_UP, 900f, 520f)
        assertEquals(520f, ends(only())[3], .01f); assertTrue(straight(only()))
        doc.undo(); view.smartLine = false
        rough(); pause(1100); pen(MotionEvent.ACTION_UP, 900f, 520f)
        assertFalse(straight(only()))
    }

    @Test fun liftingEarlyOrCancellingLeavesNoLine() {
        rough(); pause(500); pen(MotionEvent.ACTION_UP, 900f, 520f); pause(2000)
        assertFalse(straight(only()))
        doc.undo()
        rough(); pause(1100); pen(MotionEvent.ACTION_CANCEL, 900f, 520f)
        assertEquals(0, doc.index.count)
    }
}
