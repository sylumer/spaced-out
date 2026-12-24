// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.View.MeasureSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w1024dp-h1365dp-300dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AboutTest {
    private val ctx = Robolectric.buildActivity(Activity::class.java).setup().get()

    /** Lays out [v] and draws it to build/previews/[name].png, so the popup can be looked at without a device. */
    private fun draw(v: Card, name: String) {
        v.measure(MeasureSpec.makeMeasureSpec(v.widthPx, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(HEIGHT, MeasureSpec.AT_MOST))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File("build/previews").apply { mkdirs() }.resolve("$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun settingsShowsVersionAndOpensLicences() {
        var opened = false
        val card = SettingsPopup(ctx, Prefs(ctx), { opened = true }) {}.cards.single()
        draw(card, "settings")
        val found = ArrayList<View>()
        val version = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
        card.findViewsWithText(found, "Spaced Out $version", View.FIND_VIEWS_WITH_TEXT)
        assertEquals(1, found.size)
        found.clear(); card.findViewsWithText(found, "Licences", View.FIND_VIEWS_WITH_TEXT)
        found.single().performClick()
        assertTrue(opened)
    }

    @Test fun licencesPagesHoldEveryTextInFull() {
        for ((height, name) in listOf(HEIGHT to "portrait", 1700 to "landscape")) {
            val p = LicencesPopup(ctx, height)
            val all = StringBuilder()
            for (i in 0 until p.pages) {
                p.show(i); all.append(p.pageText(i))
                if (i < 2) draw(p.cards.single(), "licences-$name-$i") else draw(p.cards.single(), "licences-last")
                assertTrue("page $i is cut off", p.text.layout.height <= p.text.height)
                assertTrue("card too tall", p.cards.single().height <= height)
            }
            for (f in listOf("NOTICE", "LINEAGE-AND-ATTRIBUTION.md", "THIRD-PARTY-NOTICES.md", "LICENSE"))
                assertTrue(f, words(all).contains(words(File("../$f").readText())))
            assertEquals("${p.pages} / ${p.pages}", p.count.text)
        }
    }

    private fun words(s: CharSequence) = s.trim().replace(Regex("\\s+"), " ")

    private companion object { const val HEIGHT = 2400 }
}
