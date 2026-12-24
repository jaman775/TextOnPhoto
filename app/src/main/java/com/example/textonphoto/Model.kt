package com.example.textonphoto

import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

class Layer(var type: String) { // text, image, rect, oval, line, arrow, draw
    var text = ""
    var path = ""            // ছবি layer-এর file
    var font = ""            // নিজের font file
    var x = 0f
    var y = 0f
    var size = 100f          // text হলে অক্ষরের মাপ, অন্য সব হলে প্রস্থ
    var aspect = 1f          // উচ্চতা / প্রস্থ
    var baseWidth = 1f
    var points = mutableListOf<Float>()
    var angle = 0f
    var color = Color.WHITE
    var opacity = 100
    var bold = false
    var italic = false
    var align = 1            // 0 বাম, 1 মাঝে, 2 ডান
    var spacing = 0f
    var lineSpacing = 100
    var padding = 10
    var curve = 0
    var stroke = 0
    var strokeColor = Color.BLACK
    var shadow = 0
    var shadowColor = Color.BLACK
    var background = 0       // 0 মানে নেই
    var depth = 0            // 3D text
    var rotateX = 0
    var rotateY = 0
    var reflection = 0
    var locked = false
    var hidden = false

    fun toJson(): JSONObject = JSONObject()
        .put("type", type).put("text", text).put("path", path).put("font", font)
        .put("x", x.toDouble()).put("y", y.toDouble()).put("size", size.toDouble())
        .put("aspect", aspect.toDouble()).put("baseWidth", baseWidth.toDouble())
        .put("points", JSONArray().also { a -> points.forEach { a.put(it.toDouble()) } })
        .put("angle", angle.toDouble()).put("color", color).put("opacity", opacity)
        .put("bold", bold).put("italic", italic).put("align", align)
        .put("spacing", spacing.toDouble()).put("lineSpacing", lineSpacing)
        .put("padding", padding).put("curve", curve)
        .put("stroke", stroke).put("strokeColor", strokeColor)
        .put("shadow", shadow).put("shadowColor", shadowColor)
        .put("background", background).put("depth", depth)
        .put("rotateX", rotateX).put("rotateY", rotateY).put("reflection", reflection)
        .put("locked", locked).put("hidden", hidden)

    companion object {
        fun from(j: JSONObject) = Layer(j.getString("type")).apply {
            text = j.getString("text"); path = j.getString("path"); font = j.getString("font")
            x = j.getDouble("x").toFloat(); y = j.getDouble("y").toFloat()
            size = j.getDouble("size").toFloat(); aspect = j.getDouble("aspect").toFloat()
            baseWidth = j.getDouble("baseWidth").toFloat()
            val a = j.getJSONArray("points")
            points = MutableList(a.length()) { a.getDouble(it).toFloat() }
            angle = j.getDouble("angle").toFloat(); color = j.getInt("color")
            opacity = j.getInt("opacity"); bold = j.getBoolean("bold")
            italic = j.getBoolean("italic"); align = j.getInt("align")
            spacing = j.getDouble("spacing").toFloat(); lineSpacing = j.getInt("lineSpacing")
            padding = j.getInt("padding"); curve = j.getInt("curve")
            stroke = j.getInt("stroke"); strokeColor = j.getInt("strokeColor")
            shadow = j.getInt("shadow"); shadowColor = j.getInt("shadowColor")
            background = j.getInt("background"); depth = j.getInt("depth")
            rotateX = j.getInt("rotateX"); rotateY = j.getInt("rotateY")
            reflection = j.getInt("reflection")
            locked = j.getBoolean("locked"); hidden = j.getBoolean("hidden")
        }
    }
}

class Doc {
    var width = 1080
    var height = 1080
    var color = Color.BLACK   // 0 মানে transparent
    var image = ""
    val layers = mutableListOf<Layer>()

    fun toJson(): String = JSONObject()
        .put("width", width).put("height", height).put("color", color).put("image", image)
        .put("layers", JSONArray().also { a -> layers.forEach { a.put(it.toJson()) } })
        .toString()

    companion object {
        fun from(text: String) = Doc().apply {
            val j = JSONObject(text)
            width = j.getInt("width"); height = j.getInt("height")
            color = j.getInt("color"); image = j.getString("image")
            val a = j.getJSONArray("layers")
            for (i in 0 until a.length()) layers.add(Layer.from(a.getJSONObject(i)))
        }
    }
}
