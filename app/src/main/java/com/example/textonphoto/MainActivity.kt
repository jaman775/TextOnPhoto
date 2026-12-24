package com.example.textonphoto

import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

class MainActivity : ComponentActivity() {
    private lateinit var editor: EditorView
    private lateinit var tools: LinearLayout
    private val undo = ArrayDeque<String>()
    private var tab = 0
    private var pickForBackground = false
    private val doc get() = editor.doc
    private val autosave by lazy { File(filesDir, "autosave.json") }
    private val cameraFile by lazy { File(cacheDir, "camera.jpg") }

    private val gallery = registerForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) addImage(uri, pickForBackground)
    }
    private val camera = registerForActivityResult(TakePicture()) { ok ->
        if (ok) addImage(Uri.fromFile(cameraFile), true)
    }
    private val fontPicker = registerForActivityResult(OpenDocument()) { uri ->
        if (uri != null) importFont(uri)
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        editor = EditorView(this)
        editor.setBackgroundColor(0xFF303030.toInt())
        editor.beforeChange = { remember() }
        editor.onSelect = { showTools() }
        try {
            if (autosave.exists()) editor.doc = Doc.from(autosave.readText())
        } catch (e: Exception) {
            toast("আগের কাজ ফেরানো গেল না")
        }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(strip(
            "➕ যোগ" to { addMenu() }, "💾 Save" to { saveMenu() },
            "↗ Share" to { exportDialog(true) }, "↶ Undo" to { undoLast() },
            "🔍 Zoom" to { zoomMenu() }, "▦ Grid" to { editor.grid = !editor.grid; refresh() },
            "☰ Layers" to { layersDialog() }, "⋮ আরও" to { moreMenu() }
        ))
        root.addView(editor, LinearLayout.LayoutParams(-1, 0, 1f))
        tools = LinearLayout(this)
        root.addView(HorizontalScrollView(this).apply { addView(tools) })
        root.addView(strip(
            "লেখা" to { switchTab(0) }, "বস্তু" to { switchTab(1) }, "Canvas" to { switchTab(2) }
        ))
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val b = insets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(b.left, b.top, b.right, b.bottom)
            }
            insets
        }
        setContentView(root)
        showTools()
    }

    override fun onPause() {
        super.onPause()
        autosave.writeText(doc.toJson())
    }

    // ---------- সাধারণ সাহায্যকারী ----------

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { action() }
    }

    private fun strip(vararg items: Pair<String, () -> Unit>) = HorizontalScrollView(this).apply {
        val row = LinearLayout(context)
        items.forEach { row.addView(button(it.first, it.second)) }
        addView(row)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun refresh() = editor.invalidate()

    private fun remember() {
        undo.addLast(doc.toJson())
        if (undo.size > 40) undo.removeFirst()
    }

    private fun restore(json: String) {
        editor.doc = Doc.from(json)
        editor.selected = null
        showTools()
        refresh()
    }

    private fun undoLast() {
        if (undo.isEmpty()) toast("Undo করার কিছু নেই") else restore(undo.removeLast())
    }

    private fun list(title: String, names: List<String>, done: (Int) -> Unit) {
        AlertDialog.Builder(this).setTitle(title)
            .setItems(names.toTypedArray()) { _, i -> done(i) }.show()
    }

    private fun menu(title: String, vararg items: Pair<String, () -> Unit>) =
        list(title, items.map { it.first }) { items[it].second() }

    private fun ask(title: String, current: String, number: Boolean, done: (String) -> Unit) {
        val input = EditText(this)
        input.setText(current)
        if (number) input.inputType = InputType.TYPE_CLASS_NUMBER
        AlertDialog.Builder(this).setTitle(title).setView(input)
            .setPositiveButton("ঠিক আছে") { _, _ ->
                val s = input.text.toString()
                if (s.isNotBlank()) done(s)
            }
            .setNegativeButton("বাতিল", null).show()
    }

    private class Slide(
        val name: String, val from: Int, val to: Int, val now: Int, val set: (Int) -> Unit
    )

    private fun sliders(title: String, vararg items: Slide) {
        remember()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 16, 32, 16)
        }
        for (s in items) {
            val label = TextView(this)
            label.text = "${s.name}: ${s.now}"
            val bar = SeekBar(this)
            bar.max = s.to - s.from
            bar.progress = s.now - s.from
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: SeekBar, p: Int, user: Boolean) {
                    if (!user) return
                    s.set(p + s.from)
                    label.text = "${s.name}: ${p + s.from}"
                    refresh()
                }
                override fun onStartTrackingTouch(b: SeekBar) {}
                override fun onStopTrackingTouch(b: SeekBar) {}
            })
            box.addView(label)
            box.addView(bar)
        }
        val dialog = AlertDialog.Builder(this).setTitle(title)
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("ঠিক আছে", null).create()
        dialog.window?.setGravity(Gravity.BOTTOM)
        dialog.window?.setDimAmount(0f)
        dialog.show()
    }

    private fun pickColor(done: (Int) -> Unit) {
        val names = listOf("সাদা", "কালো", "লাল", "হলুদ", "সবুজ", "নীল", "গোলাপি", "কোড লিখুন (#RRGGBB)")
        val colors = intArrayOf(Color.WHITE, Color.BLACK, Color.RED, Color.YELLOW,
            Color.GREEN, Color.BLUE, Color.MAGENTA)
        list("রং", names) { i ->
            if (i < colors.size) done(colors[i])
            else ask("রঙের কোড", "#FF9800", false) {
                try { done(Color.parseColor(it)) } catch (e: Exception) { toast("ভুল কোড") }
            }
        }
    }

    private fun change(block: (Layer) -> Unit) {
        val l = editor.selected ?: return toast("আগে কিছু বেছে নিন")
        remember()
        block(l)
        refresh()
    }

    private fun slide(name: String, from: Int, to: Int, get: (Layer) -> Int, set: (Layer, Int) -> Unit) {
        val l = editor.selected ?: return toast("আগে কিছু বেছে নিন")
        sliders(name, Slide(name, from, to, get(l)) { set(l, it) })
    }

    private fun colorOf(set: (Layer, Int) -> Unit) {
        if (editor.selected == null) toast("আগে কিছু বেছে নিন")
        else pickColor { c -> change { set(it, c) } }
    }

    // ---------- নিচের tool ----------

    private fun switchTab(i: Int) {
        tab = i
        showTools()
    }

    private fun showTools() {
        tools.removeAllViews()
        val items: List<Pair<String, () -> Unit>> = when (tab) {
            0 -> listOf(
                "নতুন লেখা" to { newText() },
                "Edit" to { editText() },
                "Delete" to { change { doc.layers.remove(it); editor.selected = null } },
                "Copy" to { change {
                    val c = Layer.from(it.toJson())
                    c.x += 30; c.y += 30
                    doc.layers.add(c); editor.selected = c
                } },
                "সামনে" to { change { doc.layers.remove(it); doc.layers.add(it) } },
                "পেছনে" to { change { doc.layers.remove(it); doc.layers.add(0, it) } },
                "Position" to { position() },
                "Relative position" to { relative() },
                "Size" to { slide("Size", 10, doc.width, { it.size.toInt() }) { l, v -> l.size = v.toFloat() } },
                "Padding" to { slide("Padding", 0, 100, { it.padding }) { l, v -> l.padding = v } },
                "Color" to { colorOf { l, c -> l.color = c } },
                "Opacity" to { slide("Opacity", 0, 100, { it.opacity }) { l, v -> l.opacity = v } },
                "Rotate" to { slide("Rotate", -180, 180, { it.angle.toInt() }) { l, v -> l.angle = v.toFloat() } },
                "Font" to { fontMenu() },
                "Style" to { menu("Style",
                    "Bold" to { change { it.bold = !it.bold } },
                    "Italic" to { change { it.italic = !it.italic } }) },
                "Curve" to { slide("Curve", -359, 359, { it.curve }) { l, v -> l.curve = v } },
                "Background" to { menu("Background",
                    "রং বাছুন" to { colorOf { l, c -> l.background = c } },
                    "সরান" to { change { it.background = 0 } }) },
                "Align" to { menu("Align",
                    "বাম" to { change { it.align = 0 } },
                    "মাঝে" to { change { it.align = 1 } },
                    "ডান" to { change { it.align = 2 } }) },
                "Spacing" to { slide("Spacing", -10, 100, { (it.spacing * 100).toInt() }) { l, v -> l.spacing = v / 100f } },
                "Line spacing" to { slide("Line spacing", 50, 250, { it.lineSpacing }) { l, v -> l.lineSpacing = v } },
                "Stroke" to { menu("Stroke",
                    "পুরুত্ব" to { slide("Stroke", 0, 60, { it.stroke }) { l, v -> l.stroke = v } },
                    "রং" to { colorOf { l, c -> l.strokeColor = c } }) },
                "Shadow" to { menu("Shadow",
                    "পরিমাণ" to { slide("Shadow", 0, 60, { it.shadow }) { l, v -> l.shadow = v } },
                    "রং" to { colorOf { l, c -> l.shadowColor = c } }) },
                "3D text" to { slide("3D গভীরতা", 0, 60, { it.depth }) { l, v -> l.depth = v } },
                "3D rotate" to { rotate3d() },
                "Reflection" to { slide("Reflection", 0, 100, { it.reflection }) { l, v -> l.reflection = v } }
            )
            1 -> listOf(
                "Sticker" to { stickers() },
                "Import" to { pick(false) },
                (if (editor.drawing) "✔ আঁকা শেষ" else "Draw") to { toggleDraw() },
                "চারকোণা" to { addShape("rect") },
                "গোল" to { addShape("oval") },
                "রেখা" to { addShape("line") },
                "Arrow" to { addShape("arrow") }
            )
            else -> listOf(
                "Color" to { pickColor { c -> remember(); doc.color = c; doc.image = ""; refresh() } },
                "Transparent" to { remember(); doc.color = 0; doc.image = ""; refresh() },
                "Image size" to { sizeMenu() },
                "Gallery থেকে" to { pick(true) },
                "Camera থেকে" to { openCamera() }
            )
        }
        items.forEach { tools.addView(button(it.first, it.second)) }
    }

    private fun position() {
        val l = editor.selected ?: return toast("আগে কিছু বেছে নিন")
        sliders("Position",
            Slide("X", 0, doc.width, l.x.toInt()) { l.x = it.toFloat() },
            Slide("Y", 0, doc.height, l.y.toInt()) { l.y = it.toFloat() })
    }

    private fun relative() {
        fun put(f: (Layer, RectF) -> Unit) = change { f(it, Renderer.bounds(it)) }
        menu("Relative position",
            "ঠিক মাঝে" to { put { l, _ -> l.x = doc.width / 2f; l.y = doc.height / 2f } },
            "আড়াআড়ি মাঝে" to { put { l, _ -> l.x = doc.width / 2f } },
            "খাড়া মাঝে" to { put { l, _ -> l.y = doc.height / 2f } },
            "বামে" to { put { l, b -> l.x = -b.left } },
            "ডানে" to { put { l, b -> l.x = doc.width - b.right } },
            "উপরে" to { put { l, b -> l.y = -b.top } },
            "নিচে" to { put { l, b -> l.y = doc.height - b.bottom } })
    }

    private fun rotate3d() {
        val l = editor.selected ?: return toast("আগে কিছু বেছে নিন")
        sliders("3D rotate",
            Slide("X", -60, 60, l.rotateX) { l.rotateX = it },
            Slide("Y", -60, 60, l.rotateY) { l.rotateY = it })
    }

    // ---------- যোগ করা ----------

    private fun add(l: Layer) {
        remember()
        l.x = doc.width / 2f
        l.y = doc.height / 2f
        doc.layers.add(l)
        editor.selected = l
        showTools()
        refresh()
    }

    private fun addText(value: String) = add(Layer("text").also {
        it.text = value
        it.size = doc.width / 12f
        if (doc.color == Color.WHITE) it.color = Color.BLACK
    })

    private fun newText() = ask("লেখা", "", false) { addText(it) }

    private fun editText() {
        val l = editor.selected
        if (l == null || l.type != "text") toast("আগে কোনো লেখা বেছে নিন")
        else ask("লেখা", l.text, false) { s -> change { it.text = s } }
    }

    private fun addShape(type: String) = add(Layer(type).also {
        it.size = doc.width / 3f
        it.aspect = when (type) { "line" -> 0.05f; "arrow" -> 0.2f; "oval" -> 1f; else -> 0.6f }
    })

    private fun stickers() {
        val s = listOf("😀", "😍", "😂", "🔥", "⭐", "❤️", "👍", "✅", "❌", "📌", "📢", "🇧🇩")
        list("Sticker", s) { addText(s[it]) }
    }

    private fun toggleDraw() {
        editor.drawing = !editor.drawing
        editor.selected = null
        showTools()
        if (editor.drawing) pickColor { editor.drawColor = it }
        refresh()
    }

    private fun addMenu() = menu("যোগ করুন",
        "Text" to { newText() },
        "আজকের তারিখ" to { addText(SimpleDateFormat("d MMMM yyyy", Locale("bn", "BD")).format(Date())) },
        "Sticker" to { stickers() },
        "Shape" to { switchTab(1) },
        "Gallery থেকে" to { pick(false) },
        "Draw" to { switchTab(1); toggleDraw() })

    private fun pick(background: Boolean) {
        pickForBackground = background
        gallery.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
    }

    private fun openCamera() {
        try {
            camera.launch(FileProvider.getUriForFile(this, "$packageName.files", cameraFile))
        } catch (e: Exception) {
            toast("Camera খোলা গেল না")
        }
    }

    private fun addImage(uri: Uri, background: Boolean) {
        try {
            val source = ImageDecoder.createSource(contentResolver, uri)
            val b = ImageDecoder.decodeBitmap(source) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = max(info.size.width, info.size.height)
                if (longest > 2048) d.setTargetSize(
                    max(1, info.size.width * 2048 / longest),
                    max(1, info.size.height * 2048 / longest))
            }
            val file = File(filesDir, "img_${UUID.randomUUID()}.png")
            file.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (background) {
                remember()
                doc.image = file.path
                resize(b.width, b.height)
            } else add(Layer("image").also {
                it.path = file.path
                it.size = doc.width / 2f
                it.aspect = b.height.toFloat() / b.width
                it.padding = 0
            })
        } catch (e: Exception) {
            toast("ছবিটা খোলা গেল না")
        }
    }

    private fun resize(w: Int, h: Int) {
        val sx = w.toFloat() / doc.width
        val sy = h.toFloat() / doc.height
        doc.layers.forEach { it.x *= sx; it.y *= sy; it.size *= min(sx, sy) }
        doc.width = w
        doc.height = h
        refresh()
    }

    private fun sizeMenu() {
        val names = listOf("Square", "YouTube thumbnail", "YouTube banner", "Facebook cover",
            "A4", "Photo card 4:5", "Custom")
        val sizes = listOf(1080 to 1080, 1280 to 720, 2560 to 1440, 1640 to 624,
            2480 to 3508, 1080 to 1350)
        list("Image size", names) { i ->
            if (i < sizes.size) { remember(); resize(sizes[i].first, sizes[i].second) }
            else ask("Width", "${doc.width}", true) { w ->
                ask("Height", "${doc.height}", true) { h ->
                    val a = w.toIntOrNull() ?: 0
                    val b = h.toIntOrNull() ?: 0
                    if (a in 100..5000 && b in 100..5000) { remember(); resize(a, b) }
                    else toast("১০০ থেকে ৫০০০ এর মধ্যে দিন")
                }
            }
        }
    }

    // ---------- Font ----------

    private val fontDir by lazy { File(filesDir, "fonts").apply { mkdirs() } }

    private fun fontMenu() = menu("Font",
        "ডিফল্ট" to { change { it.font = "" } },
        "My fonts" to { showFonts(fontDir.listFiles()?.sortedBy { it.name } ?: emptyList()) },
        "Recent" to { showFonts(recentFonts()) },
        "নতুন font যোগ (.ttf/.otf)" to { fontPicker.launch(arrayOf("*/*")) })

    private fun recentFonts() = getPreferences(MODE_PRIVATE).getString("recent", "")!!
        .split("\n").filter { it.isNotEmpty() }.map { File(it) }.filter { it.exists() }

    private fun showFonts(files: List<File>) {
        if (files.isEmpty()) return toast("এখনো কোনো font নেই")
        list("Font", files.map { it.nameWithoutExtension }) { i ->
            change { it.font = files[i].path }
            val recent = (listOf(files[i]) + recentFonts()).map { it.path }.distinct().take(10)
            getPreferences(MODE_PRIVATE).edit().putString("recent", recent.joinToString("\n")).apply()
        }
    }

    private fun importFont(uri: Uri) {
        try {
            var name = "font.ttf"
            contentResolver.query(uri, null, null, null, null)?.use {
                if (it.moveToFirst()) name = it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
            }
            name = File(name).name
            if (!name.lowercase().endsWith(".ttf") && !name.lowercase().endsWith(".otf")) {
                return toast("শুধু .ttf বা .otf দিন")
            }
            val file = File(fontDir, name)
            contentResolver.openInputStream(uri)!!.use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            toast("Font যোগ হয়েছে")
            change { it.font = file.path }
        } catch (e: Exception) {
            toast("Font যোগ করা গেল না")
        }
    }

    // ---------- Layers, zoom, project ----------

    private fun layersDialog() {
        val top = doc.layers.reversed()
        if (top.isEmpty()) return toast("কোনো layer নেই")
        val names = top.map {
            (if (it.locked) "🔒 " else "") + (if (it.hidden) "🚫 " else "") +
                (if (it.type == "text") it.text.take(20) else it.type)
        }
        list("Layers", names) { i ->
            val l = top[i]
            fun act(f: () -> Unit) { remember(); f(); refresh() }
            fun move(by: Int) = act {
                val at = doc.layers.indexOf(l)
                doc.layers.removeAt(at)
                doc.layers.add((at + by).coerceIn(0, doc.layers.size), l)
            }
            menu(names[i],
                "বেছে নিন" to { editor.selected = l; refresh() },
                "Lock / Unlock" to { act { l.locked = !l.locked; editor.selected = null } },
                "Hide / Show" to { act { l.hidden = !l.hidden; editor.selected = null } },
                "উপরে তুলুন" to { move(1) },
                "নিচে নামান" to { move(-1) },
                "Delete" to { act { doc.layers.remove(l); editor.selected = null } })
        }
    }

    private fun zoomMenu() {
        val z = listOf(0.5f, 1f, 1.5f, 2f, 3f)
        list("Zoom", z.map { "${(it * 100).toInt()}%" }) { editor.zoom = z[it]; refresh() }
    }

    private val projectDir by lazy { File(filesDir, "projects").apply { mkdirs() } }

    private fun saveMenu() = menu("Save",
        "Project হিসেবে" to {
            ask("Project-এর নাম", "", false) {
                val name = it.replace('/', '_').take(60)
                File(projectDir, "$name.json").writeText(doc.toJson())
                toast("Save হয়েছে")
            }
        },
        "ছবি হিসেবে" to { exportDialog(false) })

    private fun projects() {
        val files = projectDir.listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
        if (files.isEmpty()) return toast("কোনো project নেই")
        list("My projects", files.map { it.nameWithoutExtension }) { i ->
            menu(files[i].nameWithoutExtension,
                "খুলুন" to { remember(); restore(files[i].readText()) },
                "Delete" to { files[i].delete(); toast("মুছে ফেলা হয়েছে") })
        }
    }

    private fun moreMenu() = menu("আরও",
        "My projects" to { projects() },
        "নতুন canvas" to { remember(); restore(Doc().toJson()) },
        "Gallery-র ছবি ব্যবহার" to { pick(true) },
        "Camera-র ছবি ব্যবহার" to { openCamera() },
        "Image size" to { sizeMenu() },
        "Export image" to { exportDialog(false) },
        "Exit" to { finish() })

    // ---------- Export ----------

    private fun exportDialog(share: Boolean) {
        list("Format", listOf("JPG (transparency নেই)", "PNG")) { f ->
            ask("Width (height অনুপাতে ঠিক হবে)", "${doc.width}", true) {
                val w = it.toIntOrNull() ?: 0
                if (w in 100..5000 && w.toLong() * w * doc.height / doc.width <= 25_000_000L) {
                    export(w, f == 0, share)
                } else toast("Width কমিয়ে দিন (কমপক্ষে ১০০)")
            }
        }
    }

    private fun export(w: Int, jpg: Boolean, share: Boolean) {
        var uri: Uri? = null
        try {
            val scale = w.toFloat() / doc.width
            val b = Bitmap.createBitmap(w, max(1, (doc.height * scale).toInt()), Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            if (jpg) c.drawColor(Color.WHITE)
            c.scale(scale, scale)
            Renderer.draw(c, doc)
            val ext = if (jpg) "jpg" else "png"
            val mime = if (jpg) "image/jpeg" else "image/png"
            val format = if (jpg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG
            val name = "top_${System.currentTimeMillis()}.$ext"
            if (share) {
                val file = File(cacheDir, name)
                file.outputStream().use { b.compress(format, 95, it) }
                val send = Intent(Intent.ACTION_SEND).setType(mime)
                    .putExtra(Intent.EXTRA_STREAM,
                        FileProvider.getUriForFile(this, "$packageName.files", file))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                startActivity(Intent.createChooser(send, "Share"))
                return
            }
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/TextOnPhoto")
            }
            uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            check(contentResolver.openOutputStream(uri!!)!!.use { b.compress(format, 95, it) })
            toast("Gallery-তে save হয়েছে")
        } catch (e: Exception) {
            uri?.let { contentResolver.delete(it, null, null) }
            toast("Export করা গেল না")
        }
    }
}
