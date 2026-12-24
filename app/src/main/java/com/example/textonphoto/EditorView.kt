package com.example.textonphoto

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

class EditorView(context: Context) : View(context) {
    var doc = Doc()
    var selected: Layer? = null
    var grid = false
    var zoom = 1f
    var drawing = false
    var drawColor = Color.YELLOW
    var onSelect: () -> Unit = {}
    var beforeChange: () -> Unit = {}

    private val toView = Matrix()
    private val toImage = Matrix()
    private var lastX = 0f
    private var lastY = 0f
    private var lastDist = 0f
    private var lastAngle = 0f
    private var moved = false
    private val stroke = mutableListOf<Float>()

    private fun updateMatrix() {
        if (width == 0 || height == 0) return
        val s = min(width.toFloat() / doc.width, height.toFloat() / doc.height) * zoom
        toView.setScale(s, s)
        toView.postTranslate((width - doc.width * s) / 2, (height - doc.height * s) / 2)
        toView.invert(toImage)
    }

    override fun onDraw(canvas: Canvas) {
        updateMatrix()
        canvas.save()
        canvas.concat(toView)
        canvas.clipRect(0, 0, doc.width, doc.height)
        if (doc.color == 0) canvas.drawColor(Color.LTGRAY)
        Renderer.draw(canvas, doc)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.STROKE
        p.strokeWidth = doc.width / 400f
        if (grid) {
            p.color = 0x88888888.toInt()
            for (i in 1..7) {
                val x = doc.width * i / 8f
                val y = doc.height * i / 8f
                canvas.drawLine(x, 0f, x, doc.height.toFloat(), p)
                canvas.drawLine(0f, y, doc.width.toFloat(), y, p)
            }
        }
        selected?.let {
            p.color = Color.CYAN
            canvas.save()
            canvas.translate(it.x, it.y)
            canvas.rotate(it.angle)
            canvas.drawRect(Renderer.bounds(it), p)
            canvas.restore()
        }
        if (stroke.size >= 4) {
            p.color = drawColor
            p.strokeWidth = 8f
            for (i in 0 until stroke.size - 2 step 2) {
                canvas.drawLine(stroke[i], stroke[i + 1], stroke[i + 2], stroke[i + 3], p)
            }
        }
        canvas.restore()
    }

    private fun hit(l: Layer, x: Float, y: Float): Boolean {
        val point = floatArrayOf(x - l.x, y - l.y)
        Matrix().apply { setRotate(-l.angle) }.mapPoints(point)
        val box = Renderer.bounds(l)
        box.inset(-doc.width / 40f, -doc.width / 40f)
        return box.contains(point[0], point[1])
    }

    private fun finishDrawing() {
        if (stroke.size < 4) return
        val xs = stroke.filterIndexed { i, _ -> i % 2 == 0 }
        val ys = stroke.filterIndexed { i, _ -> i % 2 == 1 }
        val l = Layer("draw")
        val w = max(1f, xs.maxOf { it } - xs.minOf { it })
        val h = max(1f, ys.maxOf { it } - ys.minOf { it })
        l.x = xs.minOf { it } + w / 2
        l.y = ys.minOf { it } + h / 2
        l.size = w
        l.baseWidth = w
        l.aspect = h / w
        l.color = drawColor
        l.points = MutableList(stroke.size) { stroke[it] - if (it % 2 == 0) l.x else l.y }
        beforeChange()
        doc.layers.add(l)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val p = floatArrayOf(e.x, e.y)
        toImage.mapPoints(p)
        if (drawing) {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { stroke.clear(); stroke.add(p[0]); stroke.add(p[1]) }
                MotionEvent.ACTION_MOVE -> { stroke.add(p[0]); stroke.add(p[1]) }
                MotionEvent.ACTION_UP -> { finishDrawing(); stroke.clear() }
            }
            invalidate()
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                selected = doc.layers.lastOrNull { !it.hidden && !it.locked && hit(it, p[0], p[1]) }
                lastX = p[0]; lastY = p[1]
                moved = false
                onSelect()
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                lastDist = hypot(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0))
                lastAngle = angleOf(e)
            }
            MotionEvent.ACTION_MOVE -> selected?.let { l ->
                if (!moved && e.pointerCount == 1 &&
                    hypot(p[0] - lastX, p[1] - lastY) < doc.width / 100f) return true
                if (!moved) { beforeChange(); moved = true }
                if (e.pointerCount >= 2) {
                    val d = hypot(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0))
                    val a = angleOf(e)
                    if (lastDist > 0) l.size = (l.size * d / lastDist).coerceIn(10f, doc.width * 3f)
                    l.angle += a - lastAngle
                    lastDist = d; lastAngle = a
                } else {
                    l.x += p[0] - lastX
                    l.y += p[1] - lastY
                    lastX = p[0]; lastY = p[1]
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val keep = if (e.actionIndex == 0) 1 else 0
                val q = floatArrayOf(e.getX(keep), e.getY(keep))
                toImage.mapPoints(q)
                lastX = q[0]; lastY = q[1]
            }
        }
        invalidate()
        return true
    }

    private fun angleOf(e: MotionEvent) =
        Math.toDegrees(atan2(e.getY(1) - e.getY(0), e.getX(1) - e.getX(0)).toDouble()).toFloat()
}
