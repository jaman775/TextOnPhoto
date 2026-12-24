package com.example.textonphoto

import android.graphics.*
import java.io.File
import kotlin.math.*

object Renderer {
    private val bitmaps = HashMap<String, Bitmap?>()
    private val fonts = HashMap<String, Typeface>()

    private fun bitmap(path: String) = bitmaps.getOrPut(path) { BitmapFactory.decodeFile(path) }

    private fun paint(l: Layer) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = l.size
        letterSpacing = l.spacing
        val base = if (l.font.isEmpty()) Typeface.DEFAULT else fonts.getOrPut(l.font) {
            try { Typeface.createFromFile(File(l.font)) } catch (e: Exception) { Typeface.DEFAULT }
        }
        val style = (if (l.bold) Typeface.BOLD else 0) or (if (l.italic) Typeface.ITALIC else 0)
        typeface = Typeface.create(base, style)
    }

    fun bounds(l: Layer): RectF {
        var w = l.size
        var h = l.size * l.aspect
        if (l.type == "text") {
            val p = paint(l)
            val lines = l.text.split("\n")
            w = lines.maxOf { p.measureText(it) }
            h = p.fontSpacing * l.lineSpacing / 100f * lines.size
            if (l.curve != 0) h += w * abs(l.curve) / 360f
        }
        val pad = l.size * l.padding / if (l.type == "text") 100f else 1000f
        return RectF(-w / 2 - pad, -h / 2 - pad, w / 2 + pad, h / 2 + pad)
    }

    fun draw(c: Canvas, doc: Doc) {
        if (doc.color != 0) c.drawColor(doc.color)
        if (doc.image.isNotEmpty()) bitmap(doc.image)?.let { b ->
            // ছবি না টেনে পুরো canvas ভরা
            val s = max(doc.width.toFloat() / b.width, doc.height.toFloat() / b.height)
            val w = b.width * s
            val h = b.height * s
            val left = (doc.width - w) / 2
            val top = (doc.height - h) / 2
            c.drawBitmap(b, null, RectF(left, top, left + w, top + h),
                Paint(Paint.FILTER_BITMAP_FLAG))
        }
        doc.layers.filter { !it.hidden }.forEach { drawLayer(c, it) }
    }

    private fun drawLayer(c: Canvas, l: Layer) {
        val count = c.saveLayerAlpha(null, l.opacity * 255 / 100)
        c.translate(l.x, l.y)
        c.rotate(l.angle)
        if (l.rotateX != 0 || l.rotateY != 0) {
            val m = Matrix()
            val camera = Camera()
            camera.rotateX(l.rotateX.toFloat())
            camera.rotateY(l.rotateY.toFloat())
            camera.getMatrix(m)
            c.concat(m)
        }
        if (l.reflection > 0) {
            val box = bounds(l)
            val r = c.saveLayerAlpha(null, l.reflection * 255 / 100)
            c.scale(1f, -1f, 0f, box.bottom)
            content(c, l)
            c.restoreToCount(r)
        }
        content(c, l)
        c.restoreToCount(count)
    }

    private fun content(c: Canvas, l: Layer) {
        val box = bounds(l)
        if (l.background != 0) {
            c.drawRect(box, Paint().apply { color = l.background })
        }
        when (l.type) {
            "text" -> text(c, l)
            "image" -> bitmap(l.path)?.let {
                val h = l.size * l.aspect
                val p = Paint(Paint.FILTER_BITMAP_FLAG)
                if (l.shadow > 0) p.setShadowLayer(
                    l.shadow.toFloat(), l.shadow / 2f, l.shadow / 2f, l.shadowColor)
                c.drawBitmap(it, null, RectF(-l.size / 2, -h / 2, l.size / 2, h / 2), p)
            }
            else -> shape(c, l)
        }
    }

    private fun shape(c: Canvas, l: Layer) {
        val w = l.size / 2
        val h = l.size * l.aspect / 2
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = l.color
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        if (l.shadow > 0) p.setShadowLayer(
            l.shadow.toFloat(), l.shadow / 2f, l.shadow / 2f, l.shadowColor)
        val path = Path()
        when (l.type) {
            "rect" -> path.addRect(-w, -h, w, h, Path.Direction.CW)
            "oval" -> path.addOval(-w, -h, w, h, Path.Direction.CW)
            "line", "arrow" -> {
                p.style = Paint.Style.STROKE
                p.strokeWidth = max(2f, l.size / 30)
                path.moveTo(-w, 0f)
                path.lineTo(w, 0f)
                if (l.type == "arrow") {
                    path.moveTo(w - h * 2, -h)
                    path.lineTo(w, 0f)
                    path.lineTo(w - h * 2, h)
                }
            }
            "draw" -> {
                p.style = Paint.Style.STROKE
                val s = l.size / l.baseWidth
                p.strokeWidth = max(2f, 8f * s)
                for (i in l.points.indices step 2) {
                    val px = l.points[i] * s
                    val py = l.points[i + 1] * s
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
            }
        }
        c.drawPath(path, p)
        if (l.stroke > 0 && (l.type == "rect" || l.type == "oval")) {
            p.clearShadowLayer()
            p.style = Paint.Style.STROKE
            p.strokeWidth = l.stroke.toFloat()
            p.color = l.strokeColor
            c.drawPath(path, p)
        }
    }

    private fun text(c: Canvas, l: Layer) {
        val p = paint(l)
        val lines = l.text.split("\n")
        val width = lines.maxOf { p.measureText(it) }
        val step = p.fontSpacing * l.lineSpacing / 100f
        var y = -step * lines.size / 2 - p.ascent()

        fun line(value: String, dx: Float, dy: Float) {
            val w = p.measureText(value)
            val x = when (l.align) { 0 -> -width / 2; 2 -> width / 2 - w; else -> -w / 2 }
            if (l.curve == 0) {
                c.drawText(value, x + dx, y + dy, p)
                return
            }
            // বৃত্তের চাপ বরাবর লেখা
            val sweep = l.curve.toFloat().coerceIn(-359f, 359f)
            val radius = (w / Math.toRadians(abs(sweep).toDouble())).toFloat()
            val up = sweep > 0
            val cy = if (up) y + radius else y - radius
            val oval = RectF(dx - radius, cy - radius + dy, dx + radius, cy + radius + dy)
            val path = Path()
            path.addArc(oval, (if (up) 270f else 90f) - sweep / 2, sweep)
            c.drawTextOnPath(value, path, 0f, 0f, p)
        }

        for (value in lines) {
            p.style = Paint.Style.FILL
            // 3D: গাঢ় রঙে পরপর কয়েকটা কপি
            p.color = Color.rgb(
                Color.red(l.color) / 2, Color.green(l.color) / 2, Color.blue(l.color) / 2)
            for (i in l.depth downTo 1) line(value, i.toFloat(), i.toFloat())
            if (l.shadow > 0) p.setShadowLayer(
                l.shadow.toFloat(), l.shadow / 2f, l.shadow / 2f, l.shadowColor)
            if (l.stroke > 0) {
                p.style = Paint.Style.STROKE
                p.strokeWidth = l.stroke.toFloat()
                p.strokeJoin = Paint.Join.ROUND
                p.color = l.strokeColor
                line(value, 0f, 0f)
                p.clearShadowLayer()
                p.style = Paint.Style.FILL
            }
            p.color = l.color
            line(value, 0f, 0f)
            p.clearShadowLayer()
            y += step
        }
    }
}
