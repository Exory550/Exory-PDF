package com.exory.pdf

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState

private const val PEN = 0.005f
private const val MARKER = 0.03f

// Titik disimpan sebagai pecahan 0..1 dari halaman yang tampil
private class DrawView(context: Context, val page: Bitmap, val marker: Boolean) : View(context) {
    val strokes = mutableListOf<MutableList<PointF>>()
    private val area = RectF()
    val colors = mutableListOf<Int>()
    var ink = if (marker) Color.rgb(255, 220, 0) else Color.rgb(200, 30, 30)
    var zoom = 1f
        private set
    private var panX = 0f
    private var panY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var moving = false
    private val hold = HoldPan(this, { zoom > 1f },
        { strokes.removeLastOrNull(); colors.removeLastOrNull(); invalidate() },
        { dx, dy -> panX += dx; panY += dy; invalidate() })

    fun zoomBy(factor: Float) {
        val next = (zoom * factor).coerceIn(1f, 5f)
        panX *= next / zoom
        panY *= next / zoom
        zoom = next
        invalidate()
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = if (marker) Color.argb(100, 255, 220, 0) else Color.rgb(200, 30, 30)
    }

    override fun onDraw(canvas: Canvas) {
        val scale = minOf(width.toFloat() / page.width, height.toFloat() / page.height) * zoom
        val w = page.width * scale
        val h = page.height * scale
        val maxX = maxOf(0f, (w - width) / 2)
        val maxY = maxOf(0f, (h - height) / 2)
        panX = panX.coerceIn(-maxX, maxX)
        panY = panY.coerceIn(-maxY, maxY)
        area.set((width - w) / 2 + panX, (height - h) / 2 + panY, (width + w) / 2 + panX, (height + h) / 2 + panY)
        canvas.drawBitmap(page, null, area, null)
        paint.strokeWidth = area.width() * if (marker) MARKER else PEN
        strokes.forEachIndexed { n, s ->
            paint.color = colors[n]
            if (marker) paint.alpha = 100
            val path = Path()
            s.forEachIndexed { i, p ->
                val x = area.left + p.x * area.width()
                val y = area.top + p.y * area.height()
                if (i == 0) { path.moveTo(x, y); path.lineTo(x, y) } else path.lineTo(x, y)
            }
            canvas.drawPath(path, paint)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (hold.handle(e)) return true
        // Dua jari menggeser halaman, satu jari menggambar
        if (e.actionMasked == MotionEvent.ACTION_DOWN) moving = false
        if (e.pointerCount >= 2) {
            val x = (e.getX(0) + e.getX(1)) / 2
            val y = (e.getY(0) + e.getY(1)) / 2
            if (!moving) { strokes.removeLastOrNull(); colors.removeLastOrNull(); moving = true }
            else if (e.actionMasked == MotionEvent.ACTION_MOVE) { panX += x - lastX; panY += y - lastY }
            lastX = x
            lastY = y
            invalidate()
        }
        if (moving) return true
        val point = PointF(
            ((e.x - area.left) / area.width()).coerceIn(0f, 1f),
            ((e.y - area.top) / area.height()).coerceIn(0f, 1f))
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { strokes.add(mutableListOf(point)); colors.add(ink) }
        else if (e.actionMasked == MotionEvent.ACTION_MOVE) strokes.lastOrNull()?.add(point)
        invalidate()
        return true
    }
}

fun Activity.drawOn(page: Bitmap, marker: Boolean, done: (List<List<PointF>>, List<Int>) -> Unit) {
    val dialog = Dialog(this, android.R.style.Theme_Material_Light_NoActionBar)
    val view = DrawView(this, page, marker)
    val bar = toolBar(listOf(
        Triple(R.drawable.bar_close, barLabel("Batal", "Cancel")) { dialog.dismiss() },
        Triple(R.drawable.bar_zoomout, barLabel("Perkecil", "Zoom out")) { view.zoomBy(0.67f) },
        Triple(R.drawable.bar_zoomin, barLabel("Perbesar", "Zoom in")) { view.zoomBy(1.5f) },
        Triple(R.drawable.bar_undo, barLabel("Urungkan", "Undo")) {
            view.strokes.removeLastOrNull(); view.colors.removeLastOrNull(); view.invalidate() },
        Triple(R.drawable.bar_check, barLabel("Terapkan", "Apply")) {
            dialog.dismiss(); if (view.strokes.isNotEmpty()) done(view.strokes, view.colors) }))
    val palette = LinearLayout(this).apply { setBackgroundColor(Color.WHITE); setPadding(0, 20, 0, 20) }
    val choices = if (marker) listOf(Color.rgb(255, 220, 0), Color.rgb(60, 220, 90),
        Color.rgb(60, 170, 255), Color.rgb(190, 110, 255), Color.rgb(255, 140, 0))
    else listOf(Color.rgb(200, 30, 30), Color.BLACK, Color.rgb(20, 70, 200),
        Color.rgb(20, 140, 60), Color.rgb(130, 40, 170))
    val dots = mutableListOf<View>()
    val size = (40 * resources.displayMetrics.density).toInt()
    fun mark() = dots.forEachIndexed { i, dot ->
        dot.background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(choices[i])
            if (view.ink == choices[i]) setStroke(size / 8, Color.rgb(27, 36, 65))
        }
    }
    for (color in choices) {
        val dot = View(this).apply { setOnClickListener { view.ink = color; mark() } }
        dots.add(dot)
        palette.addView(LinearLayout(this).apply { gravity = android.view.Gravity.CENTER; addView(dot, size, size) },
            LinearLayout.LayoutParams(0, -2, 1f))
    }
    mark()
    dialog.setContentView(LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(bar)
        addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        addView(palette)
    })
    dialog.show()
}

fun writeStrokes(doc: PDDocument, index: Int, strokes: List<List<PointF>>, colors: List<Int>, marker: Boolean) {
    val page = doc.getPage(index)
    val box = page.cropBox
    val turn = (page.rotation % 360 + 360) % 360
    fun map(p: PointF): Pair<Float, Float> {
        val (x, y) = when (turn) {
            90 -> p.y to p.x
            180 -> 1 - p.x to p.y
            270 -> 1 - p.y to 1 - p.x
            else -> p.x to 1 - p.y
        }
        return box.lowerLeftX + x * box.width to box.lowerLeftY + y * box.height
    }
    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { out ->
        if (marker) {
            val state = PDExtendedGraphicsState()
            state.setStrokingAlphaConstant(0.4f)
            out.setGraphicsStateParameters(state)
        }
        val shownWidth = if (turn % 180 == 0) box.width else box.height
        out.setLineWidth(shownWidth * if (marker) MARKER else PEN)
        out.setLineCapStyle(1)
        out.setLineJoinStyle(1)
        strokes.forEachIndexed { n, s ->
            val c = colors[n]
            out.setStrokingColor(Color.red(c), Color.green(c), Color.blue(c))
            val (x, y) = map(s.first())
            out.moveTo(x, y)
            s.forEach { val (a, b) = map(it); out.lineTo(a, b) }
            out.stroke()
        }
    }
}
