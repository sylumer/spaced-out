// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.export

import com.thoughtasylum.spacedout.core.Box
import com.thoughtasylum.spacedout.core.PenType
import com.thoughtasylum.spacedout.core.Stroke
import com.thoughtasylum.spacedout.core.Style
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Locale

class ExportTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun s(id: Long, pen: PenType, w: Float, gray: Int, vararg xyp: Float) = Stroke(id, Style(pen, w, gray), xyp)

    @Test
    fun svgStartsWithSvgAndViewBoxMatchesAreaSize() {
        val area = Box(10f, 20f, 310f, 220f)
        val out = Svg.render(listOf(s(1, PenType.FINELINER, 2f, 0, 20f, 30f, 1f, 40f, 50f, 1f)), area)
        assertTrue(out.startsWith("<svg"))
        assertTrue(out.contains("viewBox=\"0 0 300 200\""))
    }

    @Test
    fun svgWidthAndHeightAreInMillimetres() {
        val out = Svg.render(emptyList(), Box(0f, 0f, 300f, 600f))
        // 300 dpi units -> mm, rounded to 2 decimals: 300 * 25.4 / 300 = 25.40, 600 -> 50.80
        assertTrue(out.contains("width=\"25.40mm\""))
        assertTrue(out.contains("height=\"50.80mm\""))
    }

    @Test
    fun fineLinerIsOnePolylineAndBallpointIsTwoLines() {
        val area = Box(0f, 0f, 300f, 300f)
        val fine = Svg.render(listOf(s(1, PenType.FINELINER, 2f, 0, 10f, 10f, 1f, 20f, 20f, 1f, 30f, 10f, 1f)), area)
        assertEquals(1, fine.split("<polyline").size - 1)

        val ball = Svg.render(listOf(s(1, PenType.BALLPOINT, 2f, 0, 10f, 10f, 1f, 20f, 20f, 1f, 30f, 10f, 1f)), area)
        assertEquals(2, ball.split("<line ").size - 1)
    }

    @Test
    fun coordinatesAreRelativeToAreaOrigin() {
        val area = Box(100f, 200f, 400f, 800f)
        val out = Svg.render(listOf(s(1, PenType.FINELINER, 2f, 0, 110f, 220f, 1f, 130f, 240f, 1f)), area)
        assertTrue(out.contains("10,20"))
        assertTrue(out.contains("30,40"))
    }

    @Test
    fun highlighterIsDrawnBeforeInkEvenWithLargerId() {
        val area = Box(0f, 0f, 300f, 300f)
        val out = Svg.render(
            listOf(
                s(1, PenType.FINELINER, 2f, 0, 10f, 10f, 1f, 20f, 20f, 1f),
                s(9, PenType.HIGHLIGHTER, 20f, 0xC9, 10f, 10f, 1f, 50f, 50f, 1f),
            ),
            area,
        )
        val highlighterAt = out.indexOf("stroke-width=\"20\"")
        val inkAt = out.indexOf("points=\"10,10 20,20\"")
        assertTrue(highlighterAt >= 0 && inkAt >= 0)
        assertTrue(highlighterAt < inkAt)
    }

    @Test
    fun grayIsRenderedAsRgb() {
        val out = Svg.render(listOf(s(1, PenType.FINELINER, 2f, 0x9D, 10f, 10f, 1f, 20f, 20f, 1f)), Box(0f, 0f, 300f, 300f))
        assertTrue(out.contains("rgb(157,157,157)"))
    }

    @Test
    fun singlePointStrokeIsCircle() {
        val out = Svg.render(listOf(s(1, PenType.FINELINER, 2f, 0, 10f, 10f, 1f)), Box(0f, 0f, 300f, 300f))
        assertTrue(out.contains("<circle"))
    }

    @Test
    fun emptyStrokeListProducesValidSvg() {
        val out = Svg.render(emptyList(), Box(0f, 0f, 300f, 300f))
        assertTrue(out.startsWith("<svg"))
        assertTrue(out.trimEnd().endsWith("</svg>"))
    }

    @Test
    fun boundsIsUnionOfStrokeBoundsInflatedByMargin() {
        val a = s(1, PenType.FINELINER, 2f, 0, 0f, 0f, 1f, 10f, 10f, 1f)
        val b = s(2, PenType.FINELINER, 4f, 0, 50f, -20f, 1f, 60f, 30f, 1f)
        val expected = a.bounds.union(b.bounds).inflate(10f)
        assertEquals(expected, Exporter.bounds(listOf(a, b), 10f))
        assertFalse(Exporter.bounds(listOf(a, b), 10f).isEmpty)
        assertTrue(Exporter.bounds(emptyList(), 10f).isEmpty)
    }

    @Test
    fun targetAddsSuffixWhenNameIsTaken() {
        val dir = tmp.root
        val first = Exporter.target(dir, "name", "png")
        assertEquals("name.png", first.name)
        first.createNewFile()

        val second = Exporter.target(dir, "name", "png")
        assertEquals("name (2).png", second.name)
        second.createNewFile()

        assertEquals("name (3).png", Exporter.target(dir, "name", "png").name)
    }

    private fun fakePng(w: Int, h: Int) = ByteArray(24).also {
        java.nio.ByteBuffer.wrap(it).putInt(16, w).putInt(20, h)
    }

    @Test
    fun svgEmitsImageWithMatrixFromCorners() {
        // 100x50 px image placed at (10,20), drawn at 200x100 (scale 2), area origin (0,0)
        val img = Stroke(1L, Style(PenType.FINELINER, 0f, 0),
            floatArrayOf(10f, 20f, 0f, 210f, 20f, 0f, 210f, 120f, 0f, 10f, 120f, 0f), fakePng(100, 50))
        val out = Svg.render(listOf(img), Box(0f, 0f, 300f, 300f))
        assertTrue(out.contains("<image width=\"100\" height=\"50\" href=\"data:image/png;base64,"))
        assertTrue(out.contains("transform=\"matrix(2 0 0 2 10 20)\""))
    }
}
