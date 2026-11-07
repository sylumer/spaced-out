package com.thoughtasylum.spacedout

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import com.thoughtasylum.spacedout.core.Document
import com.thoughtasylum.spacedout.core.Viewport
import com.thoughtasylum.spacedout.store.CanvasFile
import com.thoughtasylum.spacedout.ui.CanvasView
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.roundToInt

class CanvasActivity : Activity() {
    private lateinit var file: CanvasFile
    private lateinit var view: CanvasView
    private lateinit var zoomLabel: Button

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

        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Color.WHITE) }
        fun button(label: String, action: () -> Unit) = Button(this).apply { text = label; setOnClickListener { action() } }.also { bar.addView(it) }
        button("Back") { finish() }
        button("Undo") { view.undo() }
        button("Redo") { view.redo() }
        button("−") { view.zoomBy(1 / ZOOM_STEP) }
        zoomLabel = button("100%") { view.zoomTo(1f) }
        button("+") { view.zoomBy(ZOOM_STEP) }
        button("Fit") { view.fitAll() }
        view.onViewportChanged = { zoomLabel.text = "${(it.scale * 100).roundToInt()}%" }

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(bar)
            addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        })
        file.meta(META_VIEWPORT)?.split(",")?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 3 }?.let {
            view.setViewport(Viewport(it[0], it[1], it[2]))
        }
    }

    override fun onPause() {
        super.onPause()
        if (!::view.isInitialized) return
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

    override fun onDestroy() {
        if (::file.isInitialized) file.close()
        super.onDestroy()
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }

    companion object {
        const val EXTRA_PATH = "path"
        private const val TAG = "SpacedOut"
        private const val META_VIEWPORT = "viewport"
        private const val ZOOM_STEP = 1.25f
        private const val THUMB_W = 360
        private const val THUMB_H = 480
    }
}
