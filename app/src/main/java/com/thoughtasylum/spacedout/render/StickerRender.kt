// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.thoughtasylum.spacedout.core.Sticker
import java.io.File
import java.util.zip.ZipFile

/** Fills each stroke's contours even-odd in paint order onto a transparent bitmap of [scale] x the sticker size. */
fun Sticker.render(scale: Float): Bitmap {
    val bmp = Bitmap.createBitmap(maxOf(1, (width * scale).toInt()), maxOf(1, (height * scale).toInt()), Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp).apply { scale(scale, scale) }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val path = Path().apply { fillType = Path.FillType.EVEN_ODD }
    for (s in strokes) {
        path.rewind()
        for (p in s.polygons) {
            if (p.size < 4) continue
            path.moveTo(p[0], p[1])
            for (i in 2 until p.size step 2) path.lineTo(p[i], p[i + 1])
            path.close()
        }
        paint.color = Color.rgb(s.gray, s.gray, s.gray)
        c.drawPath(path, paint)
    }
    return bmp
}

/** `*.snstk` packs under [root], at most 3 folders deep. */
fun findPacks(root: File): List<File> =
    root.walkTopDown().maxDepth(3).filter { it.isFile && it.extension.lowercase() == "snstk" && !it.name.startsWith(".") }
        .sortedBy { it.name.lowercase() }.toList()

/** Sticker entry names inside a pack (read-only). */
fun stickerEntries(pack: File): List<String> = ZipFile(pack).use { z ->
    z.entries().asSequence().filter { !it.isDirectory && it.name.endsWith(".sticker") && !it.name.substringAfterLast('/').startsWith(".") }
        .map { it.name }.sortedBy { it.lowercase() }.toList()
}

fun readSticker(pack: File, entry: String): Sticker = ZipFile(pack).use { z -> Sticker.parse(z.getInputStream(z.getEntry(entry)).readBytes()) }
