package com.thoughtasylum.spacedout.store

import android.database.sqlite.SQLiteDatabase
import com.thoughtasylum.spacedout.core.Change
import com.thoughtasylum.spacedout.core.Ink
import com.thoughtasylum.spacedout.core.PenType
import com.thoughtasylum.spacedout.core.Stroke
import com.thoughtasylum.spacedout.core.Style
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CanvasFileTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val points3 = floatArrayOf(1f, 2f, 0.5f, 3f, 4f, 0.25f, 5f, 6f, 1f)

    private fun stroke(
        id: Long,
        pen: PenType = PenType.FINELINER,
        width: Float = 2f,
        gray: Int = Ink.BLACK,
        pts: FloatArray = points3,
    ) = Stroke(id, Style(pen, width, gray), pts.copyOf())

    private fun newFile(name: String = "canvas.${CanvasFile.EXTENSION}"): File =
        File(tmp.root, name)

    private fun assertSameStroke(expected: Stroke, actual: Stroke) {
        assertEquals(expected.id, actual.id)
        assertEquals(expected.style.pen, actual.style.pen)
        assertEquals(expected.style.width, actual.style.width, 0f)
        assertEquals(expected.style.gray, actual.style.gray)
        assertArrayEquals(expected.points, actual.points, 0f)
    }

    @Test
    fun pointCodecRoundTripIsExact() {
        val bytes = PointCodec.encode(points3)
        assertEquals(points3.size / 3 * 12, bytes.size)
        assertArrayEquals(points3, PointCodec.decode(bytes), 0f)
    }

    @Test
    fun pointCodecDecodeRejectsBadLength() {
        assertThrows(IllegalArgumentException::class.java) {
            PointCodec.decode(ByteArray(11))
        }
    }

    @Test
    fun openNewFileCreatesItAndIsEmpty() {
        val file = newFile()
        assertTrue(!file.exists())
        val canvas = CanvasFile.open(file)
        assertTrue(file.exists())
        assertTrue(canvas.loadStrokes().isEmpty())
        canvas.close()
    }

    @Test
    fun strokesSurviveReopenInIdOrder() {
        val file = newFile()
        val s1 = stroke(1L, PenType.BALLPOINT, 3.5f, Ink.DARK_GREY)
        val s2 = stroke(2L, PenType.HIGHLIGHTER, 12f, Ink.LIGHT_GREY, floatArrayOf(7f, 8f, 0.1f))

        CanvasFile.open(file).use { it.apply(Change(emptyList(), listOf(s1, s2))) }

        CanvasFile.open(file).use { canvas ->
            val loaded = canvas.loadStrokes()
            assertEquals(2, loaded.size)
            assertSameStroke(s1, loaded[0])
            assertSameStroke(s2, loaded[1])
        }
    }

    @Test
    fun removedStrokeIsGoneAfterReopen() {
        val file = newFile()
        val s1 = stroke(1L)
        val s2 = stroke(2L, pen = PenType.MARKER)

        CanvasFile.open(file).use { canvas ->
            canvas.apply(Change(emptyList(), listOf(s1, s2)))
            canvas.apply(Change(listOf(s1), emptyList()))
        }

        CanvasFile.open(file).use { canvas ->
            val loaded = canvas.loadStrokes()
            assertEquals(1, loaded.size)
            assertSameStroke(s2, loaded[0])
        }
    }

    @Test
    fun removeAndAddInOneChangeIsReflectedAfterReopen() {
        val file = newFile()
        val original = stroke(1L, width = 6f)
        // Eraser split: the original stroke is replaced by two halves in one change.
        val left = stroke(2L, width = 6f, pts = floatArrayOf(0f, 0f, 1f, 1f, 1f, 1f))
        val right = stroke(3L, width = 6f, pts = floatArrayOf(4f, 4f, 1f, 5f, 5f, 1f))

        CanvasFile.open(file).use { canvas ->
            canvas.apply(Change(emptyList(), listOf(original)))
            canvas.apply(Change(listOf(original), listOf(left, right)))
        }

        CanvasFile.open(file).use { canvas ->
            val loaded = canvas.loadStrokes()
            assertEquals(2, loaded.size)
            assertSameStroke(left, loaded[0])
            assertSameStroke(right, loaded[1])
        }
    }

    @Test
    fun metaSurvivesReopen() {
        val file = newFile()
        CanvasFile.open(file).use { it.setMeta("viewport", "1,2,3") }
        CanvasFile.open(file).use { assertEquals("1,2,3", it.meta("viewport")) }
    }

    @Test
    fun missingMetaIsNull() {
        CanvasFile.open(newFile()).use { assertNull(it.meta("missing")) }
    }

    @Test
    fun setMetaTwiceKeepsLastValue() {
        val file = newFile()
        CanvasFile.open(file).use {
            it.setMeta("viewport", "first")
            it.setMeta("viewport", "second")
        }
        CanvasFile.open(file).use { assertEquals("second", it.meta("viewport")) }
    }

    @Test
    fun thumbnailIsNullOnNewFile() {
        CanvasFile.open(newFile()).use { assertNull(it.thumbnail()) }
    }

    @Test
    fun thumbnailSurvivesReopenWithIdenticalBytes() {
        val file = newFile()
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 1, 2, 3)
        CanvasFile.open(file).use { it.setThumbnail(png) }
        CanvasFile.open(file).use { assertArrayEquals(png, it.thumbnail()) }
    }

    @Test
    fun setThumbnailTwiceKeepsLastValue() {
        val file = newFile()
        CanvasFile.open(file).use {
            it.setThumbnail(byteArrayOf(1, 2, 3))
            it.setThumbnail(byteArrayOf(9, 8, 7, 6))
        }
        CanvasFile.open(file).use { assertArrayEquals(byteArrayOf(9, 8, 7, 6), it.thumbnail()) }
    }

    @Test
    fun closeTwiceDoesNotThrow() {
        val canvas = CanvasFile.open(newFile())
        canvas.close()
        canvas.close()
    }

    @Test
    fun newerUserVersionIsRejected() {
        val file = newFile()
        CanvasFile.open(file).close()

        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).apply {
            version = 99
            close()
        }

        assertThrows(IllegalStateException::class.java) {
            CanvasFile.open(file)
        }
    }

    @Test
    fun everyPenTypeRoundTrips() {
        val file = newFile()
        val strokes = PenType.entries.map { pen ->
            stroke(pen.id + 1L, pen = pen, width = 1f + pen.id, gray = Ink.WHITE)
        }

        CanvasFile.open(file).use { it.apply(Change(emptyList(), strokes)) }

        CanvasFile.open(file).use { canvas ->
            val loaded = canvas.loadStrokes()
            assertEquals(strokes.size, loaded.size)
            strokes.zip(loaded).forEach { (expected, actual) -> assertSameStroke(expected, actual) }
        }
    }
}
