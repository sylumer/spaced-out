// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** One sticker stroke: grey 0..255 and its contour polygons (x,y pairs), to be filled even-odd. */
class StickerStroke(val gray: Int, val polygons: List<FloatArray>)

/** A parsed Supernote `.sticker`: size in px (300 ppi) and strokes in paint order. */
class Sticker(val width: Int, val height: Int, val strokes: List<StickerStroke>) {
    companion object {
        /** Throws on malformed input. Reads only the header, footer offsets, RECT and TRAILS contours. */
        fun parse(d: ByteArray): Sticker = try {
            val b = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN)
            val magic = String(d, 0, 24, Charsets.ISO_8859_1)
            require(magic == "stckSN_FILE_VER_20260016" || magic == "stckSN_FILE_VER_20230015") { "not a sticker" }
            val foot = b.getInt(d.size - 4)
            val tags = String(d, foot + 4, d.size - 8 - (foot + 4), Charsets.ISO_8859_1)
            fun block(tag: String): ByteBuffer {
                val off = Regex("<$tag:(\\d+)>").find(tags)!!.groupValues[1].toInt()
                return ByteBuffer.wrap(d, off + 4, b.getInt(off)).slice().order(ByteOrder.LITTLE_ENDIAN)
            }
            val r = String(block("STICKERRECT").let { ByteArray(it.remaining()).also(it::get) }).split(',').map { it.trim().toInt() }
            val w = r[2] - r[0]; val h = r[3] - r[1]
            require(w > 0 && h > 0 && w <= 8000 && h <= 8000) { "bad rect" }
            val t = block("STICKERTRAILS")
            val strokes = List(t.getInt()) {
                val size = t.getInt(); val start = t.position()
                val p = t.slice().apply { limit(size) }.order(ByteOrder.LITTLE_ENDIAN)
                t.position(start + size)
                val n = p.getInt(0xd4)
                // header 0xd8, n pen points (8 B), pressure, tilt, flags (each prefixed by u32 count), 74 B skipped
                var o = 0xd8 + 8 * n + 4 + 2 * n + 4 + 4 * n + 4 + n + 74
                val k = p.getInt(o); o += 4
                val polys = List(k) {
                    val m = p.getInt(o); o += 4
                    require(m in 0..1_000_000)
                    FloatArray(m * 2) { i -> p.getFloat(o + 4 * i) }.also { o += 8 * m }
                }
                StickerStroke(p.getInt(4) and 0xff, polys)
            }
            Sticker(w, h, strokes)
        } catch (e: RuntimeException) { throw IllegalArgumentException("bad sticker", e) }
    }
}
