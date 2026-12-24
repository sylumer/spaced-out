// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout.ink

import android.graphics.Rect
import android.os.IBinder
import android.os.Parcel
import android.util.Log
import com.thoughtasylum.spacedout.core.Ink
import com.thoughtasylum.spacedout.core.PenType

/**
 * Supernote's built-in real-time handwriting engine (the firmware "drawPath" service). It reads the
 * pen itself and draws live ink straight to the panel with the right waveform, so grey and thick
 * strokes appear cleanly in one pass. We only tell it the pen, where it may draw, and when.
 *
 * Undocumented firmware interface, discovered by inspecting the device. Every call is best-effort:
 * if the service is missing or refuses, [available] is false and the app falls back to fasteink.
 * Coordinates are panel (natural portrait) pixels.
 */
class PenEngine private constructor(private val binder: IBinder) {

    /** Pen to draw with. [widthPx] is the on-screen stroke width in panel pixels. */
    fun setPen(pen: PenType, widthPx: Float, gray: Int) {
        val type = when (pen) {
            PenType.FINELINER -> NEEDLE_POINT
            PenType.BALLPOINT -> BALL_PEN
            PenType.FOUNTAIN -> INK_PEN
            PenType.MARKER, PenType.HIGHLIGHTER -> MARKER
        }
        val width = (widthPx * 100).toInt().coerceIn(100, 20000) // engine width unit = 1/100 px
        call(CODE_PEN_INFO) { it.writeInt(type); it.writeInt(width); it.writeInt(colour(gray)) }
    }

    /**
     * Areas the engine must not draw in (toolbars, popups). An empty list still sends a 1 px area,
     * replacing whatever another app left behind (NOTE marks the whole screen when it goes away).
     */
    fun setNoDraw(rects: List<Rect>) {
        val list = rects.filter { !it.isEmpty }.ifEmpty { listOf(Rect(0, 0, 1, 1)) }
        areas(list)
    }

    /** Turns live drawing on or off as a whole (off while erasing, lassoing or a popup is open). */
    fun setWritable(on: Boolean) = areas(listOf(if (on) WRITABLE else NOT_WRITABLE))

    /**
     * Tells the engine the screen under its ink has changed. It keeps its own copy of the screen to draw
     * over; a stale copy gets pasted back as it inks, showing old strokes in the wrong place.
     */
    fun syncBackground() = call(CODE_SYNC_BACKGROUND) { it.writeInt(255); it.writeInt(0) }

    /**
     * Regal is E Ink's low-flash waveform for partial grey updates. NOTE turns it on while a note is open.
     * Best-effort through the firmware's EinkManager.
     */
    fun setRegal(context: android.content.Context, on: Boolean) {
        try {
            val eink = context.getSystemService("eink") ?: return
            eink.javaClass.getMethod("sendHwcCmd", Int::class.javaPrimitiveType, IntArray::class.java)
                .invoke(eink, HWC_REGAL, intArrayOf(9, if (on) 1 else 0))
        } catch (e: Throwable) { Log.w(TAG, "regal $on failed", e) }
    }

    /** Leave the engine as NOTE expects to find it: nothing writable. Call when the canvas goes away. */
    fun release() { setWritable(false); setNoDraw(listOf(Rect(0, 0, 1920, 2560))) }

    private fun areas(rects: List<Rect>) = call(CODE_AREAS) {
        it.writeInt(rects.size)
        for (r in rects) { it.writeInt(r.left); it.writeInt(r.top); it.writeInt(r.width()); it.writeInt(r.height()); it.writeInt(0) }
    }

    private fun call(code: Int, body: (Parcel) -> Unit) {
        val data = Parcel.obtain(); val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeString(APP_NAME)
            body(data)
            binder.transact(code, data, reply, 0)
        } catch (e: Exception) {
            Log.w(TAG, "engine call $code failed", e)
        } finally {
            data.recycle(); reply.recycle()
        }
    }

    companion object {
        private const val TAG = "PenEngine"
        private const val SERVICE = "service_myservice"
        private const val DESCRIPTOR = "android.demo.IMyService"
        // The engine only accepts a fixed list of Supernote app names. It re-copies the screen when the
        // name changes, so we must NOT reuse NOTE's ("superNoteNote"): NOTE would return to a stale copy
        // of our canvas and paste it into the page on its first stroke. Email is unused on the Manta.
        private const val APP_NAME = "superNoteEmail"
        private const val CODE_AREAS = 1
        private const val CODE_PEN_INFO = 2
        private const val CODE_SYNC_BACKGROUND = 6
        private const val HWC_REGAL = 1020
        private const val NEEDLE_POINT = 10
        private const val BALL_PEN = 1
        private const val INK_PEN = 16
        private const val MARKER = 11
        // Magic rectangles the engine treats as "everything writable" / "nothing writable".
        private val WRITABLE = Rect(0, 0, 18888, 18888)
        private val NOT_WRITABLE = Rect(0, 0, 19999, 19999)

        /** NOTE's colour codes: white, light grey, dark grey, black. */
        private fun colour(gray: Int) = when {
            gray >= (Ink.LIGHT_GREY + Ink.WHITE) / 2 -> 254
            gray >= (Ink.DARK_GREY + Ink.LIGHT_GREY) / 2 -> -102
            gray >= Ink.DARK_GREY / 2 -> -101
            else -> 0
        }

        /** The engine, or null on devices without it. */
        fun connect(): PenEngine? = try {
            val b = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java)
                .invoke(null, SERVICE) as IBinder?
            b?.let { PenEngine(it) }
        } catch (e: Throwable) {
            Log.i(TAG, "no handwriting engine: $e"); null
        }
    }
}
