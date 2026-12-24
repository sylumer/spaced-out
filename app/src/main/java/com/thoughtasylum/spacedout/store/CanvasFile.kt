// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.store

import com.thoughtasylum.spacedout.core.Change
import com.thoughtasylum.spacedout.core.PenType
import com.thoughtasylum.spacedout.core.Stroke
import com.thoughtasylum.spacedout.core.Style
import android.database.sqlite.SQLiteDatabase
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.io.Closeable
import java.io.File

/**
 * One canvas = one SQLite file (`*.spaced`). Format is documented in docs/FORMAT.md.
 *
 * Schema (PRAGMA user_version = [FORMAT_VERSION]):
 *   meta(key TEXT PRIMARY KEY, value TEXT NOT NULL)
 *   items(id INTEGER PRIMARY KEY, kind INTEGER NOT NULL, pen INTEGER NOT NULL, width REAL NOT NULL,
 *         gray INTEGER NOT NULL, points BLOB NOT NULL, data BLOB)  -- kind 0 = stroke, 1 = image (data = PNG)
 *   thumb(id INTEGER PRIMARY KEY CHECK (id = 0), png BLOB NOT NULL)
 *
 * Rollback journal (default DELETE mode), not WAL: WAL leaves -wal/-shm files beside the canvas
 * in the user's Document folder and confuses sync. Every [apply] is one transaction, so a crash
 * loses at most the stroke being written.
 */
class CanvasFile private constructor(val file: File, private val db: SQLiteDatabase) : Closeable {

    /** All strokes, ordered by id. Rows with an unknown kind are skipped (forward compatibility). */
    fun loadStrokes(): List<Stroke> {
        val out = ArrayList<Stroke>()
        db.rawQuery("SELECT id, pen, width, gray, points, data FROM items WHERE kind IN (0, 1) ORDER BY id", null).use { c ->
            while (c.moveToNext()) {
                out.add(Stroke(c.getLong(0), Style(PenType.of(c.getInt(1)), c.getFloat(2), c.getInt(3)),
                    PointCodec.decode(c.getBlob(4)), if (c.isNull(5)) null else c.getBlob(5)))
            }
        }
        return out
    }

    /** Deletes [Change.removed] by id and inserts [Change.added], in one transaction. */
    fun apply(change: Change) {
        val del = db.compileStatement("DELETE FROM items WHERE id = ?")
        val ins = db.compileStatement("INSERT OR REPLACE INTO items(id, kind, pen, width, gray, points, data) VALUES (?, ?, ?, ?, ?, ?, ?)")
        try {
            db.beginTransaction()
            try {
                for (s in change.removed) { del.bindLong(1, s.id); del.executeUpdateDelete() }
                for (s in change.added) {
                    ins.bindLong(1, s.id)
                    ins.bindLong(2, if (s.isImage) 1 else 0)
                    ins.bindLong(3, s.style.pen.id.toLong())
                    ins.bindDouble(4, s.style.width.toDouble())
                    ins.bindLong(5, s.style.gray.toLong())
                    ins.bindBlob(6, PointCodec.encode(s.points))
                    if (s.image != null) ins.bindBlob(7, s.image) else ins.bindNull(7)
                    ins.executeInsert()
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } finally {
            del.close(); ins.close()
        }
    }

    fun meta(key: String): String? =
        db.rawQuery("SELECT value FROM meta WHERE key = ?", arrayOf(key)).use { if (it.moveToFirst()) it.getString(0) else null }

    fun setMeta(key: String, value: String) {
        db.execSQL("INSERT OR REPLACE INTO meta(key, value) VALUES (?, ?)", arrayOf(key, value))
    }

    fun thumbnail(): ByteArray? =
        db.rawQuery("SELECT png FROM thumb WHERE id = 0", null).use { if (it.moveToFirst()) it.getBlob(0) else null }

    fun setThumbnail(png: ByteArray) {
        db.execSQL("INSERT OR REPLACE INTO thumb(id, png) VALUES (0, ?)", arrayOf<Any>(png))
    }

    override fun close() {
        if (db.isOpen) db.close()
    }

    companion object {
        const val FORMAT_VERSION = 2
        const val EXTENSION = "spaced"

        /**
         * Opens [file], creating it with the schema if missing. Throws [IllegalStateException] if the
         * file's user_version is newer than [FORMAT_VERSION] (made by a newer app; never modify it).
         */
        fun open(file: File): CanvasFile {
            val db = SQLiteDatabase.openOrCreateDatabase(file, null)
            try {
                // Android 9+ silently applies "compatibility WAL"; this also turns that off.
                db.disableWriteAheadLogging()
                // Android's default is TRUNCATE, which leaves an empty -journal file beside the canvas.
                db.rawQuery("PRAGMA journal_mode = DELETE", null).use { it.moveToFirst() }
                val v = db.version
                check(v <= FORMAT_VERSION) { "Canvas format $v is newer than supported $FORMAT_VERSION" }
                if (v == 0) {
                    db.beginTransaction()
                    try {
                        db.execSQL("CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT NOT NULL)")
                        db.execSQL("CREATE TABLE items(id INTEGER PRIMARY KEY, kind INTEGER NOT NULL, pen INTEGER NOT NULL, " +
                            "width REAL NOT NULL, gray INTEGER NOT NULL, points BLOB NOT NULL, data BLOB)")
                        db.execSQL("CREATE TABLE thumb(id INTEGER PRIMARY KEY CHECK (id = 0), png BLOB NOT NULL)")
                        db.version = FORMAT_VERSION
                        db.setTransactionSuccessful()
                    } finally {
                        db.endTransaction()
                    }
                }
                if (v == 1) {
                    db.beginTransaction()
                    try {
                        db.execSQL("ALTER TABLE items ADD COLUMN data BLOB")
                        db.version = FORMAT_VERSION
                        db.setTransactionSuccessful()
                    } finally {
                        db.endTransaction()
                    }
                }
                db.rawQuery("PRAGMA synchronous = NORMAL", null).close()
                return CanvasFile(file, db)
            } catch (e: Throwable) {
                db.close()
                throw e
            }
        }
    }
}

/** Little-endian float32 encoding of a stroke's x, y, pressure triples. Pure; no Android. */
object PointCodec {
    fun encode(points: FloatArray): ByteArray {
        val bb = ByteBuffer.allocate(points.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        bb.asFloatBuffer().put(points)
        return bb.array()
    }
    /** Throws [IllegalArgumentException] if [bytes] length is not a multiple of 12. */
    fun decode(bytes: ByteArray): FloatArray {
        require(bytes.size % 12 == 0) { "point blob length ${bytes.size} is not a multiple of 12" }
        val out = FloatArray(bytes.size / 4)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(out)
        return out
    }
}
