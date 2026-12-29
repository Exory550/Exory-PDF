package com.exory.pdf

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout

private fun Activity.sheet(view: View, buttons: List<Triple<Int, String, (Dialog) -> Unit>>) {
    val dialog = Dialog(this, android.R.style.Theme_Material_Light_NoActionBar)
    val bar = toolBar(buttons.map { (image, name, action) -> Triple(image, name, { action(dialog) }) })
    dialog.setContentView(LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(bar)
        addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
    })
    dialog.show()
}

private class SignPad(context: Context) : View(context) {
    val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 8f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.rgb(15, 30, 90)
    }

    override fun onDraw(canvas: Canvas) { canvas.drawPath(path, paint) }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { path.moveTo(e.x, e.y); path.lineTo(e.x, e.y) }
        else if (e.actionMasked == MotionEvent.ACTION_MOVE) path.lineTo(e.x, e.y)
        invalidate()
        return true
    }

    // Potong gambar pas di sekeliling coretan, latar transparan
    fun export(): Bitmap? {
        if (path.isEmpty) return null
        val bounds = RectF().also { path.computeBounds(it, true) }
        bounds.inset(-12f, -12f)
        val bitmap = Bitmap.createBitmap(bounds.width().toInt(), bounds.height().toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.translate(-bounds.left, -bounds.top)
        canvas.drawPath(path, paint)
        return bitmap
    }
}

fun Activity.signature(done: (Bitmap) -> Unit) {
    val pad = SignPad(this)
    sheet(pad, listOf(
        Triple(R.drawable.bar_close, barLabel("Batal", "Cancel")) { d: Dialog -> d.dismiss() },
        Triple(R.drawable.bar_undo, barLabel("Ulangi", "Clear")) { _: Dialog -> pad.path.reset(); pad.invalidate() },
        Triple(R.drawable.bar_check, barLabel("Simpan", "Save")) { d: Dialog -> pad.export()?.let { d.dismiss(); done(it) } }))
}

fun textImage(text: String): Bitmap {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 64f; color = Color.BLACK }
    val lines = text.lines()
    val width = lines.maxOf { paint.measureText(it) }.toInt() + 8
    val bitmap = Bitmap.createBitmap(width, lines.size * 76, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    lines.forEachIndexed { i, line -> canvas.drawText(line, 4f, i * 76 + 60f, paint) }
    return bitmap
}

private class PlaceView(context: Context, val page: Bitmap, val item: Bitmap, var size: Float) : View(context) {
    var point: PointF? = null
    private val area = RectF()
    private var zoom = 1f
    private var panX = 0f
    private var panY = 0f
    private var before: PointF? = null
    private val hold = HoldPan(this, { zoom > 1f }, { point = before; invalidate() },
        { dx, dy -> panX += dx; panY += dy; invalidate() })

    fun zoomBy(factor: Float) {
        val next = (zoom * factor).coerceIn(1f, 5f)
        panX *= next / zoom
        panY *= next / zoom
        zoom = next
        invalidate()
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
        val p = point ?: return
        val iw = area.width() * size
        val ih = iw * item.height / item.width
        val x = area.left + p.x * area.width()
        val y = area.top + p.y * area.height()
        canvas.drawBitmap(item, null, RectF(x - iw / 2, y - ih / 2, x + iw / 2, y + ih / 2), null)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) before = point
        if (hold.handle(e)) return true
        // Posisi baru dipasang saat jari diseret atau diangkat, bukan saat baru menyentuh
        if (e.actionMasked == MotionEvent.ACTION_DOWN) return true
        point = PointF(((e.x - area.left) / area.width()).coerceIn(0f, 1f),
            ((e.y - area.top) / area.height()).coerceIn(0f, 1f))
        invalidate()
        return true
    }
}

fun Activity.place(page: Bitmap, item: Bitmap, size: Float, done: (PointF, Float) -> Unit) {
    val view = PlaceView(this, page, item, size)
    fun resize(factor: Float) { view.size = (view.size * factor).coerceIn(0.05f, 0.95f); view.invalidate() }
    sheet(view, listOf(
        Triple(R.drawable.bar_close, barLabel("Batal", "Cancel")) { d: Dialog -> d.dismiss() },
        Triple(R.drawable.bar_zoomout, barLabel("Perkecil", "Zoom out")) { _: Dialog -> view.zoomBy(0.67f) },
        Triple(R.drawable.bar_zoomin, barLabel("Perbesar", "Zoom in")) { _: Dialog -> view.zoomBy(1.5f) },
        Triple(R.drawable.bar_minus, barLabel("Kecil", "Smaller")) { _: Dialog -> resize(0.85f) },
        Triple(R.drawable.bar_plus, barLabel("Besar", "Bigger")) { _: Dialog -> resize(1.18f) },
        Triple(R.drawable.bar_check, barLabel("Tempel", "Place")) { d: Dialog -> view.point?.let { d.dismiss(); done(it, view.size) } }))
}
