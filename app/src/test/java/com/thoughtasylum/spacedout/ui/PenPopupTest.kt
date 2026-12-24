// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.ui

import android.app.Activity
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import com.thoughtasylum.spacedout.core.Document
import com.thoughtasylum.spacedout.core.Presets
import com.thoughtasylum.spacedout.core.Units
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1024dp-h1365dp-300dpi")
class PenPopupTest {
    private val ctx = Robolectric.buildActivity(Activity::class.java).setup().get()

    private fun layOut(v: Card) {
        v.measure(MeasureSpec.makeMeasureSpec(v.widthPx, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(2400, MeasureSpec.AT_MOST))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
    }

    /** Sends a tap through [root] as the screen would, so a child that swallows touches is noticed. */
    private fun tap(root: ViewGroup, x: Float, y: Float) {
        val t = SystemClock.uptimeMillis()
        for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) MotionEvent.obtain(t, t, a, x, y, 0).also { root.dispatchTouchEvent(it); it.recycle() }
        ShadowLooper.idleMainLooper()
    }

    private fun centreIn(root: ViewGroup, v: View): Pair<Float, Float> {
        val r = android.graphics.Rect(0, 0, v.width, v.height)
        root.offsetDescendantRectToMyCoords(v, r)
        return r.exactCenterX() to r.exactCenterY()
    }

    @Test fun tappingAPresetSizeOrItsLabelSelectsIt() {
        val tb = ToolbarView(ctx, CanvasView(ctx, Document()), Prefs(ctx))
        val card = PenPopup(ctx, tb).cards[1]
        ctx.setContentView(card) // clicks are only delivered to a view in a window
        for (part in listOf(1, 0)) for (i in Presets.PEN_MM.indices.reversed()) { // 0 is the circle, 1 the number under it
            tb.updateSlot(tb.active, tb.slots[tb.active].copy(width = Units.mm(2f)))
            layOut(card)
            val cell = ((card.getChildAt(0) as ViewGroup).getChildAt(i) as ViewGroup).getChildAt(0) as ViewGroup
            val (x, y) = centreIn(card, cell.getChildAt(part))
            tap(card, x, y)
            assertEquals("preset $i part $part", Units.mm(Presets.PEN_MM[i]), tb.slots[tb.active].width, 0.001f)
        }
    }
}
