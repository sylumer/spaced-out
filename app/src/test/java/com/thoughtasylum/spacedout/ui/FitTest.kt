// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.ui

import android.app.Activity
import android.graphics.Rect
import android.view.View
import com.thoughtasylum.spacedout.core.Box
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class FitTest {
    private val ctx = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val w = 1920
    private val h = 2560

    /** Where the drawing lands on screen after Fit, with [bars] in the way. */
    private fun fit(clear: Boolean, vararg bars: Rect): Box {
        val doc = Document()
        doc.load(listOf(Stroke(1L, Style(PenType.FINELINER, 4f, 0), floatArrayOf(-900f, -700f, 1f, 5000f, 7600f, 1f))))
        val v = CanvasView(ctx, doc)
        v.layout(0, 0, w, h)
        v.setInkExclusions(bars.toList())
        v.fitAll(clear)
        val b = doc.index.bounds(); val p = v.viewport
        return Box(p.toScreenX(b.minX), p.toScreenY(b.minY), p.toScreenX(b.maxX), p.toScreenY(b.maxY))
    }

    @Test fun fitKeepsClearOfTheBarsOnEveryEdge() {
        val bottom = Rect(0, h - 115, w, h)
        for (bars in listOf(
            listOf(Rect(0, 0, 115, h), Rect(115, h - 115, w, h)),
            listOf(Rect(w - 115, 0, w, h), Rect(0, h - 115, w - 115, h)),
            listOf(Rect(0, 0, w, 115), bottom),
            listOf(bottom, Rect(0, h - 230, w, h - 115)),
            listOf(bottom), // toolbar hidden
        )) {
            val b = fit(true, *bars.toTypedArray())
            for (r in bars) assertFalse("$b is behind $r", b.minX < r.right && b.maxX > r.left && b.minY < r.bottom && b.maxY > r.top)
            assertTrue("$b is off the screen", b.minX >= 0 && b.minY >= 0 && b.maxX <= w && b.maxY <= h)
        }
    }

    @Test fun fitUsesTheWholeScreenWhenTheSettingIsOff() {
        val b = fit(false, Rect(0, 0, 115, h))
        assertEquals(w / 2f, b.centerX, 0.5f)
        assertTrue("$b", b.minX < 115)
    }

    @Test fun theSettingStartsOnAndItsRowSwitchesIt() {
        val prefs = Prefs(ctx)
        assertTrue(prefs.fitClear)
        val card = SettingsPopup(ctx, prefs, {}) {}.cards.single()
        for (expected in listOf(false, true)) {
            val found = ArrayList<View>()
            card.findViewsWithText(found, "Fit avoids the toolbar", View.FIND_VIEWS_WITH_TEXT)
            (found.single().parent as View).performClick()
            assertEquals(expected, Prefs(ctx).fitClear)
        }
    }
}
