package com.thoughtasylum.spacedout

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.thoughtasylum.spacedout.store.CanvasFile
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ponytail: plain list of canvases in app storage so saving can be tested; Phase 6 replaces it with
// the thumbnail grid, Document/ folder and rename/delete.
class LibraryActivity : Activity() {
    private lateinit var list: LinearLayout
    private val dir by lazy { File(getExternalFilesDir(null), "canvases").apply { mkdirs() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * resources.displayMetrics.density).toInt()
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(pad, pad, pad, pad)
            addView(TextView(context).apply { text = "Spaced Out"; textSize = 28f; setTextColor(Color.BLACK) })
            addView(Button(context).apply {
                text = "New canvas"
                setOnClickListener {
                    val name = "Canvas " + SimpleDateFormat("yyyy-MM-dd HHmmss", Locale.US).format(Date())
                    open(File(dir, "$name.${CanvasFile.EXTENSION}"))
                }
            })
            addView(ScrollView(context).apply { addView(list) })
        }
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        list.removeAllViews()
        dir.listFiles { f -> f.extension == CanvasFile.EXTENSION }?.sortedByDescending { it.lastModified() }?.forEach { f ->
            list.addView(Button(this).apply { text = f.nameWithoutExtension; setOnClickListener { open(f) } })
        }
    }

    private fun open(f: File) {
        startActivity(Intent(this, CanvasActivity::class.java).putExtra(CanvasActivity.EXTRA_PATH, f.path))
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }
}
