// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val D = 1e-3f

fun stroke(id: Long, vararg xyp: Float, pen: PenType = PenType.FINELINER, w: Float = 2f) =
    Stroke(id, Style(pen, w, Ink.BLACK), xyp)

private fun assertBox(expected: Box, actual: Box) {
    assertEquals(expected.minX, actual.minX, D)
    assertEquals(expected.minY, actual.minY, D)
    assertEquals(expected.maxX, actual.maxX, D)
    assertEquals(expected.maxY, actual.maxY, D)
}

class BoxTest {
    @Test
    fun unionOfTwoBoxes() {
        assertBox(Box(0f, 0f, 20f, 15f), Box(0f, 0f, 10f, 10f).union(Box(5f, 5f, 20f, 15f)))
    }

    @Test
    fun unionWithEmptyReturnsOther() {
        val b = Box(1f, 2f, 3f, 4f)
        assertBox(b, b.union(Box.EMPTY))
        assertBox(b, Box.EMPTY.union(b))
    }

    @Test
    fun emptyBoxIsEmptyWithZeroWidth() {
        assertTrue(Box.EMPTY.isEmpty)
        assertEquals(0f, Box.EMPTY.width, D)
    }

    @Test
    fun intersectsTrueForOverlap() {
        assertTrue(Box(0f, 0f, 10f, 10f).intersects(Box(5f, 5f, 15f, 15f)))
    }

    @Test
    fun intersectsTrueForTouchingEdges() {
        assertTrue(Box(0f, 0f, 10f, 10f).intersects(Box(10f, 0f, 20f, 10f)))
    }

    @Test
    fun intersectsFalseWhenApart() {
        assertFalse(Box(0f, 0f, 10f, 10f).intersects(Box(20f, 20f, 30f, 30f)))
    }

    @Test
    fun intersectsFalseWithEmpty() {
        assertFalse(Box(0f, 0f, 10f, 10f).intersects(Box.EMPTY))
    }

    @Test
    fun inflateGrowsEachSide() {
        assertBox(Box(-2f, -2f, 12f, 12f), Box(0f, 0f, 10f, 10f).inflate(2f))
    }

    @Test
    fun inflateOfEmptyStaysEmpty() {
        assertTrue(Box.EMPTY.inflate(5f).isEmpty)
    }
}

class StrokeTest {
    @Test
    fun boundsOfHorizontalLineIncludeHalfWidth() {
        val s = stroke(1L, 0f, 0f, 1f, 10f, 0f, 1f, pen = PenType.FINELINER, w = 2f)
        assertBox(Box(-1f, -1f, 11f, 1f), s.bounds)
    }

    @Test
    fun movedOffsetsPointsKeepsStyleAndGetsNewId() {
        val s = stroke(1L, 0f, 0f, 0.5f, 10f, 5f, 0.5f)
        val m = s.moved(7L, 3f, -2f)
        assertEquals(7L, m.id)
        assertEquals(s.style, m.style)
        assertEquals(3f, m.x(0), D)
        assertEquals(-2f, m.y(0), D)
        assertEquals(13f, m.x(1), D)
        assertEquals(3f, m.y(1), D)
        assertEquals(0.5f, m.p(1), D)
    }

    @Test
    fun scaledDoublesCoordinatesAndWidth() {
        val s = stroke(1L, 0f, 0f, 1f, 10f, 0f, 1f, w = 2f)
        val sc = s.scaled(9L, 0f, 0f, 2f)
        assertEquals(9L, sc.id)
        assertEquals(20f, sc.x(1), D)
        assertEquals(0f, sc.y(1), D)
        assertEquals(4f, sc.style.width, D)
    }
}

class PensTest {
    private val fineline = Style(PenType.FINELINER, 2f, Ink.BLACK)

    @Test
    fun finelinerWidthIgnoresPressure() {
        assertEquals(2f, Pens.width(fineline, 0f), D)
        assertEquals(2f, Pens.width(fineline, 1f), D)
    }

    @Test
    fun ballpointWidthRangesFromEightToTwelvePercent() {
        val bp = Style(PenType.BALLPOINT, 10f, Ink.BLACK)
        assertEquals(8f, Pens.width(bp, 0f), D)
        assertEquals(12f, Pens.width(bp, 1f), D)
    }

    @Test
    fun fountainWidthRangesFromThirtyToSeventeenTenths() {
        val fo = Style(PenType.FOUNTAIN, 10f, Ink.BLACK)
        assertEquals(3f, Pens.width(fo, 0f), D)
        assertEquals(17f, Pens.width(fo, 1f), D)
    }

    @Test
    fun pressureAboveOneClampsToOne() {
        val fo = Style(PenType.FOUNTAIN, 10f, Ink.BLACK)
        assertEquals(17f, Pens.width(fo, 2f), D)
    }

    @Test
    fun maxWidthOfFountainIsSeventeenTimesNominalOverTen() {
        assertEquals(17f, Pens.maxWidth(Style(PenType.FOUNTAIN, 10f, Ink.BLACK)), D)
    }

    @Test
    fun fountainLongStraightStrokeTapersAtStartAndIsFullInMiddle() {
        val n = 101
        val xyp = FloatArray(n * 3)
        for (i in 0 until n) {
            xyp[i * 3] = i.toFloat()
            xyp[i * 3 + 1] = 0f
            xyp[i * 3 + 2] = 0.5f
        }
        val style = Style(PenType.FOUNTAIN, 2f, Ink.BLACK)
        val s = Stroke(1L, style, xyp)
        val full = Pens.width(style, 0.5f)
        val widths = Pens.widths(s)
        assertEquals(n, widths.size)
        assertEquals(0.25f * full, widths[0], D)
        assertEquals(full, widths[50], D)
    }

    @Test
    fun finelinerWidthsAreNominalAtEveryPoint() {
        val s = stroke(1L, 0f, 0f, 1f, 10f, 0f, 0.2f, 20f, 0f, 0.9f, 30f, 0f, 0.5f, 40f, 0f, 0f)
        val widths = Pens.widths(s)
        assertEquals(s.size, widths.size)
        for (w in widths) assertEquals(2f, w, D)
    }
}

class ViewportTest {
    @Test
    fun screenWorldRoundTrip() {
        val vp = Viewport(10f, 20f, 2f)
        assertEquals(37f, vp.toWorldX(vp.toScreenX(37f)), D)
        assertEquals(-5f, vp.toWorldY(vp.toScreenY(-5f)), D)
    }

    @Test
    fun visibleBoxMatchesScreenSizeOverScale() {
        assertBox(Box(0f, 0f, 50f, 25f), Viewport(0f, 0f, 2f).visible(100, 50))
    }

    @Test
    fun panByMovesContentRight() {
        val vp = Viewport()
        val before = vp.toScreenX(0f)
        val after = vp.panBy(10f, 0f).toScreenX(0f)
        assertEquals(before + 10f, after, D)
    }

    @Test
    fun zoomAboutKeepsWorldPointUnderAnchorFixed() {
        val vp = Viewport(10f, 20f, 2f)
        val sx = 100f
        val sy = 50f
        val wx = vp.toWorldX(sx)
        val wy = vp.toWorldY(sy)
        val z = vp.zoomAbout(sx, sy, 2f)
        assertEquals(4f, z.scale, D)
        assertEquals(wx, z.toWorldX(sx), D)
        assertEquals(wy, z.toWorldY(sy), D)
    }

    @Test
    fun zoomAboutClampsToMaxAndMinScale() {
        assertEquals(Viewport.MAX_SCALE, Viewport(0f, 0f, 1f).zoomAbout(0f, 0f, 1000f).scale, D)
        assertEquals(Viewport.MIN_SCALE, Viewport(0f, 0f, 1f).zoomAbout(0f, 0f, 0.0001f).scale, D)
    }

    @Test
    fun fitCentresBoxVertically() {
        val vp = Viewport.fit(Box(0f, 0f, 1000f, 500f), 1000, 1000, 0f)
        assertEquals(1f, vp.scale, D)
        assertEquals(500f, vp.toScreenY(250f), D)
    }

    @Test
    fun fitOfEmptyBoxIsDefaultViewport() {
        assertEquals(Viewport(), Viewport.fit(Box.EMPTY, 800, 600, 0f))
    }
}

class GeometryTest {
    @Test
    fun distanceToSegmentPerpendicular() {
        assertEquals(3f, Geometry.distanceToSegment(5f, 3f, 0f, 0f, 10f, 0f), D)
    }

    @Test
    fun distanceToSegmentBeyondEndpointUsesEndpoint() {
        assertEquals(5f, Geometry.distanceToSegment(13f, 4f, 0f, 0f, 10f, 0f), D)
    }

    @Test
    fun distanceToZeroLengthSegmentIsPointDistance() {
        assertEquals(5f, Geometry.distanceToSegment(3f, 4f, 0f, 0f, 0f, 0f), D)
    }

    @Test
    fun hitsTrueNearStrokeAndFalseFarAway() {
        val s = stroke(1L, 0f, 0f, 1f, 10f, 0f, 1f, w = 2f)
        assertTrue(Geometry.hits(s, 5f, 0.5f, 0f))
        assertFalse(Geometry.hits(s, 50f, 50f, 1f))
    }

    @Test
    fun eraseMiddlePointSplitsIntoTwoRuns() {
        val s = stroke(
            1L,
            0f, 0f, 1f, 10f, 0f, 1f, 20f, 0f, 1f, 30f, 0f, 1f, 40f, 0f, 1f,
        )
        val runs = Geometry.erase(s, 20f, 0f, 1f)
        assertNotNull(runs)
        assertEquals(2, runs!!.size)
        assertEquals(6, runs[0].size)
        assertEquals(6, runs[1].size)
        assertEquals(0f, runs[0][0], D)
        assertEquals(30f, runs[1][0], D)
    }

    @Test
    fun eraseFarAwayReturnsNull() {
        val s = stroke(1L, 0f, 0f, 1f, 10f, 0f, 1f, 20f, 0f, 1f, 30f, 0f, 1f)
        assertNull(Geometry.erase(s, 500f, 500f, 1f))
    }

    @Test
    fun eraseRemovingAllPointsReturnsEmptyList() {
        val s = stroke(1L, 0f, 0f, 1f, 10f, 0f, 1f, 20f, 0f, 1f, 30f, 0f, 1f)
        val runs = Geometry.erase(s, 15f, 0f, 100f)
        assertNotNull(runs)
        assertTrue(runs!!.isEmpty())
    }

    @Test
    fun inPolygonInsideAndOutsideSquare() {
        val square = floatArrayOf(0f, 0f, 10f, 0f, 10f, 10f, 0f, 10f)
        assertTrue(Geometry.inPolygon(square, 5f, 5f))
        assertFalse(Geometry.inPolygon(square, 15f, 5f))
    }

    @Test
    fun inPolygonWithTwoVerticesIsFalse() {
        val line = floatArrayOf(0f, 0f, 10f, 10f)
        assertFalse(Geometry.inPolygon(line, 5f, 5f))
    }

    @Test
    fun lassoedWhenMoreThanHalfInside() {
        val square = floatArrayOf(0f, 0f, 10f, 0f, 10f, 10f, 0f, 10f)
        val threeIn = stroke(1L, 1f, 1f, 1f, 2f, 2f, 1f, 3f, 3f, 1f, 20f, 20f, 1f)
        assertTrue(Geometry.lassoed(threeIn, square))
    }

    @Test
    fun notLassoedWhenOnlyOneOfFourInside() {
        val square = floatArrayOf(0f, 0f, 10f, 0f, 10f, 10f, 0f, 10f)
        val oneIn = stroke(1L, 1f, 1f, 1f, 20f, 20f, 1f, 30f, 30f, 1f, 40f, 40f, 1f)
        assertFalse(Geometry.lassoed(oneIn, square))
    }
}

class SpatialIndexTest {
    @Test
    fun addThenQueryFindsStroke() {
        val idx = SpatialIndex()
        val s = stroke(1L, 0f, 0f, 1f, 10f, 0f, 1f)
        idx.add(s)
        assertEquals(1, idx.count)
        val hits = idx.query(Box(0f, 0f, 5f, 5f))
        assertEquals(1, hits.size)
        assertEquals(1L, hits[0].id)
    }

    @Test
    fun queryFarAwayIsEmpty() {
        val idx = SpatialIndex()
        idx.add(stroke(1L, 0f, 0f, 1f, 10f, 0f, 1f))
        assertTrue(idx.query(Box(5000f, 5000f, 5100f, 5100f)).isEmpty())
    }

    @Test
    fun strokeSpanningSeveralCellsReturnedOnce() {
        val idx = SpatialIndex()
        idx.add(stroke(1L, 0f, 0f, 1f, 3000f, 0f, 1f))
        val hits = idx.query(Box(-10f, -10f, 4000f, 10f))
        assertEquals(1, hits.size)
        assertEquals(1L, hits[0].id)
    }

    @Test
    fun removeMakesStrokeDisappear() {
        val idx = SpatialIndex()
        val s = stroke(1L, 0f, 0f, 1f, 10f, 0f, 1f)
        idx.add(s)
        idx.remove(s)
        assertTrue(idx.query(Box(-100f, -100f, 100f, 100f)).isEmpty())
        assertNull(idx.get(1L))
        assertEquals(0, idx.count)
    }

    @Test
    fun allIsSortedById() {
        val idx = SpatialIndex()
        idx.add(stroke(3L, 0f, 0f, 1f, 1f, 0f, 1f))
        idx.add(stroke(1L, 0f, 0f, 1f, 1f, 0f, 1f))
        idx.add(stroke(2L, 0f, 0f, 1f, 1f, 0f, 1f))
        assertEquals(listOf(1L, 2L, 3L), idx.all().map { it.id })
    }

    @Test
    fun boundsIsUnionOfStrokeBounds() {
        val idx = SpatialIndex()
        idx.add(stroke(1L, 0f, 0f, 1f, 10f, 0f, 1f))
        idx.add(stroke(2L, 100f, 100f, 1f, 110f, 100f, 1f))
        assertBox(Box(-1f, -1f, 111f, 101f), idx.bounds())
    }

    @Test
    fun boundsIsEmptyWhenNoStrokes() {
        assertTrue(SpatialIndex().bounds().isEmpty)
    }
}

class DocumentTest {
    private fun addOf(s: Stroke) = Change(emptyList(), listOf(s))

    @Test
    fun applyAddsToIndexAndNotifiesOnce() {
        val doc = Document()
        var calls = 0
        doc.onChange = { calls++ }
        doc.apply(addOf(stroke(1L, 0f, 0f, 1f, 10f, 0f, 1f)))
        assertEquals(1, doc.index.count)
        assertEquals(1, calls)
    }

    @Test
    fun undoRemovesAddedStroke() {
        val doc = Document()
        doc.apply(addOf(stroke(1L, 0f, 0f, 1f, 10f, 0f, 1f)))
        assertTrue(doc.undo())
        assertEquals(0, doc.index.count)
    }

    @Test
    fun redoRestoresStroke() {
        val doc = Document()
        doc.apply(addOf(stroke(1L, 0f, 0f, 1f, 10f, 0f, 1f)))
        doc.undo()
        assertTrue(doc.canRedo)
        assertTrue(doc.redo())
        assertEquals(1, doc.index.count)
    }

    @Test
    fun undoWithNothingReturnsFalse() {
        assertFalse(Document().undo())
    }

    @Test
    fun newApplyAfterUndoClearsRedo() {
        val doc = Document()
        doc.apply(addOf(stroke(1L, 0f, 0f, 1f, 10f, 0f, 1f)))
        doc.undo()
        doc.apply(addOf(stroke(2L, 0f, 0f, 1f, 10f, 0f, 1f)))
        assertFalse(doc.canRedo)
    }

    @Test
    fun historyLimitDropsOldestChanges() {
        val doc = Document(historyLimit = 2)
        doc.apply(addOf(stroke(1L, 0f, 0f, 1f, 10f, 0f, 1f)))
        doc.apply(addOf(stroke(2L, 0f, 0f, 1f, 10f, 0f, 1f)))
        doc.apply(addOf(stroke(3L, 0f, 0f, 1f, 10f, 0f, 1f)))
        assertTrue(doc.undo())
        assertTrue(doc.undo())
        assertFalse(doc.undo())
    }

    @Test
    fun loadDoesNotNotifyOrEnableUndo() {
        val doc = Document()
        var calls = 0
        doc.onChange = { calls++ }
        doc.load(listOf(stroke(1L, 0f, 0f, 1f, 10f, 0f, 1f)))
        assertEquals(0, calls)
        assertFalse(doc.canUndo)
        assertEquals(1, doc.index.count)
    }

    @Test
    fun nextIdAfterLoadIsGreaterThanLoadedIds() {
        val doc = Document()
        doc.load(listOf(stroke(5L, 0f, 0f, 1f, 1f, 0f, 1f), stroke(9L, 0f, 0f, 1f, 1f, 0f, 1f)))
        assertTrue(doc.nextId() > 9L)
    }

    @Test
    fun movedAndScaledKeepImageAndMoveCorners() {
        val png = byteArrayOf(1, 2, 3)
        val img = Stroke(1L, Style(PenType.FINELINER, 0f, Ink.BLACK),
            floatArrayOf(0f, 0f, 0f, 10f, 0f, 0f, 10f, 5f, 0f, 0f, 5f, 0f), png)
        val m = img.moved(2L, 3f, 4f)
        assertTrue(m.isImage && m.image === png)
        assertEquals(13f, m.x(1), 0f); assertEquals(9f, m.y(2), 0f)
        val sc = img.scaled(3L, 0f, 0f, 2f)
        assertTrue(sc.image === png)
        assertEquals(20f, sc.x(1), 0f); assertEquals(10f, sc.y(2), 0f)
    }
}
