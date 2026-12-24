package com.example.textonphoto

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

class TextLayer(
    var text: String,
    var x: Float,          // ছবির pixel অনুযায়ী অবস্থান
    var y: Float,
    var size: Float,
    var angle: Float = 0f,
    var color: Int = Color.WHITE,
    var bold: Boolean = false,
    var stroke: Boolean = false,
    var shadow: Boolean = true
)

class EditorView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private val layers = mutableListOf<TextLayer>()
    var selected: TextLayer? = null
        private set

    private var image: Bitmap = Bitmap.createBitmap(1080, 1080, Bitmap.Config.ARGB_8888)
        .apply { eraseColor(Color.DKGRAY) }

    private val toView = Matrix()
    private val toImage = Matrix()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG)

    private var lastX = 0f
    private var lastY = 0f
    private var lastDist = 0f
    private var lastAngle = 0f

    fun setImage(bitmap: Bitmap) {
        // আগের লেখাগুলো নতুন ছবির মাপে সরিয়ে নেওয়া
        val sx = bitmap.width.toFloat() / image.width
        val sy = bitmap.height.toFloat() / image.height
        layers.forEach { it.x *= sx; it.y *= sy; it.size *= sx }
        image = bitmap
        updateMatrix()
        invalidate()
    }

    fun addText(text: String) {
        val layer = TextLayer(text, image.width / 2f, image.height / 2f, image.width / 10f)
        layers.add(layer)
        selected = layer
        invalidate()
    }

    fun change(block: TextLayer.() -> Unit) {
        selected?.block()
        invalidate()
    }

    fun deleteSelected() {
        layers.remove(selected)
        selected = null
        invalidate()
    }

    fun export(): Bitmap {
        val out = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(image, 0f, 0f, imagePaint)
        layers.forEach { drawLayer(canvas, it) }
        return out
    }

    private fun updateMatrix() {
        if (width == 0 || height == 0) return
        val scale = min(width.toFloat() / image.width, height.toFloat() / image.height)
        toView.setScale(scale, scale)
        toView.postTranslate((width - image.width * scale) / 2, (height - image.height * scale) / 2)
        toView.invert(toImage)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = updateMatrix()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.save()
        canvas.concat(toView)
        canvas.clipRect(0, 0, image.width, image.height)
        canvas.drawBitmap(image, 0f, 0f, imagePaint)
        layers.forEach { drawLayer(canvas, it) }
        selected?.let { drawSelection(canvas, it) }
        canvas.restore()
    }

    private fun setup(layer: TextLayer) {
        paint.textSize = layer.size
        paint.typeface = if (layer.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        paint.style = Paint.Style.FILL
        paint.clearShadowLayer()
    }

    // লেখার বাক্স, লেখার কেন্দ্রকে (0,0) ধরে
    private fun bounds(layer: TextLayer): RectF {
        setup(layer)
        val lines = layer.text.split("\n")
        val w = lines.maxOf { paint.measureText(it) }
        val h = paint.fontSpacing * lines.size
        return RectF(-w / 2, -h / 2, w / 2, h / 2)
    }

    private fun drawLayer(canvas: Canvas, layer: TextLayer) {
        val box = bounds(layer)
        canvas.save()
        canvas.translate(layer.x, layer.y)
        canvas.rotate(layer.angle)
        var baseline = box.top - paint.ascent()
        for (line in layer.text.split("\n")) {
            if (layer.shadow) {
                paint.setShadowLayer(layer.size / 12, layer.size / 20, layer.size / 20, Color.BLACK)
            }
            if (layer.stroke) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = layer.size / 10
                paint.strokeJoin = Paint.Join.ROUND
                paint.color = if (layer.color == Color.BLACK) Color.WHITE else Color.BLACK
                canvas.drawText(line, 0f, baseline, paint)
                paint.clearShadowLayer()
                paint.style = Paint.Style.FILL
            }
            paint.color = layer.color
            canvas.drawText(line, 0f, baseline, paint)
            baseline += paint.fontSpacing
        }
        canvas.restore()
    }

    private fun drawSelection(canvas: Canvas, layer: TextLayer) {
        val box = bounds(layer)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.CYAN
            strokeWidth = image.width / 250f
        }
        canvas.save()
        canvas.translate(layer.x, layer.y)
        canvas.rotate(layer.angle)
        canvas.drawRect(box, p)
        canvas.restore()
    }

    private fun hit(layer: TextLayer, x: Float, y: Float): Boolean {
        val point = floatArrayOf(x - layer.x, y - layer.y)
        Matrix().apply { setRotate(-layer.angle) }.mapPoints(point)
        val box = bounds(layer)
        box.inset(-layer.size / 3, -layer.size / 3)
        return box.contains(point[0], point[1])
    }

    private fun distance(e: MotionEvent) = hypot(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0))

    private fun angle(e: MotionEvent) =
        Math.toDegrees(atan2(e.getY(1) - e.getY(0), e.getX(1) - e.getX(0)).toDouble()).toFloat()

    // এক আঙুলে সরানো, দুই আঙুলে ছোট-বড় ও ঘোরানো
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val p = floatArrayOf(event.x, event.y)
        toImage.mapPoints(p)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                selected = layers.lastOrNull { hit(it, p[0], p[1]) }
                lastX = p[0]
                lastY = p[1]
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                lastDist = distance(event)
                lastAngle = angle(event)
            }
            MotionEvent.ACTION_MOVE -> selected?.let { layer ->
                if (event.pointerCount >= 2) {
                    val d = distance(event)
                    val a = angle(event)
                    if (lastDist > 0) {
                        layer.size = (layer.size * d / lastDist).coerceIn(12f, image.width.toFloat())
                    }
                    layer.angle += a - lastAngle
                    lastDist = d
                    lastAngle = a
                } else {
                    layer.x = (layer.x + p[0] - lastX).coerceIn(0f, image.width.toFloat())
                    layer.y = (layer.y + p[1] - lastY).coerceIn(0f, image.height.toFloat())
                    lastX = p[0]
                    lastY = p[1]
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                // যে আঙুল রয়ে গেল সেখান থেকে আবার শুরু, যাতে লেখা লাফ না দেয়
                val keep = if (event.actionIndex == 0) 1 else 0
                val q = floatArrayOf(event.getX(keep), event.getY(keep))
                toImage.mapPoints(q)
                lastX = q[0]
                lastY = q[1]
            }
        }
        invalidate()
        return true
    }
}
