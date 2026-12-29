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
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = if (marker) Color.argb(100, 255, 220, 0) else Color.rgb(200, 30, 30)
    }

    override fun onDraw(canvas: Canvas) {
        val scale = minOf(width.toFloat() / page.width, height.toFloat() / page.height)
        val w = page.width * scale
        val h = page.height * scale
        area.set((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2)
        canvas.drawBitmap(page, null, area, null)
        paint.strokeWidth = area.width() * if (marker) MARKER else PEN
        for (s in strokes) {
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
        val point = PointF(
            ((e.x - area.left) / area.width()).coerceIn(0f, 1f),
            ((e.y - area.top) / area.height()).coerceIn(0f, 1f))
        if (e.actionMasked == MotionEvent.ACTION_DOWN) strokes.add(mutableListOf(point))
        else if (e.actionMasked == MotionEvent.ACTION_MOVE) strokes.lastOrNull()?.add(point)
        invalidate()
        return true
    }
}

fun Activity.drawOn(page: Bitmap, marker: Boolean, done: (List<List<PointF>>) -> Unit) {
    val dialog = Dialog(this, android.R.style.Theme_Material_Light_NoActionBar)
    val view = DrawView(this, page, marker)
    val bar = LinearLayout(this)
    fun button(label: String, action: () -> Unit) {
        bar.addView(Button(this).apply { text = label; setOnClickListener { action() } },
            LinearLayout.LayoutParams(0, -2, 1f))
    }
    button("Batal") { dialog.dismiss() }
    button("Urungkan") { view.strokes.removeLastOrNull(); view.invalidate() }
    button("Terapkan") { dialog.dismiss(); if (view.strokes.isNotEmpty()) done(view.strokes) }
    dialog.setContentView(LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(bar)
        addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
    })
    dialog.show()
}

fun writeStrokes(doc: PDDocument, index: Int, strokes: List<List<PointF>>, marker: Boolean) {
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
            out.setStrokingColor(255, 220, 0)
        } else out.setStrokingColor(200, 30, 30)
        val shownWidth = if (turn % 180 == 0) box.width else box.height
        out.setLineWidth(shownWidth * if (marker) MARKER else PEN)
        out.setLineCapStyle(1)
        out.setLineJoinStyle(1)
        for (s in strokes) {
            val (x, y) = map(s.first())
            out.moveTo(x, y)
            s.forEach { val (a, b) = map(it); out.lineTo(a, b) }
            out.stroke()
        }
    }
}
