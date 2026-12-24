package com.pixelstudiobd.editor

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.graphics.Typeface
import java.io.File
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.ByteArrayOutputStream
import java.io.ByteArrayInputStream
import android.graphics.*
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import kotlin.math.max

data class TextLayer(
    var id: Int = 0, var text: String, var x: Float, var y: Float,
    var size: Float = 52f, var color: Int = Color.WHITE,
    var alpha: Int = 255, var bold: Boolean = true, var italic: Boolean = false,
    var strokeColor: Int = Color.TRANSPARENT, var strokeWidth: Float = 0f,
    var shadow: Float = 0f, var rotation: Float = 0f, var spacing: Float = 0f,
    var background: Int = Color.TRANSPARENT, var padding: Float = 0f,
    var align: Paint.Align = Paint.Align.CENTER, var threeD: Float = 0f,
    var fontFileName: String? = null
)

class MainActivity : Activity() {
    private lateinit var editor: DesignCanvas
    private lateinit var info: TextView
    private lateinit var controls: LinearLayout
    private val undo = ArrayDeque<List<TextLayer>>()
    private val gallery = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) loadBackground(uri)
    }
    private val camera = registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) { editor.backgroundBitmap = bmp; editor.invalidate(); say("ছবি যোগ হয়েছে") }
    }
    private val fontPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importFont(uri)
    }
    private val plpImporter = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importPlp(uri)
    }
    private val plpExporter = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) exportPlp(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(22, 23, 31)
        window.navigationBarColor = Color.BLACK
        makeScreen()
    }

    private fun makeScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setBackgroundColor(Color.rgb(22, 23, 31))
        }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val name = TextView(this).apply {
            text = "Pixel Studio BD"; textSize = 20f; setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }
        top.addView(name, LinearLayout.LayoutParams(0, dp(46), 1f))
        top.addView(btn("＋") { addMenu() })
        top.addView(btn("Save") { saveProject() })
        top.addView(btn("⋮") { moreMenu() })
        root.addView(top)

        val tools = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        listOf("Undo", "Delete", "Zoom", "Grid", "Layers").forEach { label ->
            tools.addView(btn(label) {
                when(label) {
                    "Undo" -> undo()
                    "Delete" -> { snapshot(); editor.layers.removeAll { it.id == editor.selectedId }; editor.selectedId = null; editor.invalidate(); say("নির্বাচিত অবজেক্ট মুছে ফেলা হয়েছে") }
                    "Zoom" -> editor.zoom = if (editor.zoom >= 1.5f) 1f else editor.zoom + 0.25f; editor.invalidate()
                    "Grid" -> { editor.showGrid = !editor.showGrid; editor.invalidate() }
                    "Layers" -> layersDialog()
                }
            })
        }
        root.addView(tools)
        info = TextView(this).apply {
            text = "ক্যানভাসে টেক্সট নির্বাচন করুন অথবা + চাপুন"
            setTextColor(Color.LTGRAY); textSize = 12f; setPadding(4, dp(5), 4, dp(5))
        }
        root.addView(info)
        editor = DesignCanvas(this)
        val frame = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(45, 48, 59))
            addView(editor, FrameLayout.LayoutParams(-1, -1))
        }
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f).apply { setMargins(0, dp(6), 0, dp(8)) })

        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Background", "Text", "Effects", "Objects", "Export").forEach { tab ->
            tabs.addView(btn(tab) { showControls(tab) }, LinearLayout.LayoutParams(0, dp(44), 1f))
        }
        root.addView(tabs)
        controls = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(controls, LinearLayout.LayoutParams(-1, dp(116)))
        showControls("Text")
        setContentView(root)
    }

    private fun showControls(tab: String) {
        controls.removeAllViews()
        val scroller = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val items = when(tab) {
            "Background" -> listOf("Color","Transparent","Image Size","Crop","Image","From Gallery","From Camera")
            "Text" -> listOf("Edit Text","Style","Curve","Background","Align","Spacing","Line Spacing","Color","Texture","Opacity","Rotate","Mask","Font","Import Bengali Font","To Back","Position","Relative Position","Size","Padding")
            "Effects" -> listOf("Stroke","Shadow","Inner Shadow","Emboss","Perspective","3D Rotate","3D Text","3D Shadow","Reflection")
            "Objects" -> listOf("Stickers","Import","Draw","Shapes","Bezier","Arrow","Current Date")
            else -> listOf("Save as Project","Save as Image","Export Image","Image Format","PNG","JPG","Image Quality","Image Dimensions","Width","Height","My Projects","Recover Autosave","Open .PLP File","Export .PLP File")
        }
        items.forEach { item -> row.addView(btn(item) { perform(item) }) }
        scroller.addView(row)
        controls.addView(scroller, LinearLayout.LayoutParams(-1, dp(56)))
        val note = TextView(this).apply {
            text = when(tab) {
                "Text" -> "টেক্সট নির্বাচন করে সেটিংস প্রয়োগ করুন • ক্যানভাসে টেনে সরান"
                "Effects" -> "Stroke, Shadow, 3D ও অন্যান্য টেক্সট ইফেক্ট"
                "Background" -> "ক্যানভাসের ব্যাকগ্রাউন্ড ও সাইজ"
                "Objects" -> "নতুন অবজেক্ট যোগ করুন"
                else -> "প্রজেক্ট সংরক্ষণ ও PNG/JPG Export"
            }
            setTextColor(Color.LTGRAY); textSize = 11f; gravity = Gravity.CENTER
        }
        controls.addView(note, LinearLayout.LayoutParams(-1, dp(48)))
    }

    private fun perform(item: String) {
        val layer = editor.selected()
        when(item) {
            "Edit Text" -> editText()
            "Color" -> colorDialog(false)
            "Transparent" -> { editor.backgroundColor = Color.TRANSPARENT; editor.invalidate(); say("স্বচ্ছ ব্যাকগ্রাউন্ড") }
            "Image", "From Gallery", "Import" -> gallery.launch("image/*")
            "From Camera" -> camera.launch(null)
            "Image Size" -> imageSizeDialog()
            "Crop" -> say("Crop টুল: ছবির ক্রপিং পরবর্তী ধাপে যুক্ত হবে")
            "Style" -> styleDialog()
            "Curve" -> say("Curve সেটিংসের জন্য কার্ভ কন্ট্রোল পরবর্তী রিলিজে যুক্ত হবে")
            "Background" -> colorDialog(true)
            "Align" -> alignDialog()
            "Spacing", "Line Spacing" -> numberDialog(item, 0f, 30f) { v -> snapshot(); layer?.spacing = v; editor.invalidate() }
            "Texture", "Mask" -> say("$item: টেক্সচার/মাস্ক লাইব্রেরি পরবর্তী ধাপে যুক্ত হবে")
            "Opacity" -> numberDialog(item, 0f, 100f) { v -> snapshot(); layer?.alpha = (v * 2.55f).toInt(); editor.invalidate() }
            "Rotate", "3D Rotate" -> numberDialog(item, -180f, 180f) { v -> snapshot(); layer?.rotation = v; editor.invalidate() }
            "Font" -> fontDialog()
            "Import Bengali Font" -> fontPicker.launch(arrayOf("font/ttf", "font/otf", "application/octet-stream"))
            "To Back" -> { snapshot(); layer?.let { editor.layers.remove(it); editor.layers.add(0,it) }; editor.invalidate() }
            "Position", "Relative Position" -> positionDialog()
            "Size" -> numberDialog(item, 8f, 180f) { v -> snapshot(); layer?.size = v; editor.invalidate() }
            "Padding" -> numberDialog(item, 0f, 60f) { v -> snapshot(); layer?.padding = v; editor.invalidate() }
            "Stroke" -> numberDialog(item, 0f, 20f) { v -> snapshot(); layer?.strokeWidth = v; layer?.strokeColor = Color.BLACK; editor.invalidate() }
            "Shadow", "Inner Shadow", "3D Shadow" -> numberDialog(item, 0f, 30f) { v -> snapshot(); layer?.shadow = v; editor.invalidate() }
            "Emboss" -> { snapshot(); layer?.shadow = 5f; layer?.strokeWidth = max(layer?.strokeWidth ?: 0f, 1f); editor.invalidate() }
            "Perspective" -> numberDialog(item, -40f, 40f) { v -> snapshot(); layer?.rotation = v; editor.invalidate() }
            "3D Text" -> numberDialog(item, 0f, 20f) { v -> snapshot(); layer?.threeD = v; editor.invalidate() }
            "Reflection" -> { snapshot(); say("Reflection effect: demo implementation") }
            "Stickers" -> say("Sticker library will be added in the next asset pack")
            "Draw" -> { editor.drawMode = !editor.drawMode; say(if(editor.drawMode) "Draw mode চালু" else "Draw mode বন্ধ") }
            "Shapes" -> shapesDialog()
            "Bezier", "Arrow" -> say("$item object tool: পরবর্তী ধাপে যুক্ত হবে")
            "Current Date" -> { snapshot(); editor.addLayer(java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date()), editor.width/2f, editor.height/2f); editor.invalidate() }
            "Save as Project", "Save Project" -> saveProject()
            "Save as Image", "Export Image" -> exportImage()
            "Image Format", "PNG" -> exportImage()
            "JPG" -> exportImage(Bitmap.CompressFormat.JPEG)
            "Image Quality" -> numberDialog(item, 10f, 100f) { say("Export quality ${it.toInt()}%") }
            "Image Dimensions", "Width", "Height" -> imageSizeDialog()
            "My Projects" -> say("এই ডেমোতে প্রজেক্ট লোকালভাবে সংরক্ষণের ব্যবস্থা পরবর্তী ধাপে উন্নত হবে")
            "Recover Autosave" -> say("Autosave restore পরবর্তী ধাপে যুক্ত হবে")
            "Open .PLP File" -> plpImporter.launch(arrayOf("*/*"))
            "Export .PLP File" -> plpExporter.launch("PixelStudioBD_${System.currentTimeMillis()}.plp")
        }
    }

    private fun addMenu() {
        val opts = arrayOf("Text","Current Date","Sticker","Shapes","From Gallery","Draw")
        AlertDialog.Builder(this).setTitle("Add Object").setItems(opts) { _, i ->
            when(opts[i]) {
                "Text" -> addText()
                "Current Date" -> perform("Current Date")
                "Sticker" -> perform("Stickers")
                "Shapes" -> shapesDialog()
                "From Gallery" -> gallery.launch("image/*")
                "Draw" -> perform("Draw")
            }
        }.show()
    }
    private fun moreMenu() {
        val opts = arrayOf("Use image from gallery","Fullscreen","Use image from camera","Export image","Image size","Recover autosave","Open .plp file","Export .plp file","About")
        AlertDialog.Builder(this).setItems(opts) { _, i ->
            when(i) {
                0 -> gallery.launch("image/*")
                2 -> camera.launch(null)
                3 -> exportImage()
                4 -> imageSizeDialog()
                5 -> perform("Recover Autosave")
                6 -> perform("Open .PLP File")
                7 -> perform("Export .PLP File")
                8 -> AlertDialog.Builder(this).setMessage("Pixel Studio BD • Android Graphic Design Editor").setPositiveButton("OK",null).show()
            }
        }.show()
    }
    private fun addText() {
        val input = EditText(this).apply { setText("আপনার লেখা"); textSize = 20f }
        AlertDialog.Builder(this).setTitle("নতুন Text").setView(input)
            .setPositiveButton("Add") { _, _ ->
                snapshot()
                editor.addLayer(input.text.toString(), editor.width/2f, editor.height/2f)
                editor.invalidate(); say("Text layer যোগ হয়েছে")
            }.setNegativeButton("Cancel",null).show()
    }
    private fun editText() {
        val l = editor.selected() ?: return say("আগে একটি Text নির্বাচন করুন")
        val input = EditText(this).apply { setText(l.text) }
        AlertDialog.Builder(this).setTitle("Edit Text").setView(input)
            .setPositiveButton("OK") { _, _ -> snapshot(); l.text=input.text.toString(); editor.invalidate() }
            .setNegativeButton("Cancel",null).show()
    }
    private fun styleDialog() {
        val l=editor.selected() ?: return say("আগে Text নির্বাচন করুন")
        val opts=arrayOf("Bold On/Off","Italic On/Off","White","Yellow","Red")
        AlertDialog.Builder(this).setTitle("Text Style").setItems(opts) { _, i ->
            snapshot()
            when(i) { 0 -> l.bold=!l.bold; 1 -> l.italic=!l.italic; 2 -> l.color=Color.WHITE; 3 -> l.color=Color.YELLOW; 4 -> l.color=Color.RED }
            editor.invalidate()
        }.show()
    }
    private fun colorDialog(forBackground: Boolean) {
        val colors=intArrayOf(Color.WHITE,Color.BLACK,Color.RED,Color.YELLOW,Color.GREEN,Color.CYAN,Color.MAGENTA,Color.BLUE,Color.TRANSPARENT)
        val names=arrayOf("White","Black","Red","Yellow","Green","Cyan","Magenta","Blue","Transparent")
        AlertDialog.Builder(this).setTitle(if(forBackground) "Text Background" else "Choose Color")
            .setItems(names) { _, i ->
                if(forBackground) { snapshot(); editor.selected()?.background=colors[i] }
                else if(editor.selected()!=null) { snapshot(); editor.selected()!!.color=colors[i] }
                else editor.backgroundColor=colors[i]
                editor.invalidate()
            }.show()
    }
    private fun alignDialog() {
        val l=editor.selected() ?: return
        val a=arrayOf("Left","Center","Right")
        AlertDialog.Builder(this).setItems(a) { _, i -> snapshot(); l.align=when(i){0->Paint.Align.LEFT;1->Paint.Align.CENTER;else->Paint.Align.RIGHT}; editor.invalidate() }.show()
    }
    private fun fontDialog() {
        val l=editor.selected() ?: return say("আগে Text নির্বাচন করুন")
        val custom = File(filesDir, "fonts").listFiles()?.filter { it.isFile && (it.extension.lowercase() in listOf("ttf","otf")) } ?: emptyList()
        val choices = listOf("Sans Serif", "Serif", "Monospace", "Default") + custom.map { "Custom: ${it.name}" }
        AlertDialog.Builder(this).setTitle("Font Manager").setItems(choices.toTypedArray()) { _, i ->
            snapshot()
            if (i < 4) {
                l.fontFileName = null
                editor.fontFamily = when(i){1->"serif";2->"monospace";else->"sans-serif"}
            } else {
                l.fontFileName = custom[i-4].name
            }
            editor.invalidate()
        }.setNeutralButton("Import Bengali Font") { _, _ ->
            fontPicker.launch(arrayOf("font/ttf", "font/otf", "application/octet-stream"))
        }.show()
    }

    private fun importFont(uri: Uri) {
        try {
            val name = queryDisplayName(uri).substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext !in listOf("ttf", "otf")) return say("শুধু .TTF বা .OTF ফন্ট ফাইল নির্বাচন করুন")
            val dir = File(filesDir, "fonts").apply { mkdirs() }
            val safeName = "${System.currentTimeMillis()}_$name"
            val target = File(dir, safeName)
            contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { input.copyTo(it) } }
                ?: return say("ফন্ট ফাইল পড়া যায়নি")
            // Validate that Android can load the font before keeping it.
            Typeface.createFromFile(target)
            val layer = editor.selected()
            if (layer != null) { snapshot(); layer.fontFileName = safeName }
            editor.invalidate()
            say("ফন্ট ইমপোর্ট হয়েছে: $name")
        } catch (e: Exception) {
            say("ফন্ট ইমপোর্ট ব্যর্থ: ${e.localizedMessage}")
        }
    }

    private fun queryDisplayName(uri: Uri): String {
        var result = "custom_font.ttf"
        contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) result = c.getString(idx) ?: result
        }
        return result
    }

    private fun exportPlp(uri: Uri) {
        try {
            contentResolver.openOutputStream(uri)?.use { raw ->
                ZipOutputStream(raw).use { zip ->
                    zip.putNextEntry(ZipEntry("project.psbd"))
                    DataOutputStream(zip).apply {
                        writeUTF("PIXELSTUDIO_BD_PLP")
                        writeInt(1)
                        writeInt(editor.outputWidth); writeInt(editor.outputHeight)
                        writeInt(editor.backgroundColor)
                        writeInt(editor.layers.size)
                        editor.layers.forEach { l ->
                            writeInt(l.id); writeUTF(l.text); writeFloat(l.x); writeFloat(l.y)
                            writeFloat(l.size); writeInt(l.color); writeInt(l.alpha)
                            writeBoolean(l.bold); writeBoolean(l.italic)
                            writeInt(l.strokeColor); writeFloat(l.strokeWidth); writeFloat(l.shadow)
                            writeFloat(l.rotation); writeFloat(l.spacing); writeInt(l.background)
                            writeFloat(l.padding); writeUTF(l.align.name); writeFloat(l.threeD)
                            writeUTF(l.fontFileName ?: "")
                        }
                        writeInt(editor.shapes.size)
                        editor.shapes.forEach { sh -> writeUTF(sh.type); writeFloat(sh.x); writeFloat(sh.y); writeInt(sh.color) }
                        flush()
                    }
                    zip.closeEntry()
                    editor.backgroundBitmap?.let { bmp ->
                        zip.putNextEntry(ZipEntry("background.png"))
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, zip)
                        zip.closeEntry()
                    }
                    File(filesDir, "fonts").listFiles()?.filter { it.isFile }?.forEach { font ->
                        zip.putNextEntry(ZipEntry("fonts/${font.name}"))
                        font.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                    zip.putNextEntry(ZipEntry("README.txt"))
                    zip.write("Pixel Studio BD project format v1. This .plp is for Pixel Studio BD; it is not guaranteed compatible with PixelLab.".toByteArray())
                    zip.closeEntry()
                }
            }
            say("Pixel Studio BD .PLP প্রজেক্ট Export হয়েছে")
        } catch (e: Exception) { say("PLP Export ব্যর্থ: ${e.localizedMessage}") }
    }

    private fun importPlp(uri: Uri) {
        try {
            var projectBytes: ByteArray? = null
            var background: Bitmap? = null
            val importedFonts = mutableMapOf<String, ByteArray>()
            ZipInputStream(contentResolver.openInputStream(uri) ?: return say("ফাইল খোলা যায়নি")).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    when {
                        entry.name == "project.psbd" -> projectBytes = zip.readBytes()
                        entry.name == "background.png" -> background = BitmapFactory.decodeStream(zip)
                        entry.name.startsWith("fonts/") && !entry.isDirectory -> {
                            val safeName = entry.name.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
                            if (safeName.isNotBlank()) importedFonts[safeName] = zip.readBytes()
                        }
                    }
                    zip.closeEntry()
                }
            }
            if (importedFonts.isNotEmpty()) {
                val fontDir = File(filesDir, "fonts").apply { mkdirs() }
                importedFonts.forEach { (name, data) -> File(fontDir, name).writeBytes(data) }
            }
            val bytes = projectBytes ?: return say("এটি Pixel Studio BD-এর সমর্থিত PLP প্রজেক্ট নয়")
            DataInputStream(ByteArrayInputStream(bytes)).use { input ->
                if (input.readUTF() != "PIXELSTUDIO_BD_PLP") return say("অজানা PLP ফাইল ফরম্যাট")
                val version = input.readInt()
                if (version != 1) return say("এই PLP ভার্সন সমর্থিত নয়: $version")
                val outW=input.readInt(); val outH=input.readInt(); val bgColor=input.readInt()
                val count=input.readInt()
                if (count !in 0..500) return say("প্রজেক্টে Layer সংখ্যা গ্রহণযোগ্য নয়")
                val loaded= mutableListOf<TextLayer>()
                repeat(count) {
                    val id=input.readInt(); val text=input.readUTF(); val x=input.readFloat(); val y=input.readFloat()
                    val size=input.readFloat(); val color=input.readInt(); val alpha=input.readInt()
                    val bold=input.readBoolean(); val italic=input.readBoolean()
                    val strokeColor=input.readInt(); val strokeWidth=input.readFloat(); val shadow=input.readFloat()
                    val rotation=input.readFloat(); val spacing=input.readFloat(); val backgroundColor=input.readInt()
                    val padding=input.readFloat(); val align=runCatching { Paint.Align.valueOf(input.readUTF()) }.getOrDefault(Paint.Align.CENTER)
                    val threeD=input.readFloat(); val fontName=input.readUTF().ifBlank { null }
                    loaded.add(TextLayer(id,text,x,y,size,color,alpha,bold,italic,strokeColor,strokeWidth,shadow,rotation,spacing,backgroundColor,padding,align,threeD,fontName))
                }
                val shapeCount=input.readInt()
                if (shapeCount !in 0..500) return say("Shape সংখ্যা গ্রহণযোগ্য নয়")
                val loadedShapes= mutableListOf<ShapeItem>()
                repeat(shapeCount) { loadedShapes.add(ShapeItem(input.readUTF(),input.readFloat(),input.readFloat(),input.readInt())) }
                editor.layers.clear(); editor.layers.addAll(loaded)
                editor.shapes.clear(); editor.shapes.addAll(loadedShapes)
                editor.outputWidth=outW.coerceIn(1,5000); editor.outputHeight=outH.coerceIn(1,5000)
                editor.backgroundColor=bgColor; editor.backgroundBitmap=background
                editor.selectedId=loaded.lastOrNull()?.id
                editor.invalidate()
                say("PLP প্রজেক্ট Import হয়েছে (${loaded.size} Text Layers)")
            }
        } catch (e: Exception) { say("PLP Import ব্যর্থ: ${e.localizedMessage}") }
    }

    private fun positionDialog() {
        val l=editor.selected() ?: return
        val opts=arrayOf("Center","Top","Bottom","Left","Right")
        AlertDialog.Builder(this).setTitle("Position").setItems(opts) { _, i ->
            snapshot()
            when(i) {0->{l.x=editor.width/2f;l.y=editor.height/2f};1->l.y=l.size;2->l.y=editor.height-l.size;3->l.x=l.size;4->l.x=editor.width-l.size}
            editor.invalidate()
        }.show()
    }
    private fun shapesDialog() {
        val opts=arrayOf("Rectangle","Circle","Triangle")
        AlertDialog.Builder(this).setTitle("Shapes").setItems(opts) { _, i ->
            snapshot()
            editor.shapes.add(ShapeItem(opts[i],editor.width/2f,editor.height/2f,Color.CYAN))
            editor.invalidate()
        }.show()
    }
    private fun numberDialog(title:String,min:Float,max:Float,onValue:(Float)->Unit) {
        val bar=SeekBar(this).apply { this.max=100; progress=30 }
        val value=TextView(this).apply { text="Value: ${min+(max-min)*.3f}"; gravity=Gravity.CENTER }
        bar.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
            override fun onProgressChanged(s:SeekBar?,p:Int,u:Boolean){value.text="Value: ${"%.1f".format(min+(max-min)*p/100f)}"}
            override fun onStartTrackingTouch(s:SeekBar?){}
            override fun onStopTrackingTouch(s:SeekBar?){}
        })
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(20),dp(12),dp(20),0); addView(value); addView(bar) }
        AlertDialog.Builder(this).setTitle(title).setView(box)
            .setPositiveButton("Apply"){_,_->onValue(min+(max-min)*bar.progress/100f)}
            .setNegativeButton("Cancel",null).show()
    }
    private fun imageSizeDialog() {
        val presets=arrayOf("Custom","Square","Profile Picture (square)","YouTube channel banner","YouTube thumbnail","Facebook cover art","My Wallpaper Size","A4 Paper Size","Google Plus cover photo")
        AlertDialog.Builder(this).setTitle("Image Size Preset").setItems(presets){_,i->
            val dims=arrayOf(1080 to 1080,1080 to 1080,1080 to 1080,2560 to 1440,1280 to 720,1640 to 624,1440 to 3200,2480 to 3508,1200 to 600)
            if(i>0){editor.outputWidth=dims[i].first;editor.outputHeight=dims[i].second;say("${presets[i]}: ${dims[i].first} × ${dims[i].second}")}
        }.show()
    }
    private fun layersDialog() {
        val names=editor.layers.mapIndexed { i,l -> "${i+1}. ${l.text}" }.toTypedArray()
        if(names.isEmpty()) return say("কোনো Layer নেই")
        AlertDialog.Builder(this).setTitle("Layers").setItems(names){_,i->editor.selectedId=editor.layers[i].id;editor.invalidate();say("Layer selected")}
            .setNegativeButton("Close",null).show()
    }
    private fun snapshot() { undo.addLast(editor.layers.map { it.copy() }); if(undo.size>30) undo.removeFirst() }
    private fun undo() {
        if(undo.isNotEmpty()){editor.layers.clear();editor.layers.addAll(undo.removeLast());editor.selectedId=editor.layers.lastOrNull()?.id;editor.invalidate();say("Undo")}
        else say("Undo history empty")
    }
    private fun loadBackground(uri:Uri) {
        try { contentResolver.openInputStream(uri)?.use { editor.backgroundBitmap=BitmapFactory.decodeStream(it) }; editor.invalidate(); say("Background image added") }
        catch(e:Exception){say("ছবি খোলা যায়নি")}
    }
    private fun saveProject() {
        val prefs=getSharedPreferences("project",MODE_PRIVATE)
        val data=editor.layers.joinToString("\n") { "${it.text.replace("\n"," ")}|${it.x}|${it.y}|${it.size}|${it.color}" }
        prefs.edit().putString("layers",data).apply()
        say("Project local save হয়েছে")
    }
    private fun exportImage(format:Bitmap.CompressFormat=Bitmap.CompressFormat.PNG) {
        try {
            val w=editor.outputWidth.coerceIn(1,5000); val h=editor.outputHeight.coerceIn(1,5000)
            val bitmap=editor.renderBitmap(w,h)
            val ext=if(format==Bitmap.CompressFormat.PNG) "png" else "jpg"
            val cv=ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME,"PixelStudioBD_${System.currentTimeMillis()}.$ext")
                put(MediaStore.Images.Media.MIME_TYPE,if(ext=="png") "image/png" else "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/PixelStudioBD")
            }
            val uri=contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,cv)
            if(uri!=null) contentResolver.openOutputStream(uri)?.use { bitmap.compress(format,95,it) }
            say("ছবি Pictures/PixelStudioBD-তে Export হয়েছে")
        } catch(e:Exception){say("Export ব্যর্থ: ${e.localizedMessage}")}
    }
    private fun say(s:String){info.text=s}
    private fun btn(t:String,action:()->Unit)=Button(this).apply {
        text=t; textSize=10f; isAllCaps=false; minHeight=dp(42); setPadding(dp(5),0,dp(5),0)
        setOnClickListener { action() }
    }
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
}

data class ShapeItem(val type:String,var x:Float,var y:Float,var color:Int)
class DesignCanvas(ctx:android.content.Context):View(ctx) {
    val layers= mutableListOf<TextLayer>()
    val shapes= mutableListOf<ShapeItem>()
    var selectedId:Int?=null
    var backgroundBitmap:Bitmap?=null
    var backgroundColor:Int=Color.rgb(16,16,20)
    var showGrid=false
    var drawMode=false
    var zoom=1f
    var outputWidth=1080
    var outputHeight=1080
    var fontFamily="sans-serif"
    private var nextId=1
    private var lastX=0f
    private var lastY=0f
    private val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    fun selected()=layers.lastOrNull { it.id==selectedId }
    override fun onDraw(c:Canvas) {
        super.onDraw(c)
        c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        val save=c.save()
        c.scale(zoom,zoom,width/2f,height/2f)
        if(backgroundColor!=Color.TRANSPARENT) c.drawColor(backgroundColor)
        backgroundBitmap?.let { b ->
            val scale=max(width.toFloat()/b.width,height.toFloat()/b.height)
            val w=b.width*scale; val h=b.height*scale
            c.drawBitmap(b,null,RectF((width-w)/2,(height-h)/2,(width+w)/2,(height+h)/2),p)
        }
        if(showGrid){p.color=0x44777777; p.strokeWidth=1f; for(x in 0..width step 40)c.drawLine(x.toFloat(),0f,x.toFloat(),height.toFloat(),p);for(y in 0..height step 40)c.drawLine(0f,y.toFloat(),width.toFloat(),y.toFloat(),p)}
        shapes.forEach { s -> p.color=s.color; p.style=Paint.Style.FILL; when(s.type){"Circle"->c.drawCircle(s.x,s.y,55f,p);"Triangle"->{val path=Path().apply{moveTo(s.x,s.y-60);lineTo(s.x-55,s.y+45);lineTo(s.x+55,s.y+45);close()};c.drawPath(path,p)};else->c.drawRect(s.x-60,s.y-45,s.x+60,s.y+45,p)} }
        layers.forEach { l ->
            val type=if(l.bold) Typeface.BOLD else Typeface.NORMAL
            val customFont = l.fontFileName?.let { File(context.filesDir, "fonts/$it") }
            p.typeface = if (customFont != null && customFont.exists()) {
                runCatching { Typeface.create(Typeface.createFromFile(customFont), if(l.italic) Typeface.ITALIC else if(l.bold) Typeface.BOLD else Typeface.NORMAL) }.getOrElse { Typeface.create(fontFamily,type) }
            } else Typeface.create(fontFamily,type or if(l.italic) Typeface.ITALIC else 0)
            p.textSize=l.size; p.textAlign=l.align; p.alpha=l.alpha
            val x=l.x; val y=l.y
            c.save(); c.rotate(l.rotation,x,y)
            val widthText=p.measureText(l.text)
            if(l.background!=Color.TRANSPARENT){p.color=l.background;p.style=Paint.Style.FILL;p.alpha=l.alpha;c.drawRoundRect(x-widthText/2-l.padding,y-l.size-l.padding,x+widthText/2+l.padding,y+l.padding,8f,8f,p)}
            if(l.threeD>0){p.style=Paint.Style.FILL;p.color=Color.DKGRAY;p.alpha=l.alpha;for(i in 1..l.threeD.toInt())c.drawText(l.text,x+i*2f,y+i*2f,p)}
            if(l.strokeWidth>0){p.style=Paint.Style.STROKE;p.strokeWidth=l.strokeWidth;p.color=l.strokeColor;p.alpha=l.alpha;c.drawText(l.text,x,y,p)}
            p.style=Paint.Style.FILL;p.color=l.color;p.alpha=l.alpha
            if(l.shadow>0)p.setShadowLayer(l.shadow,2f,2f,Color.BLACK) else p.clearShadowLayer()
            if (l.spacing > 0f) {
                var cursor = x - p.measureText(l.text)/2f
                for (ch in l.text) { val piece=ch.toString(); c.drawText(piece,cursor,y,p); cursor += p.measureText(piece)+l.spacing }
            } else c.drawText(l.text,x,y,p)
            p.clearShadowLayer()
            if(l.id==selectedId){p.color=Color.CYAN;p.style=Paint.Style.STROKE;p.strokeWidth=2f;p.alpha=255;c.drawRect(x-widthText/2-8,y-l.size-8,x+widthText/2+8,y+8,p)}
            c.restore()
        }
        c.restoreToCount(save)
    }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        when(e.action){
            MotionEvent.ACTION_DOWN->{lastX=e.x;lastY=e.y; if(layers.isNotEmpty()){selectedId=layers.last().id};return true}
            MotionEvent.ACTION_MOVE->{val l=selected();if(l!=null&&!drawMode){l.x+=(e.x-lastX)/zoom;l.y+=(e.y-lastY)/zoom;invalidate()};lastX=e.x;lastY=e.y;return true}
            MotionEvent.ACTION_UP->{invalidate();return true}
        };return true
    }
    fun addLayer(text:String,x:Float,y:Float){val l=TextLayer(text=text,x=x,y=y);l.id=nextId++;layers.add(l);selectedId=l.id}
    fun renderBitmap(w:Int,h:Int):Bitmap {
        val oldW=width; val oldH=height
        val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        val c=Canvas(b); c.scale(w.toFloat()/oldW,h.toFloat()/oldH); draw(c); return b
    }
}
