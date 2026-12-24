// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.os.Environment
import android.os.Bundle
import android.util.Log
import android.view.View
import android.content.res.Configuration
import android.graphics.Rect
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import android.view.Gravity
import android.widget.Toast
import com.thoughtasylum.spacedout.core.Document
import com.thoughtasylum.spacedout.core.Viewport
import com.thoughtasylum.spacedout.store.CanvasFile
import com.thoughtasylum.spacedout.ui.BottomBar
import com.thoughtasylum.spacedout.ui.CanvasView
import com.thoughtasylum.spacedout.ui.Card
import com.thoughtasylum.spacedout.ui.Edge
import com.thoughtasylum.spacedout.ui.EraserPopup
import com.thoughtasylum.spacedout.render.findPacks
import com.thoughtasylum.spacedout.render.readSticker
import com.thoughtasylum.spacedout.render.render
import com.thoughtasylum.spacedout.ui.ImagePickerPopup
import com.thoughtasylum.spacedout.ui.StickerPopup
import com.thoughtasylum.spacedout.ui.ExportPopup
import com.thoughtasylum.spacedout.ui.LassoBar
import com.thoughtasylum.spacedout.ui.LicencesPopup
import com.thoughtasylum.spacedout.ui.MorePopup
import com.thoughtasylum.spacedout.ui.Open
import com.thoughtasylum.spacedout.ui.PasteBar
import com.thoughtasylum.spacedout.ui.PenPopup
import com.thoughtasylum.spacedout.ui.PenPrefsPopup
import com.thoughtasylum.spacedout.ui.PopupLayer
import com.thoughtasylum.spacedout.ink.PenEngine
import com.thoughtasylum.spacedout.ui.Prefs
import com.thoughtasylum.spacedout.ui.SettingsPopup
import com.thoughtasylum.spacedout.ui.ShapesPopup
import com.thoughtasylum.spacedout.ui.ToolbarView
import java.io.ByteArrayOutputStream
import java.io.File

class CanvasActivity : Activity() {
    private lateinit var file: CanvasFile
    private lateinit var view: CanvasView
    private lateinit var prefs: Prefs
    private lateinit var toolbar: ToolbarView
    private lateinit var bottom: BottomBar
    private lateinit var modal: PopupLayer
    private lateinit var floats: FrameLayout
    private lateinit var lassoBar: LassoBar
    private lateinit var pasteBar: PasteBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra(EXTRA_PATH) ?: return finish()
        file = try { CanvasFile.open(File(path)) } catch (e: Exception) {
            Toast.makeText(this, "Can't open canvas: ${e.message}", Toast.LENGTH_LONG).show(); return finish()
        }
        val doc = Document()
        doc.load(file.loadStrokes())
        Log.d(TAG, "opened $path with ${doc.index.count} strokes")
        view = CanvasView(this, doc)
        doc.onChange = { c ->
            view.noteChange(c)
            try { file.apply(c) } catch (e: Exception) {
                Log.e(TAG, "save failed", e)
                Toast.makeText(this, "Save failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }

        prefs = Prefs(this)
        toolbar = ToolbarView(this, view, prefs)
        bottom = BottomBar(this, view)
        bottom.setName(File(path).nameWithoutExtension)
        modal = PopupLayer(this)
        modal.onOpenChanged = { open -> view.enginePaused = open || !resumed }
        view.engine = PenEngine.connect()
        floats = FrameLayout(this)
        lassoBar = LassoBar(this, view)
        pasteBar = PasteBar(this, view)
        floats.addView(lassoBar, FrameLayout.LayoutParams(WRAP, WRAP))
        floats.addView(pasteBar, FrameLayout.LayoutParams(WRAP, WRAP))

        view.onViewportChanged = { bottom.setZoom(it.scale) }
        view.onHistoryChanged = { toolbar.refresh() }
        view.onSelectionChanged = { lassoBar.showFor(it, view, floats) }
        view.onPasteOffer = { x, y -> pasteBar.showAt(x, y, floats) }
        bottom.onHandle = { toggleCollapsed() }
        toolbar.onCollapse = { toggleCollapsed() }
        toolbar.onFiles = { showFiles() }
        bottom.onNameTap { showFiles() }
        fun pens(anchor: View): List<Card> = PenPopup(this, toolbar) {
            modal.show(anchor, prefs.edge, PenPrefsPopup(this, toolbar) { modal.show(anchor, prefs.edge, pens(anchor)) }.cards)
        }.cards
        toolbar.onOpen = { k, anchor ->
            val cards = when (k) {
                Open.PEN -> pens(anchor)
                Open.ERASER -> EraserPopup(this, toolbar).cards
                Open.EXPORT -> ExportPopup(this, view, prefs, File(path).nameWithoutExtension) { modal.close() }.cards
                Open.IMAGE -> imagePicker().cards
                Open.STICKER -> {
                    val packs = findPacks(File(Environment.getExternalStorageDirectory(), "EXPORT"))
                    StickerPopup(this, packs, packs.firstOrNull { it.path == prefs.stickerPack }, { prefs.stickerPack = it.path }) { pack, name ->
                        modal.close(); importSticker(pack, name)
                    }.cards
                }
                Open.SHAPES -> ShapesPopup(this, prefs) { toolbar.setShape(it); modal.close() }.cards
                Open.SETTINGS -> SettingsPopup(this, prefs.edge, { modal.show(anchor, prefs.edge, LicencesPopup(this, modal.height).cards) }) { e -> prefs.edge = e; modal.close(); relayout() }.cards
            }
            modal.show(anchor, prefs.edge, cards)
        }
        toolbar.onMore = { entries, anchor -> modal.show(anchor, prefs.edge, MorePopup(this, entries) { modal.close() }.cards) }
        toolbar.restore()

        val root = FrameLayout(this)
        root.addView(view, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(toolbar)
        root.addView(bottom)
        val onLayout = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateExclusions() }
        toolbar.addOnLayoutChangeListener(onLayout)
        bottom.addOnLayoutChangeListener(onLayout)
        view.addOnLayoutChangeListener(onLayout)
        root.addView(floats, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(modal, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(root)
        relayout()
        bottom.setZoom(view.viewport.scale)
        file.meta(META_VIEWPORT)?.split(",")?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 3 }?.let {
            view.setViewport(Viewport(it[0], it[1], it[2]))
        }
    }

    private fun imagePicker(): ImagePickerPopup {
        val sd = Environment.getExternalStorageDirectory()
        val start = prefs.imageDir?.let { File(it) }?.takeIf { it.isDirectory }
            ?: File(sd, "SCREENSHOT").takeIf { it.isDirectory } ?: sd
        return ImagePickerPopup(this, start) { f ->
            modal.close()
            prefs.imageDir = f.parent
            importImage(f)
        }
    }

    /** Decodes [f] off the UI thread (longest side <= MAX_IMAGE_PX), flattens to greyscale on white, inserts it. */
    private fun importImage(f: File) {
        Thread {
            val out = try {
                val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(f.path, it) }
                var n = 1
                while (maxOf(b.outWidth, b.outHeight) / n > MAX_IMAGE_PX) n *= 2
                val src = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = n })!!
                val grey = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
                Canvas(grey).apply {
                    drawColor(Color.WHITE)
                    drawBitmap(src, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }) })
                }
                val png = ByteArrayOutputStream().also { grey.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                Triple(png, grey.width, grey.height).also { src.recycle(); grey.recycle() }
            } catch (e: Throwable) { null }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (out == null) Toast.makeText(this, "Can't open image", Toast.LENGTH_SHORT).show()
                else view.insertImage(out.first, out.second, out.third)
            }
        }.start()
    }

    /** Renders the sticker's contours at 2x onto a transparent PNG off the UI thread and inserts it at its native size. */
    private fun importSticker(pack: File, name: String) {
        Thread {
            val out = try {
                val st = readSticker(pack, name)
                val bmp = st.render(2f)
                Triple(ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray(), st.width, st.height).also { bmp.recycle() }
            } catch (e: Throwable) { null }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                if (out == null) Toast.makeText(this, "Can't open sticker", Toast.LENGTH_SHORT).show()
                else view.insertImage(out.first, out.second, out.third)
            }
        }.start()
    }

    private fun toggleCollapsed() {
        prefs.collapsed = !prefs.collapsed
        modal.close()
        relayout()
    }

    /** Floats toolbar and bottom bar over the full-window canvas for the stored edge and collapsed state. */
    private fun relayout() {
        val e = prefs.edge
        val collapsed = prefs.collapsed
        val bar = (BAR * resources.displayMetrics.density / 1.875f).toInt()
        toolbar.edge = e
        toolbar.visibility = if (collapsed) View.GONE else View.VISIBLE
        bottom.setHandle(
            when {
                collapsed -> if (e == Edge.RIGHT) R.drawable.ic_collapse else R.drawable.ic_expand
                !e.vertical -> R.drawable.ic_collapse
                else -> null
            }
        )
        val bottomLp = FrameLayout.LayoutParams(MATCH, bar, Gravity.BOTTOM)
        val tb = when (e) {
            Edge.LEFT -> FrameLayout.LayoutParams(bar, MATCH, Gravity.START).also { bottomLp.leftMargin = bar }
            Edge.RIGHT -> FrameLayout.LayoutParams(bar, MATCH, Gravity.END).also { bottomLp.rightMargin = bar }
            Edge.TOP -> FrameLayout.LayoutParams(MATCH, bar, Gravity.TOP)
            Edge.BOTTOM -> FrameLayout.LayoutParams(MATCH, bar, Gravity.BOTTOM).also { bottomLp.bottomMargin = bar }
        }
        if (collapsed) { bottomLp.leftMargin = 0; bottomLp.rightMargin = 0; bottomLp.bottomMargin = 0 }
        toolbar.layoutParams = tb
        bottom.layoutParams = bottomLp
        updateExclusions()
    }

    private fun updateExclusions() {
        val origin = IntArray(2).also { view.getLocationOnScreen(it) }
        view.setInkExclusions(listOf<View>(toolbar, bottom).filter { it.visibility == View.VISIBLE && it.width > 0 }.map {
            val l = IntArray(2).also { a -> it.getLocationOnScreen(a) }
            Rect(l[0] - origin[0], l[1] - origin[1], l[0] - origin[0] + it.width, l[1] - origin[1] + it.height)
        })
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::modal.isInitialized) modal.close()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (::pasteBar.isInitialized && ev.actionMasked == MotionEvent.ACTION_DOWN && pasteBar.visibility == View.VISIBLE) {
            val r = Rect()
            pasteBar.getGlobalVisibleRect(r)
            if (!r.contains(ev.rawX.toInt(), ev.rawY.toInt())) pasteBar.visibility = View.GONE
        }
        return super.dispatchTouchEvent(ev)
    }

    private var resumed = false

    override fun onResume() {
        super.onResume()
        resumed = true
        handoff.removeCallbacksAndMessages(null)
        if (::view.isInitialized) { view.enginePaused = modal.isOpen; view.engine?.setRegal(this, true) }
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        if (!::view.isInitialized) return
        view.enginePaused = true
        view.engine?.release()
        view.engine?.setRegal(this, false)
        // The engine keeps a copy of the screen and only refreshes it on an app-name change it notices.
        // Once the next app is showing, make it copy that app's screen, or it may paste our canvas there.
        view.engine?.let { e -> for (ms in HANDOFF_SYNC_MS) handoff.postDelayed({ e.syncBackground() }, ms) }
        try {
            val vp = view.viewport
            file.setMeta(META_VIEWPORT, "${vp.offsetX},${vp.offsetY},${vp.scale}")
            val bmp = Bitmap.createBitmap(THUMB_W, THUMB_H, Bitmap.Config.ARGB_8888)
            view.renderFitted(Canvas(bmp), THUMB_W, THUMB_H)
            file.setThumbnail(ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray())
            bmp.recycle()
        } catch (e: Exception) {
            Log.e(TAG, "saving view state failed", e)
        }
    }

    private fun showFiles() {
        startActivity(Intent(this, LibraryActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }

    override fun onDestroy() {
        if (::file.isInitialized) file.close()
        super.onDestroy()
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }

    companion object {
        private val handoff = android.os.Handler(android.os.Looper.getMainLooper())
        private val HANDOFF_SYNC_MS = longArrayOf(700, 2000)
        const val EXTRA_PATH = "path"
        private const val TAG = "SpacedOut"
        private const val META_VIEWPORT = "viewport"
        private const val BAR = 115f
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val MAX_IMAGE_PX = 2400
        private const val THUMB_W = 360
        private const val THUMB_H = 480
    }
}
