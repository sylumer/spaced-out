// SPDX-License-Identifier: AGPL-3.0-only. Copyright (C) 2026 Stephen Millard. Additional terms apply: see LINEAGE-AND-ATTRIBUTION.md.
package com.thoughtasylum.spacedout

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.thoughtasylum.spacedout.store.CanvasFile
import com.thoughtasylum.spacedout.store.Library
import com.thoughtasylum.spacedout.ui.Ic
import com.thoughtasylum.spacedout.ui.NativeIcons
import com.thoughtasylum.spacedout.ui.Prefs
import com.thoughtasylum.spacedout.ui.ui
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** NOTE-style "Files" screen: list of folders and canvases, paged (no scrolling), long-press to select. */
class LibraryActivity : Activity() {
    private val prefs by lazy { Prefs(this) }
    private lateinit var root: File
    private lateinit var cur: File
    private var items = listOf<File>()
    private val sel = LinkedHashSet<File>()
    private var selecting = false
    private var page = 0
    private var per = 0

    private lateinit var topBar: FrameLayout
    private lateinit var topRule: View
    private lateinit var bread: LinearLayout
    private lateinit var banner: LinearLayout
    private lateinit var list: LinearLayout
    private lateinit var pager: LinearLayout

    private fun d(v: Int) = ui(v.toFloat())
    private val rowH get() = d(150)
    private val dateFmt = SimpleDateFormat("d MMMM yyyy   HH:mm", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        topBar = FrameLayout(this)
        topRule = rule()
        bread = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(d(52), 0, d(52), 0) }
        banner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(52), d(28), d(52), 0)
            addView(tv("Allow file access", 32, true))
            addView(tv("Canvases are saved in your Document folder. Until you allow access they are kept inside the app and are deleted if it is uninstalled.", 27),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = d(8); bottomMargin = d(28) })
            addView(rule())
            setOnClickListener { askAccess() }
        }
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addOnLayoutChangeListener { _, _, t, _, b, _, _, _, _ ->
                val n = maxOf(1, (b - t) / rowH)
                if (n != per) { per = n; post { render() } }
            }
        }
        pager = LinearLayout(this).apply { gravity = Gravity.CENTER }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            addView(topBar, LinearLayout.LayoutParams(-1, d(135)))
            addView(topRule)
            addView(bread, LinearLayout.LayoutParams(-1, d(135)))
            addView(rule())
            addView(banner)
            addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(pager, LinearLayout.LayoutParams(-1, d(150)))
        })
    }

    override fun onResume() {
        super.onResume()
        Library.migrate(this)
        root = Library.root(this)
        if (!::cur.isInitialized || !cur.path.startsWith(root.path) || !cur.isDirectory) cur = root
        reload()
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        when {
            selecting -> { selecting = false; sel.clear(); render() }
            cur != root -> { cur = cur.parentFile!!; page = 0; reload() }
            else -> super.onBackPressed()
        }
    }

    private fun reload() {
        val all = cur.listFiles() ?: emptyArray()
        val dirs = all.filter { it.isDirectory && !it.name.startsWith(".") }.sortedBy { it.name.lowercase() }
        val files = all.filter { it.isFile && it.extension == CanvasFile.EXTENSION }.sortedByDescending { it.lastModified() }
        items = dirs + files
        sel.retainAll(items.toSet())
        render()
    }

    private fun render() {
        if (!::root.isInitialized) return
        topBar.removeAllViews()
        topBar.setBackgroundColor(if (selecting) Color.BLACK else Color.WHITE)
        topRule.visibility = if (selecting) View.GONE else View.VISIBLE
        if (selecting) selectionBar() else normalBar()
        renderBread()
        banner.visibility = if (Library.granted(this)) View.GONE else View.VISIBLE
        renderList()
        renderPager()
    }

    // ---- helpers -------------------------------------------------------------------------------

    private fun rule() = View(this).apply {
        setBackgroundColor(Color.BLACK)
        layoutParams = LinearLayout.LayoutParams(-1, maxOf(1, d(1)))
    }

    private fun tv(s: CharSequence, px: Int, bold: Boolean = false, color: Int = Color.BLACK) = TextView(this).apply {
        text = s; setTextSize(TypedValue.COMPLEX_UNIT_PX, d(px).toFloat()); setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun img(ic: Ic, size: Int, tint: Int? = null) = ImageView(this).apply {
        setImageDrawable(ic.drawable(context).also { if (tint != null) it.setTint(tint) })
        scaleType = ImageView.ScaleType.FIT_CENTER
        layoutParams = LinearLayout.LayoutParams(d(size), d(size))
    }

    private fun open(f: File) {
        prefs.lastPath = f.path
        startActivity(Intent(this, CanvasActivity::class.java).putExtra(CanvasActivity.EXTRA_PATH, f.path))
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }

    private fun askAccess() {
        if (Build.VERSION.SDK_INT >= 30)
            startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
        else requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), 1)
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        onResume()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // ---- top bars ------------------------------------------------------------------------------

    private fun normalBar() {
        val last = prefs.lastPath?.let { File(it) }?.takeIf { it.isFile }
        if (last != null) topBar.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply { setColor(Color.BLACK); cornerRadius = d(12).toFloat() }
            setPadding(d(30), 0, d(16), 0)
            addView(tv(last.name, 28, false, Color.WHITE).apply {
                maxWidth = d(520); isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
            })
            addView(img(BACK, 48, Color.WHITE), LinearLayout.LayoutParams(d(48), d(48)).apply { leftMargin = d(16) })
            setOnClickListener { open(last) }
        }, FrameLayout.LayoutParams(-2, d(80), Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = d(37) })
        topBar.addView(tv("Spaced Out", 36, true), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        topBar.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(img(NEW, 72).apply { setOnClickListener { newCanvas() } })
            addView(img(NEW_FOLDER, 72).apply { setOnClickListener { newFolder() } },
                LinearLayout.LayoutParams(d(72), d(72)).apply { leftMargin = d(28) })
        }, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL).apply { rightMargin = d(40) })
    }

    private fun selectionBar() {
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(d(40), 0, d(40), 0) }
        bar.addView(tv("Cancel", 32, false, Color.WHITE).apply {
            setOnClickListener { selecting = false; sel.clear(); render() }
        }, LinearLayout.LayoutParams(0, -2, 1.3f))
        val n = sel.size
        fun cell(label: String, ic: Ic, on: Boolean, w: Float, act: () -> Unit) {
            val c = if (on) Color.WHITE else Color.GRAY
            bar.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                addView(img(ic, 56, c))
                addView(tv(label, 26, false, c).apply { gravity = Gravity.CENTER })
                if (on) setOnClickListener { act() }
            }, LinearLayout.LayoutParams(0, -2, w))
        }
        cell("Rename", RENAME, n == 1, 1f) { rename() }
        cell("Duplicate", DUP, n > 0, 1f) { duplicate() }
        cell("Move", MOVE, n > 0, 1f) { moveDialog() }
        cell("Delete", DELETE, n > 0, 1f) { confirmDelete() }
        cell("Select All", SQUARE, true, 1.3f) {
            if (sel.size == items.size) sel.clear() else sel.addAll(items)
            render()
        }
        topBar.addView(bar, FrameLayout.LayoutParams(-1, -1))
    }

    private fun renderBread() {
        bread.removeAllViews()
        val chain = generateSequence(cur) { if (it == root) null else it.parentFile }.toList().reversed()
        chain.forEachIndexed { i, f ->
            if (i > 0) bread.addView(tv(" >> ", 34))
            val last = i == chain.lastIndex
            bread.addView(tv(if (f == root) "Document" else f.name, 34, false, if (selecting && !last) Color.GRAY else Color.BLACK).apply {
                if (!last && !selecting) setOnClickListener { cur = f; page = 0; reload() }
            })
        }
    }

    // ---- list ----------------------------------------------------------------------------------

    private fun count(dir: File) = dir.listFiles { f ->
        !f.name.startsWith(".") && (f.isDirectory || f.extension == CanvasFile.EXTENSION)
    }?.size ?: 0

    private fun renderList() {
        list.removeAllViews()
        val n = maxOf(per, 1)
        page = page.coerceIn(0, maxOf(0, (items.size - 1) / n))
        items.drop(page * n).take(n).forEach { f -> list.addView(row(f), LinearLayout.LayoutParams(-1, rowH).apply { leftMargin = d(52); rightMargin = d(52) }) }
    }

    private fun row(f: File): View {
        val inner = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        if (selecting) inner.addView(Check(this, f in sel), LinearLayout.LayoutParams(d(68), d(68)).apply { rightMargin = d(24) })
        if (f.isDirectory) inner.addView(img(FOLDER, 68), LinearLayout.LayoutParams(d(68), d(68)).apply { rightMargin = d(28) })
        inner.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(tv(f.name, 32, true).apply { isSingleLine = true; ellipsize = TextUtils.TruncateAt.MIDDLE })
            addView(tv(if (f.isDirectory) count(f).let { "Total $it ${if (it == 1) "item" else "items"}" } else dateFmt.format(Date(f.lastModified())), 27),
                LinearLayout.LayoutParams(-2, -2).apply { topMargin = d(8) })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(inner, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(rule())
            setOnClickListener {
                when {
                    selecting -> { if (!sel.remove(f)) sel.add(f); render() }
                    f.isDirectory -> { cur = f; page = 0; reload() }
                    else -> open(f)
                }
            }
            setOnLongClickListener { selecting = true; sel.add(f); render(); true }
        }
    }

    private fun renderPager() {
        pager.removeAllViews()
        val pages = maxOf(1, (items.size + maxOf(per, 1) - 1) / maxOf(per, 1))
        fun btn(on: Boolean, name: String, res: Int, to: Int) {
            val un = name + "_unable"
            val dr = if (on || NativeIcons.has(this, un, NativeIcons.LAUNCHER)) Ic(if (on) name else un, res, NativeIcons.LAUNCHER)
            else Ic(null, res)
            val v = img(dr, 70, if (!on && dr.name == null) Color.GRAY else null).apply { setPadding(d(10), d(10), d(10), d(10)) }
            if (on) v.setOnClickListener { page = to; render() }
            pager.addView(v, LinearLayout.LayoutParams(d(90), d(90)).apply { leftMargin = d(30); rightMargin = d(30) })
        }
        btn(page > 0, "first_page", R.drawable.ic_lib_first, 0)
        btn(page > 0, "pre_page", R.drawable.ic_lib_prev, page - 1)
        val cur = (page + 1).toString()
        pager.addView(TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, d(32).toFloat()); setTextColor(Color.BLACK)
            text = SpannableStringBuilder("$cur / $pages").apply {
                setSpan(StyleSpan(Typeface.BOLD), 0, cur.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(UnderlineSpan(), 0, cur.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = d(30); rightMargin = d(30) })
        btn(page < pages - 1, "next_page", R.drawable.ic_lib_next, page + 1)
        btn(page < pages - 1, "last_page", R.drawable.ic_lib_last, pages - 1)
    }

    // ---- actions -------------------------------------------------------------------------------

    private fun newCanvas() {
        val def = "Canvas " + SimpleDateFormat("yyyy-MM-dd HHmmss", Locale.US).format(Date())
        askName("New canvas", def) { n ->
            val f = File(cur, "$n.${CanvasFile.EXTENSION}")
            badName(n) ?: if (f.exists()) "That name already exists" else { open(f); null }
        }
    }

    private fun badName(n: String) = when {
        n.isBlank() -> "Name can't be empty"
        '/' in n -> "Name can't contain /"
        n.startsWith(".") -> "Name can't start with a dot"
        else -> null
    }

    private fun newFolder() = askName("New folder", "") { n ->
        val f = File(cur, n)
        badName(n) ?: if (f.exists()) "That name already exists" else if (!f.mkdir()) "Couldn't create folder" else { reload(); null }
    }

    private fun rename() {
        val f = sel.single()
        val dir = f.isDirectory
        askName("Rename", if (dir) f.name else f.nameWithoutExtension) { n ->
            val dest = File(cur, if (dir) n else "$n.${CanvasFile.EXTENSION}")
            badName(n) ?: if (dest.exists() && !dest.path.equals(f.path, true)) "That name already exists"
            else if (!f.renameTo(dest)) "Rename failed"
            else {
                if (prefs.lastPath == f.path) prefs.lastPath = dest.path
                selecting = false; sel.clear(); reload(); null
            }
        }
    }

    private fun duplicate() {
        sel.forEach { f ->
            val dir = f.isDirectory
            val dest = Library.unique(cur, if (dir) f.name else f.nameWithoutExtension, if (dir) "" else ".${CanvasFile.EXTENSION}") {
                if (it == 1) " (copy)" else " (copy $it)"
            }
            try { f.copyRecursively(dest) } catch (e: Exception) { toast("Couldn't copy ${f.name}") }
        }
        selecting = false; sel.clear(); reload()
    }

    private fun confirmDelete() {
        val n = sel.size
        card("Delete $n item${if (n == 1) "" else "s"}?", tv("This cannot be undone.", 30), "Delete") {
            var refused = 0
            sel.forEach { f ->
                if (f.isDirectory && !f.list().isNullOrEmpty()) refused++ else f.delete()
            }
            if (refused > 0) toast("$refused folder${if (refused == 1) " is" else "s are"} not empty and was not deleted")
            selecting = false; sel.clear(); reload()
        }
    }

    private fun moveDialog() {
        var at = root
        val path = tv("", 28)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(path)
        box.addView(ScrollView(this).apply { addView(listBox) }, LinearLayout.LayoutParams(-1, d(640)).apply { topMargin = d(16) })
        fun line(s: String, go: () -> Unit) = tv(s, 32).apply { setPadding(0, d(22), 0, d(22)); setOnClickListener { go() } }
        fun fill() {
            path.text = generateSequence(at) { if (it == root) null else it.parentFile }.toList().reversed()
                .joinToString(" >> ") { if (it == root) "Document" else it.name }
            listBox.removeAllViews()
            if (at != root) listBox.addView(line("..") { at = at.parentFile!!; fill() })
            at.listFiles { f -> f.isDirectory && !f.name.startsWith(".") && f !in sel }?.sortedBy { it.name.lowercase() }
                ?.forEach { f -> listBox.addView(line(f.name) { at = f; fill() }) }
        }
        fill()
        card("Move", box, "Move here") {
            var skipped = 0
            sel.forEach { f -> if (at == cur) skipped++ else { val t = File(at, f.name); if (t.exists() || !f.renameTo(t)) skipped++ } }
            if (skipped > 0) toast("$skipped item${if (skipped == 1) "" else "s"} not moved")
            selecting = false; sel.clear(); reload()
        }
    }

    // ---- dialogs -------------------------------------------------------------------------------

    /** NOTE-style card: white, thin black border, rounded. */
    private fun card(title: String, body: View?, ok: String, act: () -> Unit): Dialog = cardImpl(title, body, ok) { act(); true }

    private fun cardImpl(title: String, body: View?, ok: String, onOk: () -> Boolean): Dialog {
        val dlg = Dialog(this)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(40), d(36), d(40), d(36))
            background = GradientDrawable().apply {
                setColor(Color.WHITE); setStroke(maxOf(2, d(2)), Color.BLACK); cornerRadius = d(12).toFloat()
            }
            addView(tv(title, 36, true))
            if (body != null) addView(body, LinearLayout.LayoutParams(-1, -2).apply { topMargin = d(28) })
        }
        fun button(s: String, bold: Boolean, go: () -> Unit) = tv(s, 32, bold).apply {
            gravity = Gravity.CENTER
            setPadding(0, d(22), 0, d(22))
            background = GradientDrawable().apply { setColor(Color.WHITE); setStroke(maxOf(2, d(2)), Color.BLACK); cornerRadius = d(12).toFloat() }
            setOnClickListener { go() }
        }
        col.addView(LinearLayout(this).apply {
            addView(button("Cancel", false) { dlg.dismiss() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = d(12) })
            addView(button(ok, true) { if (onOk()) dlg.dismiss() }, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = d(12) })
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = d(32) })
        dlg.setContentView(col)
        dlg.window!!.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setWindowAnimations(0)
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setLayout(minOf(d(1100), resources.displayMetrics.widthPixels - d(80)), ViewGroup.LayoutParams.WRAP_CONTENT)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        }
        dlg.show()
        return dlg
    }

    /** Name prompt; [check] returns an error message (card stays open) or null on success. */
    private fun askName(title: String, initial: String, check: (String) -> String?) {
        val input = EditText(this).apply {
            setText(initial); isSingleLine = true; setSelectAllOnFocus(true)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, d(32).toFloat()); setTextColor(Color.BLACK)
        }
        cardImpl(title, input, "OK") {
            val err = check(input.text.toString().trim())
            if (err != null) toast(err)
            err == null
        }
    }

    private class Check(c: Context, private val on: Boolean) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(cv: Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); val sw = maxOf(2f, w / 22f)
            p.strokeWidth = sw; p.color = Color.BLACK
            p.style = if (on) Paint.Style.FILL else Paint.Style.STROKE
            cv.drawRect(sw / 2, sw / 2, w - sw / 2, h - sw / 2, p)
            if (on) {
                p.style = Paint.Style.STROKE; p.color = Color.WHITE; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
                cv.drawPath(Path().apply { moveTo(w * .2f, h * .52f); lineTo(w * .42f, h * .74f); lineTo(w * .8f, h * .28f) }, p)
            }
        }
    }

    private companion object {
        val L = NativeIcons.LAUNCHER
        val NEW = Ic(null, R.drawable.ic_new_canvas)
        val NEW_FOLDER = Ic("add_folder", R.drawable.ic_lib_newfolder, L)
        val BACK = Ic(null, R.drawable.ic_lib_back)
        val FOLDER = Ic(null, R.drawable.ic_lib_folder)
        val RENAME = Ic("ic_rename_svg", R.drawable.ic_lib_rename)
        val DUP = Ic(null, R.drawable.ic_duplicate) // tinting NOTE's icon fills it in solid
        val MOVE = Ic("ic_move_page_svg", R.drawable.ic_lib_move)
        val DELETE = Ic("ic_delete_page_svg", R.drawable.ic_delete)
        val SQUARE = Ic(null, R.drawable.ic_lib_square)
    }
}
