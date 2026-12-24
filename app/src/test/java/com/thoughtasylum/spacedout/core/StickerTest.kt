// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class StickerTest {
    private class Out {
        val b = ByteArrayOutputStream()
        fun int(v: Int) = apply { b.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()) }
        fun float(v: Float) = int(v.toRawBits())
        fun raw(a: ByteArray) = apply { b.write(a) }
        fun zeros(n: Int) = raw(ByteArray(n))
        fun block(a: ByteArray) = int(a.size).raw(a)
        val size get() = b.size()
        fun bytes(): ByteArray = b.toByteArray()
    }

    private fun stroke(gray: Int, points: Int, polygons: List<FloatArray>): ByteArray = Out().apply {
        zeros(4); int(gray); zeros(0xd4 - 8)
        int(points); zeros(8 * points)
        int(points); zeros(2 * points)      // pressure
        int(points); zeros(4 * points)      // tilt
        int(points); zeros(points)          // flags
        zeros(74)
        int(polygons.size)
        for (p in polygons) { int(p.size / 2); p.forEach { float(it) } }
    }.bytes()

    /** Builds a sticker file from scratch, so no real sticker artwork is needed in the repo. */
    private fun sticker(version: String, rect: String, strokes: List<ByteArray>): ByteArray = Out().apply {
        raw("stckSN_FILE_VER_$version".toByteArray())
        block("<FILE_TYPE:STICKER>".toByteArray())
        val trails = size
        block(Out().apply { int(strokes.size); strokes.forEach { block(it) } }.bytes())
        val r = size
        block(rect.toByteArray())
        val foot = size
        block("<STICKERRECT:$r><STICKERTRAILS:$trails>".toByteArray())
        raw("tail".toByteArray()); int(foot)
    }.bytes()

    private val triangle = floatArrayOf(10f, 10f, 90f, 10f, 50f, 80f)
    private val square = floatArrayOf(20f, 20f, 60f, 20f, 60f, 60f, 20f, 60f)

    @Test fun readsSizeGreysAndContours() {
        for (version in listOf("20260016", "20230015")) {
            val s = Sticker.parse(sticker(version, "0,0,180,120",
                listOf(stroke(0, 5, listOf(triangle)), stroke(0x9d, 0, listOf(square, triangle)))))
            assertEquals(180, s.width); assertEquals(120, s.height)
            assertEquals(listOf(0, 0x9d), s.strokes.map { it.gray })
            assertEquals(listOf(1, 2), s.strokes.map { it.polygons.size })
            assertArrayEquals(triangle, s.strokes[0].polygons[0], 0f)
            assertArrayEquals(square, s.strokes[1].polygons[0], 0f)
            assertArrayEquals(triangle, s.strokes[1].polygons[1], 0f)
        }
    }

    @Test(expected = IllegalArgumentException::class) fun rejectsTruncatedFile() {
        val d = sticker("20260016", "0,0,180,180", listOf(stroke(0, 5, listOf(triangle))))
        Sticker.parse(d.copyOf(d.size / 2))
    }

    @Test(expected = IllegalArgumentException::class) fun rejectsEmptySize() {
        Sticker.parse(sticker("20260016", "0,0,0,0", emptyList()))
    }

    @Test(expected = IllegalArgumentException::class) fun garbage() { Sticker.parse(ByteArray(100)) }
}
