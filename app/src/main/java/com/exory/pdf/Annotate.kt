package com.exory.pdf

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.*
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import kotlin.math.hypot

private class DrawView(context: Context, page: Bitmap, val marker: Boolean) : ZoomView(context, page) {
    var strokes = listOf<Stroke>()
    var ink = if (marker) Color.rgb(255, 220, 0) else Color.rgb(200, 30, 30)
    var thickness = 1f
    var erasing = false
    fun restyle(value: Float) {
        strokes.lastOrNull()?.let { strokes = strokes.dropLast(1) + scaled(it, value / thickness) }
        thickness = value
        invalidate()
    }
    private val history = mutableListOf<List<Stroke>>()
    private var before = listOf<Stroke>()
    private val current = mutableListOf<Dot>()
    private val nib = Nib(resources.displayMetrics.density)
    private val hold = HoldPan(this, { zoom > 1f }, { cancel() }, { dx, dy -> pan(dx, dy) })

    private fun cancel() { strokes = before; current.clear(); invalidate() }
    fun undo() { history.removeLastOrNull()?.let { strokes = it }; invalidate() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for (s in strokes) drawStroke(canvas, s, area.left, area.top, area.width(), area.height(), marker)
        if (current.isNotEmpty()) drawStroke(canvas, Stroke(ink, current), area.left, area.top, area.width(), area.height(), marker)
    }

    private fun add(x: Float, y: Float, t: Long, stylus: Boolean, pressure: Float) {
        val factor = nib.next(x, y, t, stylus, pressure)
        val width = thickness * if (marker) 0.03f else 0.005f * factor
        current.add(Dot(((x - area.left) / area.width()).coerceIn(0f, 1f),
            ((y - area.top) / area.height()).coerceIn(0f, 1f), width))
    }

    private fun erase(x: Float, y: Float) {
        val radius = 18 * resources.displayMetrics.density
        strokes = strokes.flatMap { s ->
            val runs = mutableListOf(mutableListOf<Dot>())
            for (d in s.dots) {
                val gap = hypot(area.left + d.x * area.width() - x, area.top + d.y * area.height() - y)
                if (gap < radius) runs.add(mutableListOf()) else runs.last().add(d)
            }
            if (runs.size == 1) listOf(s) else runs.filter { it.size > 1 }.map { Stroke(s.color, it) }
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (twoFingers(e) { cancel() }) return true
        if (hold.handle(e)) return true
        val stylus = e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                before = strokes; current.clear(); nib.start(e.x, e.y, e.eventTime)
                if (erasing) erase(e.x, e.y) else add(e.x, e.y, e.eventTime, stylus, e.pressure)
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.historySize)
                    if (erasing) erase(e.getHistoricalX(i), e.getHistoricalY(i))
                    else add(e.getHistoricalX(i), e.getHistoricalY(i), e.getHistoricalEventTime(i), stylus, e.getHistoricalPressure(i))
                if (erasing) erase(e.x, e.y) else add(e.x, e.y, e.eventTime, stylus, e.pressure)
            }
            MotionEvent.ACTION_UP -> {
                if (current.isNotEmpty()) strokes = strokes + Stroke(ink, densify(current))
                current.clear()
                if (strokes != before) history.add(before)
            }
            MotionEvent.ACTION_CANCEL -> cancel()
        }
        invalidate()
        return true
    }
}

fun Activity.drawOn(page: Bitmap, marker: Boolean, done: (List<Stroke>, List<Int>) -> Unit) {
    val dialog = Dialog(this, android.R.style.Theme_Material_Light_NoActionBar)
    val view = DrawView(this, page, marker)
    val colors = if (marker) listOf(Color.rgb(255, 220, 0), Color.rgb(60, 220, 90),
        Color.rgb(60, 170, 255), Color.rgb(190, 110, 255), Color.rgb(255, 140, 0))
    else listOf(Color.rgb(200, 30, 30), Color.BLACK, Color.rgb(20, 70, 200),
        Color.rgb(20, 140, 60), Color.rgb(130, 40, 170))
    val dp = resources.displayMetrics.density
    val dots = colors.map { View(this) }
    val eraser = android.widget.ImageButton(this)
    fun mark() {
        dots.forEachIndexed { i, dot ->
            val selected = !view.erasing && view.ink == colors[i]
            dot.background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(colors[i])
                if (selected) setStroke((5 * dp).toInt(), Color.rgb(27, 36, 65))
            }
            dot.scaleX = if (selected) 1f else 0.75f
            dot.scaleY = dot.scaleX
        }
        eraser.setBackgroundColor(if (view.erasing) Color.rgb(178, 223, 219) else Color.TRANSPARENT)
    }
    val palette = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    val size = (40 * dp).toInt()
    dots.forEachIndexed { i, dot ->
        dot.setOnClickListener { view.ink = colors[i]; view.erasing = false; mark() }
        palette.addView(LinearLayout(this).apply { gravity = Gravity.CENTER; addView(dot, size, size) },
            LinearLayout.LayoutParams(0, -2, 1f))
    }
    eraser.setImageDrawable(getDrawable(R.drawable.bar_erase)!!.mutate().apply { setTint(Color.rgb(27, 36, 65)) })
    eraser.contentDescription = barLabel("Penghapus", "Eraser")
    eraser.setOnClickListener { view.erasing = !view.erasing; mark() }
    palette.addView(eraser, (52 * dp).toInt(), (52 * dp).toInt())
    mark()
    val bar = toolBar(listOf(
        Triple(R.drawable.bar_close, barLabel("Batal", "Cancel")) { dialog.dismiss() },
        Triple(R.drawable.bar_undo, barLabel("Urungkan", "Undo")) { view.undo() },
        Triple(R.drawable.bar_fit, barLabel("Pas layar", "Fit")) { view.fit() },
        Triple(R.drawable.bar_check, barLabel("Simpan", "Save")) {
            dialog.dismiss(); if (view.strokes.isNotEmpty()) done(view.strokes, view.strokes.map { it.color }) }))
    dialog.setContentView(LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(bar)
        addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        setBackgroundColor(Color.WHITE)
        addView(thicknessBar(context, 17) { view.restyle(it) })
        addView(palette)
    })
    dialog.show()
}

fun writeStrokes(doc: PDDocument, index: Int, strokes: List<Stroke>, colors: List<Int>, marker: Boolean) {
    val page = doc.getPage(index)
    val box = page.cropBox
    val turn = (page.rotation % 360 + 360) % 360
    fun map(px: Float, py: Float): Pair<Float, Float> {
        val (x, y) = when (turn) {
            90 -> py to px
            180 -> 1 - px to py
            270 -> 1 - py to 1 - px
            else -> px to 1 - py
        }
        return box.lowerLeftX + x * box.width to box.lowerLeftY + y * box.height
    }
    val shown = if (turn % 180 == 0) box.width else box.height
    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { out ->
        if (marker) out.setGraphicsStateParameters(PDExtendedGraphicsState().apply { setStrokingAlphaConstant(0.4f) })
        out.setLineCapStyle(1)
        out.setLineJoinStyle(1)
        strokes.forEachIndexed { n, s ->
            val c = colors[n]
            out.setStrokingColor(Color.red(c), Color.green(c), Color.blue(c))
            val d = s.dots
            val (sx, sy) = map(d[0].x, d[0].y)
            out.setLineWidth(d[0].w * shown)
            out.moveTo(sx, sy)
            if (d.size == 1) out.lineTo(sx, sy)
            for (i in 0 until d.lastIndex) {
                if (!marker) { val (x, y) = map(d[i].x, d[i].y); out.setLineWidth(d[i].w * shown); out.moveTo(x, y) }
                val k = controls(d, i)
                val a = map(k[0], k[1]); val b = map(k[2], k[3]); val z = map(k[4], k[5])
                out.curveTo(a.first, a.second, b.first, b.second, z.first, z.second)
                if (!marker) out.stroke()
            }
            if (marker || d.size == 1) out.stroke()
        }
    }
}
