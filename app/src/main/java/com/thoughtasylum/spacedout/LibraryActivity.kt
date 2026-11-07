package com.thoughtasylum.spacedout

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class LibraryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(pad, pad, pad, pad)
        }
        root.addView(TextView(this).apply {
            text = "Spaced Out"
            textSize = 28f
            setTextColor(Color.BLACK)
        })
        root.addView(Button(this).apply {
            text = "New canvas"
            setOnClickListener {
                startActivity(Intent(this@LibraryActivity, CanvasActivity::class.java))
                overridePendingTransition(0, 0)
            }
        })
        setContentView(root)
    }
}
