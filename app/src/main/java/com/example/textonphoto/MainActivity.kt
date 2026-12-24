package com.example.textonphoto

import android.app.AlertDialog
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.view.WindowInsets
import android.widget.EditText
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import kotlin.math.max

class MainActivity : ComponentActivity() {
    private lateinit var editor: EditorView

    private val picker = registerForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) load(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        editor = findViewById(R.id.editor)

        // status bar ও navigation bar-এর নিচে যেন কিছু ঢাকা না পড়ে
        findViewById<View>(R.id.root).setOnApplyWindowInsetsListener { v, insets ->
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            }
            insets
        }

        click(R.id.pick) { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
        click(R.id.add) { askText("") { editor.addText(it) } }
        click(R.id.edit) {
            needSelection { layer -> askText(layer.text) { t -> editor.change { text = t } } }
        }
        click(R.id.color) { needSelection { chooseColor() } }
        click(R.id.bold) { needSelection { editor.change { bold = !bold } } }
        click(R.id.stroke) { needSelection { editor.change { stroke = !stroke } } }
        click(R.id.shadow) { needSelection { editor.change { shadow = !shadow } } }
        click(R.id.delete) { needSelection { editor.deleteSelected() } }
        click(R.id.save) { save() }
    }

    private fun click(id: Int, action: () -> Unit) =
        findViewById<View>(id).setOnClickListener { action() }

    private fun toast(message: String) =
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private fun needSelection(action: (TextLayer) -> Unit) {
        val layer = editor.selected
        if (layer == null) toast("আগে কোনো লেখায় চাপ দিন") else action(layer)
    }

    private fun askText(current: String, done: (String) -> Unit) {
        val input = EditText(this).apply { setText(current) }
        AlertDialog.Builder(this)
            .setTitle("লেখা")
            .setView(input)
            .setPositiveButton("ঠিক আছে") { _, _ ->
                val text = input.text.toString()
                if (text.isNotBlank()) done(text)
            }
            .setNegativeButton("বাতিল", null)
            .show()
    }

    private fun chooseColor() {
        val names = arrayOf("সাদা", "কালো", "লাল", "হলুদ", "সবুজ", "নীল")
        val colors = intArrayOf(
            Color.WHITE, Color.BLACK, Color.RED, Color.YELLOW, Color.GREEN, Color.BLUE
        )
        AlertDialog.Builder(this)
            .setItems(names) { _, i -> editor.change { color = colors[i] } }
            .show()
    }

    private fun load(uri: Uri) {
        try {
            val source = ImageDecoder.createSource(contentResolver, uri)
            val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                // বড় ছবি ছোট করে নেওয়া, যাতে memory শেষ না হয়
                val longest = max(info.size.width, info.size.height)
                if (longest > 2048) {
                    val scale = 2048f / longest
                    decoder.setTargetSize(
                        max(1, (info.size.width * scale).toInt()),
                        max(1, (info.size.height * scale).toInt())
                    )
                }
            }
            editor.setImage(bitmap)
        } catch (e: Exception) {
            toast("ছবিটা খোলা গেল না")
        }
    }

    private fun save() {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "text_${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/TextOnPhoto")
        }
        var uri: Uri? = null
        try {
            uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            val ok = contentResolver.openOutputStream(uri!!)!!.use {
                editor.export().compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            check(ok)
            toast("Gallery-তে save হয়েছে")
        } catch (e: Exception) {
            uri?.let { contentResolver.delete(it, null, null) }
            toast("Save করা গেল না")
        }
    }
}
