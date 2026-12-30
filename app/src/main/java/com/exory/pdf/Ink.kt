package com.exory.pdf

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import android.widget.SeekBar
import kotlin.math.hypot

// Koordinat dan tebal disimpan relatif terhadap lebar/tinggi halaman
class Dot(val x: Float, val y: Float, val w: Float)
class Stroke(val color: Int, val dots: List<Dot>)

// Catmull-Rom diubah menjadi Bezier kubik antara titik i dan i+1
fun controls(d: List<Dot>, i: Int): FloatArray {
    val a = d[maxOf(i - 1, 0)]; val b = d[i]; val c = d[i + 1]; val e = d[minOf(i + 2, d.lastIndex)]
    return floatArrayOf(b.x + (c.x - a.x) / 6, b.y + (c.y - a.y) / 6, c.x - (e.x - b.x) / 6, c.y - (e.y - b.y) / 6, c.x, c.y)
}

// Titik dirapatkan agar penghapus bisa memotong sebagian goresan
fun densify(d: List<Dot>): List<Dot> {
    if (d.size < 2) return d
    val out = mutableListOf(d[0])
    for (i in 0 until d.lastIndex) {
        val c = controls(d, i); val p = d[i]; val q = d[i + 1]
        val n = (hypot(q.x - p.x, q.y - p.y) / 0.008f).toInt().coerceIn(1, 40)
        for (k in 1..n) {
            val t = k / n.toFloat(); val u = 1 - t
            fun at(a: Float, b: Float, m: Float, z: Float) = u * u * u * a + 3 * u * u * t * b + 3 * u * t * t * m + t * t * t * z
            out.add(Dot(at(p.x, c[0], c[2], q.x), at(p.y, c[1], c[3], q.y), p.w + (q.w - p.w) * t))
        }
    }
    return out
}

fun drawStroke(canvas: Canvas, s: Stroke, left: Float, top: Float, sx: Float, sy: Float, marker: Boolean) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        color = s.color; if (marker) alpha = 100
    }
    val d = s.dots
    if (d.size == 1) { paint.strokeWidth = d[0].w * sx; canvas.drawPoint(left + d[0].x * sx, top + d[0].y * sy, paint); return }
    val path = Path()
    for (i in 0 until d.lastIndex) {
        if (!marker || i == 0) { path.rewind(); path.moveTo(left + d[i].x * sx, top + d[i].y * sy) }
        val c = controls(d, i)
        path.cubicTo(left + c[0] * sx, top + c[1] * sy, left + c[2] * sx, top + c[3] * sy, left + c[4] * sx, top + c[5] * sy)
        // Stabilo digambar sekali sebagai satu jalur supaya transparansinya rata
        if (!marker) { paint.strokeWidth = d[i].w * sx; canvas.drawPath(path, paint) }
    }
    if (marker) { paint.strokeWidth = d[0].w * sx; canvas.drawPath(path, paint) }
}

// Tebal mengikuti kecepatan (cepat = tipis) dan tekanan stylus
class Nib(private val density: Float) {
    private var x = 0f; private var y = 0f; private var time = 0L; private var factor = 1f
    fun start(px: Float, py: Float, t: Long) { x = px; y = py; time = t; factor = 1f }
    fun next(px: Float, py: Float, t: Long, stylus: Boolean, pressure: Float): Float {
        val speed = hypot(px - x, py - y) / density / maxOf(1L, t - time)
        factor = factor * 0.7f + (1.35f - speed * 0.4f).coerceIn(0.6f, 1.35f) * 0.3f
        x = px; y = py; time = t
        return if (stylus) factor * (0.4f + pressure.coerceIn(0f, 1f)) else factor
    }
}

// Baris "−  garis  +"
fun stepRow(context: Context, max: Int, start: Int, changed: (Int) -> Unit) = android.widget.LinearLayout(context).apply {
    gravity = android.view.Gravity.CENTER_VERTICAL
    setPadding(16, 4, 16, 4)
    val bar = SeekBar(context)
    bar.max = max
    bar.progress = start
    bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) { changed(p) }
        override fun onStartTrackingTouch(s: SeekBar) {}
        override fun onStopTrackingTouch(s: SeekBar) {}
    })
    fun sign(value: String, direction: Int) = android.widget.TextView(context).apply {
        text = value; textSize = 30f; gravity = android.view.Gravity.CENTER
        setTextColor(Color.rgb(0, 121, 107)); setPadding(36, 0, 36, 0)
        setOnClickListener { bar.progress = bar.progress + direction * maxOf(1, max / 20) }
    }
    addView(sign("−", -1))
    addView(bar, android.widget.LinearLayout.LayoutParams(0, -2, 1f))
    addView(sign("+", 1))
}

fun thicknessBar(context: Context, start: Int, changed: (Float) -> Unit) =
    stepRow(context, 100, start) { changed(0.4f + it / 100f * 3.6f) }

fun scaled(s: Stroke, ratio: Float) = Stroke(s.color, s.dots.map { Dot(it.x, it.y, it.w * ratio) })

// Halaman yang bisa dicubit dan digeser
abstract class ZoomView(context: Context, val page: Bitmap) : View(context) {
    protected val area = RectF()
    var zoom = 1f
        private set
    protected var panX = 0f
    protected var panY = 0f
    private var multi = false
    private var span = 1f
    private var midX = 0f
    private var midY = 0f

    fun zoomBy(k: Float, x: Float = width / 2f, y: Float = height / 2f) {
        val next = (zoom * k).coerceIn(1f, 5f)
        val r = next / zoom
        panX = (x - width / 2f) * (1 - r) + panX * r
        panY = (y - height / 2f) * (1 - r) + panY * r
        zoom = next
        clamp()
        invalidate()
    }

    fun fit() { zoom = 1f; panX = 0f; panY = 0f; clamp(); invalidate() }

    fun pan(dx: Float, dy: Float) { panX += dx; panY += dy; clamp(); invalidate() }

    private fun clamp() {
        val s = minOf(width.toFloat() / page.width, height.toFloat() / page.height) * zoom
        val w = page.width * s
        val h = page.height * s
        val mx = maxOf(0f, (w - width) / 2)
        val my = maxOf(0f, (h - height) / 2)
        panX = panX.coerceIn(-mx, mx)
        panY = panY.coerceIn(-my, my)
        area.set((width - w) / 2 + panX, (height - h) / 2 + panY, (width + w) / 2 + panX, (height + h) / 2 + panY)
    }

    override fun onDraw(canvas: Canvas) { clamp(); canvas.drawBitmap(page, null, area, null) }

    // true jika sentuhan dipakai dua jari: cubit = zoom, geser = pan
    protected fun twoFingers(e: MotionEvent, began: () -> Unit): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) multi = false
        if (e.pointerCount >= 2) {
            val d = maxOf(1f, hypot(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0)))
            val x = (e.getX(0) + e.getX(1)) / 2
            val y = (e.getY(0) + e.getY(1)) / 2
            if (e.actionMasked == MotionEvent.ACTION_POINTER_DOWN) { if (!multi) began(); multi = true }
            else if (e.actionMasked == MotionEvent.ACTION_MOVE) { pan(x - midX, y - midY); zoomBy(d / span, x, y) }
            span = d; midX = x; midY = y
        }
        return multi
    }
}
