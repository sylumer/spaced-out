// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.store

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import java.io.File

/** Where canvases live: the shared Document folder once all-files access is granted, else app-private storage. */
object Library {
    fun granted(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else ctx.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun fallback(ctx: Context) = File(ctx.getExternalFilesDir(null), "canvases")

    fun root(ctx: Context): File =
        (if (granted(ctx)) File(Environment.getExternalStorageDirectory(), "Document") else fallback(ctx)).apply { mkdirs() }

    /** Where exports go: EXPORT/SpacedOut once access is granted, else the app's own folder. */
    fun exportDir(ctx: Context): File =
        (if (granted(ctx)) File(Environment.getExternalStorageDirectory(), "EXPORT/SpacedOut") else File(ctx.getExternalFilesDir(null), "export")).apply { mkdirs() }

    /** First free `base + tag(n) + ext` in [dir], n = 1, 2, 3... */
    fun unique(dir: File, base: String, ext: String, tag: (Int) -> String): File {
        var n = 1
        while (true) { val f = File(dir, base + tag(n) + ext); if (!f.exists()) return f; n++ }
    }

    /** Moves app-private canvases into Document once access is granted; source is deleted only after a size-matched copy. */
    fun migrate(ctx: Context) {
        if (!granted(ctx)) return
        val dst = root(ctx)
        fallback(ctx).listFiles { f -> f.isFile && f.extension == CanvasFile.EXTENSION }?.forEach { f ->
            try {
                val d = unique(dst, f.nameWithoutExtension, ".${CanvasFile.EXTENSION}") { if (it == 1) "" else " ($it)" }
                f.copyTo(d)
                if (d.length() == f.length()) f.delete() else d.delete()
            } catch (_: Exception) { }
        }
    }
}
