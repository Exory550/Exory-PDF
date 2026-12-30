package com.exory.pdf

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import kotlin.math.hypot

private val NAVY = Color.rgb(15, 30, 90)

private class SignPad(context: Context) : View(context) {
    var strokes = listOf<Stroke>()
        private set
    var thickness = 1f
    fun restyle(value: Float) {
        strokes.lastOrNull()?.let { strokes = strokes.dropLast(1) + scaled(it, value / thickness) }
        thickness = value
        invalidate()
    }
    private val history = mutableListOf<List<Stroke>>()
    private val current = mutableListOf<Dot>()
    private val nib = Nib(resources.displayMetrics.density)
    private val guide = Paint().apply {
        style = Paint.Style.STROKE; strokeWidth = 3f; color = Color.GRAY
        pathEffect = DashPathEffect(floatArrayOf(18f, 14f), 0f)
    }

    fun undo() { history.removeLastOrNull()?.let { strokes = it }; invalidate() }
    fun clear() { if (strokes.isNotEmpty()) { history.add(strokes); strokes = emptyList(); invalidate() } }

    // x dan y sama-sama dibagi lebar agar bentuknya tidak gepeng
    private fun paintAll(canvas: Canvas, scale: Float, left: Float, top: Float) {
        for (s in strokes) drawStroke(canvas, s, left, top, scale, scale, false)
        if (current.isNotEmpty()) drawStroke(canvas, Stroke(NAVY, current), left, top, scale, scale, false)
    }

    override fun onDraw(canvas: Canvas) {
        val y = height * 0.65f
        canvas.drawLine(width * 0.08f, y, width * 0.92f, y, guide)
        paintAll(canvas, width.toFloat(), 0f, 0f)
    }

    private fun add(x: Float, y: Float, t: Long, stylus: Boolean, pressure: Float) {
        current.add(Dot(x / width, y / width, 0.011f * thickness * nib.next(x, y, t, stylus, pressure)))
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val stylus = e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { current.clear(); nib.start(e.x, e.y, e.eventTime); add(e.x, e.y, e.eventTime, stylus, e.pressure) }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.historySize)
                    add(e.getHistoricalX(i), e.getHistoricalY(i), e.getHistoricalEventTime(i), stylus, e.getHistoricalPressure(i))
                add(e.x, e.y, e.eventTime, stylus, e.pressure)
            }
            MotionEvent.ACTION_UP -> { history.add(strokes); strokes = strokes + Stroke(NAVY, densify(current)); current.clear() }
            MotionEvent.ACTION_CANCEL -> current.clear()
        }
        invalidate()
        return true
    }

    // Potong gambar pas di sekeliling coretan, latar transparan
    fun export(): Bitmap? {
        val dots = strokes.flatMap { it.dots }
        if (dots.isEmpty()) return null
        val w = width.toFloat()
        val left = dots.minOf { it.x } * w - 20
        val top = dots.minOf { it.y } * w - 20
        val bitmap = Bitmap.createBitmap((dots.maxOf { it.x } * w + 20 - left).toInt(),
            (dots.maxOf { it.y } * w + 20 - top).toInt(), Bitmap.Config.ARGB_8888)
        paintAll(Canvas(bitmap), w, -left, -top)
        return bitmap
    }
}

private fun Activity.sheet(dialog: Dialog, top: View, body: View, vararg bottom: View) {
    dialog.setContentView(LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(Color.WHITE)
        addView(top)
        addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        bottom.forEach { addView(it) }
    })
    dialog.show()
}

fun Activity.signature(done: (Bitmap) -> Unit) {
    val dialog = Dialog(this, android.R.style.Theme_Material_Light_NoActionBar)
    val pad = SignPad(this)
    val bar = toolBar(listOf(
        Triple(R.drawable.bar_close, barLabel("Batal", "Cancel")) { dialog.dismiss() },
        Triple(R.drawable.bar_undo, barLabel("Urungkan", "Undo")) { pad.undo() },
        Triple(R.drawable.bar_erase, barLabel("Hapus semua", "Clear all")) { pad.clear() },
        Triple(R.drawable.bar_check, barLabel("Simpan", "Save")) { pad.export()?.let { dialog.dismiss(); done(it) } }))
    sheet(dialog, bar, pad, thicknessBar(this, 17) { pad.restyle(it) })
}

// Menyimpan teks asal agar bisa digambar ulang (Bold / Regular)
private val textSources = java.util.WeakHashMap<Bitmap, String>()

fun textImage(text: String, bold: Boolean = false): Bitmap {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 64f; color = Color.BLACK
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }
    val lines = text.lines()
    val width = lines.maxOf { paint.measureText(it) }.toInt() + 8
    val bitmap = Bitmap.createBitmap(width, lines.size * 76, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    lines.forEachIndexed { i, line -> canvas.drawText(line, 4f, i * 76 + 60f, paint) }
    textSources[bitmap] = text
    return bitmap
}

private const val PAD = 8

// radius positif menebalkan garis, negatif menipiskan
private fun weighted(source: Bitmap, radius: Int): Bitmap {
    val out = Bitmap.createBitmap(source.width + PAD * 2, source.height + PAD * 2, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    val at = PAD.toFloat()
    canvas.drawBitmap(source, at, at, paint)
    if (radius < 0) paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    val r = kotlin.math.abs(radius).toFloat()
    if (r > 0f) for (k in 0 until 8) {
        val angle = k * Math.PI / 4
        canvas.drawBitmap(source, at + r * Math.cos(angle).toFloat(), at + r * Math.sin(angle).toFloat(), paint)
    }
    return out
}

private class PlaceView(context: Context, page: Bitmap, var item: Bitmap, var size: Float) : ZoomView(context, page) {
    var point: PointF? = null
    private var before: PointF? = null
    private var offsetX = 0f
    private var offsetY = 0f

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val p = point ?: return
        val iw = area.width() * size
        val ih = iw * item.height / item.width
        val x = area.left + p.x * area.width()
        val y = area.top + p.y * area.height()
        canvas.drawBitmap(item, null, RectF(x - iw / 2, y - ih / 2, x + iw / 2, y + ih / 2), null)
    }

    // Satu jari memindahkan objek, dua jari menggeser dan memperbesar halaman
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (twoFingers(e) { point = before; invalidate() }) return true
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            before = point
            offsetX = 0f
            offsetY = 0f
            point?.let {
                val dx = area.left + it.x * area.width() - e.x
                val dy = area.top + it.y * area.height() - e.y
                val half = area.width() * size / 2
                // Memegang objek: jangan sampai melompat ke ujung jari
                if (kotlin.math.abs(dx) < half && kotlin.math.abs(dy) < half * item.height / item.width + 40) {
                    offsetX = dx
                    offsetY = dy
                }
            }
        }
        if (e.actionMasked != MotionEvent.ACTION_CANCEL) {
            point = PointF(((e.x + offsetX - area.left) / area.width()).coerceIn(0f, 1f),
                ((e.y + offsetY - area.top) / area.height()).coerceIn(0f, 1f))
            invalidate()
        }
        return true
    }
}

// Pratinjau watermark di halaman pertama sebelum diterapkan
fun Activity.watermarkPreview(text: String, done: (Float, Float) -> Unit) {
    val file = java.io.File(noBackupFilesDir, "work.pdf")
    val page = android.graphics.pdf.PdfRenderer(android.os.ParcelFileDescriptor.open(file,
        android.os.ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
        pdf.openPage(0).use { p ->
            Bitmap.createBitmap(1080, 1080 * p.height / p.width, Bitmap.Config.ARGB_8888).also {
                it.eraseColor(Color.WHITE)
                p.render(it, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
        }
    }
    var scale = 1f
    var shade = 0.25f
    val view = object : View(this) {
        override fun onDraw(canvas: Canvas) {
            val k = minOf(width.toFloat() / page.width, height.toFloat() / page.height)
            val w = page.width * k
            val h = page.height * k
            canvas.translate((width - w) / 2, (height - h) / 2)
            canvas.drawBitmap(page, null, RectF(0f, 0f, w, h), null)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER
                color = Color.argb((shade * 255).toInt(), 128, 128, 128); textSize = 1f
            }
            // Rumus ukuran sama dengan yang dipakai saat menulis ke PDF
            paint.textSize = 100f
            val unit = paint.measureText(text) / 100f
            paint.textSize = minOf(kotlin.math.hypot(w, h) * 0.7f / unit, w / 5) * scale
            canvas.rotate(-Math.toDegrees(kotlin.math.atan2(h, w).toDouble()).toFloat(), w / 2, h / 2)
            canvas.drawText(text, w / 2, h / 2, paint)
        }
    }
    val dialog = Dialog(this, android.R.style.Theme_Material_Light_NoActionBar)
    val top = toolBar(listOf(
        Triple(R.drawable.bar_close, barLabel("Batal", "Cancel")) { dialog.dismiss() },
        Triple(R.drawable.bar_check, barLabel("Simpan", "Save")) { dialog.dismiss(); done(scale, shade) }))
    fun name(value: String) = android.widget.TextView(this).apply {
        this.text = value; setTextColor(Color.rgb(27, 36, 65)); setPadding(48, 8, 0, 0) }
    sheet(dialog, top, view,
        name(barLabel("Ukuran", "Size")),
        stepRow(this, 100, 33) { scale = 0.5f + it / 100f * 1.5f; view.invalidate() },
        name(barLabel("Kepekatan", "Darkness")),
        stepRow(this, 100, 20) { shade = 0.1f + it / 100f * 0.75f; view.invalidate() })
}

// Tombol tambahan di dialog kata sandi: beralih antara PIN angka dan huruf
fun pinButton(dialog: android.app.AlertDialog, input: android.widget.EditText) {
    val button = dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL)
    var pin = false
    button.setOnClickListener {
        pin = !pin
        input.text.clear()
        input.inputType = if (pin) android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        button.text = if (pin) barLabel("Pakai huruf", "Use letters") else barLabel("PIN angka", "Number PIN")
    }
}

fun Activity.place(page: Bitmap, item: Bitmap, size: Float, done: (PointF, Float, Bitmap) -> Unit) {
    val dialog = Dialog(this, android.R.style.Theme_Material_Light_NoActionBar)
    val text = textSources[item]
    var base = item
    var radius = 0
    val view = PlaceView(this, page, weighted(base, 0), size)
    fun redraw() { view.item = weighted(base, radius); view.invalidate() }
    val top = toolBar(listOf(
        Triple(R.drawable.bar_close, barLabel("Batal", "Cancel")) { dialog.dismiss() },
        Triple(R.drawable.bar_zoomout, barLabel("Perkecil", "Zoom out")) { view.zoomBy(0.67f) },
        Triple(R.drawable.bar_zoomin, barLabel("Perbesar", "Zoom in")) { view.zoomBy(1.5f) },
        Triple(R.drawable.bar_fit, barLabel("Pas layar", "Fit")) { view.fit() },
        Triple(R.drawable.bar_check, barLabel("Simpan", "Save")) {
            view.point?.let { dialog.dismiss(); done(it, view.size, view.item) } }))
    // Skala kuadrat: lebih teliti untuk ukuran kecil
    val start = (Math.sqrt(((size - 0.03f) / 0.92f).coerceIn(0f, 1f).toDouble()) * 200).toInt()
    val controls = mutableListOf<View>(
        stepRow(this, 200, start) {
            val t = it / 200f
            view.size = 0.03f + t * t * 0.92f
            view.invalidate()
        },
        stepRow(this, 8, 2) { radius = it - 2; redraw() })
    if (text != null) controls.add(android.widget.CheckBox(this).apply {
        this.text = "Bold"
        setTextColor(Color.rgb(27, 36, 65))
        setPadding(16, 16, 32, 16)
        setOnCheckedChangeListener { _, bold ->
            val old = base.width + PAD * 2
            base = textImage(text, bold)
            // Tinggi huruf tetap sama walau teks tebal lebih lebar
            view.size = view.size * (base.width + PAD * 2) / old
            redraw()
        }
    })
    sheet(dialog, top, view, *controls.toTypedArray())
}
