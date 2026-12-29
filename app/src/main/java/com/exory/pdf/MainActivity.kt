package com.exory.pdf

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.view.View
import android.view.ViewGroup
import android.widget.*
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import kotlin.concurrent.thread

private const val OPEN = 1
private const val MERGE = 2
private const val SAVE = 3
private const val EXPORT = 4
private const val SCAN = 5

class MainActivity : Activity() {
    private lateinit var list: ListView
    private lateinit var status: TextView
    private var renderer: PdfRenderer? = null
    private val work by lazy { File(cacheDir, "work.pdf") }
    private var name = "dokumen.pdf"
    private var zoom = 1f
    private var night = false
    private var turn = 0f
    private var busy = false
    private var writer: ((java.io.OutputStream) -> Unit)? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        PDFBoxResourceLoader.init(applicationContext)
        val bar = LinearLayout(this)
        fun button(label: String, needsDoc: Boolean = true, action: () -> Unit) {
            bar.addView(Button(this).apply {
                val icon = mapOf("Buka" to "📂", "Scan" to "📷", "Cari" to "🔍", "Ke halaman" to "🔢",
                    "Zoom +" to "➕", "Zoom -" to "➖", "Mode malam" to "🌙", "Putar tampilan" to "🔄",
                    "Tandai" to "📌", "Bookmark" to "🔖", "Pena" to "✏️", "Stabilo" to "🖍️",
                    "Tanda tangan" to "✍️", "Teks" to "🔤", "Putar halaman" to "↩️",
                    "Hapus halaman" to "🗑️", "Alat" to "🧰", "Gabung" to "🔗", "Simpan" to "💾")[label]
                text = "${icon ?: ""}\n$label"
                isAllCaps = false
                textSize = 12f
                setBackgroundResource(android.R.drawable.list_selector_background)
                setOnClickListener {
                    if (busy) toast("Tunggu proses selesai")
                    else if (needsDoc && renderer == null) toast("Buka PDF dulu")
                    else action()
                }
            })
        }
        button("Buka", false) { pick(OPEN, Intent.ACTION_OPEN_DOCUMENT) }
        button("Scan", false) { scan() }
        button("Cari") { ask("Cari teks") { search(it) } }
        button("Ke halaman") { ask("Nomor halaman") { s -> s.toIntOrNull()?.let { go(it - 1) } } }
        button("Zoom +") { setZoom(zoom * 1.25f) }
        button("Zoom -") { setZoom(zoom / 1.25f) }
        button("Mode malam") { night = !night; refresh() }
        button("Putar tampilan") { turn = (turn + 90) % 360; refresh() }
        button("Tandai") { mark() }
        button("Bookmark") { choose("Bookmark", marks()) }
        button("Pena") { annotate(false) }
        button("Stabilo") { annotate(true) }
        button("Tanda tangan") { sign() }
        button("Teks") { ask("Teks (satu baris)") { if (it.isNotEmpty()) put(textImage(it), null) } }
        button("Putar halaman") { val p = current(); edit { it.getPage(p).apply { rotation = (rotation + 90) % 360 } } }
        button("Hapus halaman") { delete() }
        button("Alat") { tools() }
        button("Gabung") { pick(MERGE, Intent.ACTION_OPEN_DOCUMENT) }
        button("Simpan") { pick(SAVE, Intent.ACTION_CREATE_DOCUMENT) }

        status = TextView(this).apply { text = "Tekan Buka untuk memilih PDF"; setPadding(24, 12, 24, 12) }
        list = ListView(this).apply { dividerHeight = 16 }
        // LinearLayout di tengah agar lebar ListView bisa melebihi layar saat zoom
        val holder = LinearLayout(this)
        holder.addView(list, resources.displayMetrics.widthPixels, -1)
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(HorizontalScrollView(context).apply { addView(bar) })
            addView(HorizontalScrollView(context).apply { addView(holder) }, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(status)
        })
        intent.data?.let { open(it) }
    }

    private fun pick(code: Int, action: String) {
        val i = Intent(action).addCategory(Intent.CATEGORY_OPENABLE).setType("application/pdf")
        if (code == SAVE) i.putExtra(Intent.EXTRA_TITLE, "edit-$name")
        startActivityForResult(i, code)
    }

    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        if (code == SCAN) {
            if (result == RESULT_OK) GmsDocumentScanningResult.fromActivityResultIntent(data)?.pdf?.uri
                ?.let { open(it, "scan-${System.currentTimeMillis()}.pdf") }
            return
        }
        val uri = data?.data ?: return
        if (result != RESULT_OK) return
        when (code) {
            OPEN -> open(uri)
            MERGE -> edit { doc ->
                val other = File(cacheDir, "merge.pdf")
                copy(uri, other)
                PDDocument.load(other).use { src -> src.pages.forEach { doc.importPage(it) } ; save(doc) }
            }
            EXPORT -> writer?.let { write ->
                background {
                    contentResolver.openOutputStream(uri, "wt")!!.use(write)
                    runOnUiThread { toast("Tersimpan") }
                }
            }
            SAVE -> try {
                contentResolver.openOutputStream(uri, "wt")!!.use { out -> work.inputStream().use { it.copyTo(out) } }
                toast("Tersimpan")
            } catch (e: Exception) { toast("Gagal menyimpan: ${e.message}") }
        }
    }

    private fun copy(uri: Uri, to: File) =
        contentResolver.openInputStream(uri)!!.use { input -> to.outputStream().use { input.copyTo(it) } }

    private fun open(uri: Uri, title: String? = null) {
        try {
            close()
            copy(uri, work)
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) name = it.getString(0)
            }
            title?.let { name = it }
            show(0)
        } catch (e: Exception) {
            toast("Tidak bisa membuka (rusak atau berpassword)")
        }
    }

    private fun close() { list.adapter = null; renderer?.close(); renderer = null }

    private fun show(page: Int) {
        renderer = PdfRenderer(ParcelFileDescriptor.open(work, ParcelFileDescriptor.MODE_READ_ONLY))
        list.adapter = Pages()
        go(page)
        status.text = "$name - ${renderer!!.pageCount} halaman"
    }

    private inner class Pages : BaseAdapter() {
        override fun getCount() = renderer?.pageCount ?: 0
        override fun getItem(i: Int) = i
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, old: View?, parent: ViewGroup): View {
            val view = old as? ImageView ?: ImageView(this@MainActivity).apply { adjustViewBounds = true }
            val width = list.layoutParams.width.coerceAtMost(2400)
            var bitmap = renderer!!.openPage(i).use { p ->
                Bitmap.createBitmap(width, width * p.height / p.width, Bitmap.Config.ARGB_8888).also {
                    it.eraseColor(Color.WHITE)
                    p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
            if (turn != 0f) bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(turn) }, true)
            view.setImageBitmap(bitmap)
            view.colorFilter = if (night) ColorMatrixColorFilter(floatArrayOf(
                -1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f)) else null
            return view
        }
    }

    private fun current() = list.firstVisiblePosition
    private fun go(page: Int) { list.setSelection(page.coerceIn(0, (renderer!!.pageCount - 1))) }
    private fun refresh() { (list.adapter as BaseAdapter).notifyDataSetChanged() }
    private fun setZoom(z: Float) {
        zoom = z.coerceIn(1f, 3f)
        list.layoutParams = list.layoutParams.apply { width = (resources.displayMetrics.widthPixels * zoom).toInt() }
        refresh()
    }

    private fun prefs() = getSharedPreferences("bookmark", MODE_PRIVATE)
    private fun marks() = prefs().getStringSet(name, emptySet())!!.map { it.toInt() }.sorted()
    private fun mark() {
        val page = current()
        prefs().edit().putStringSet(name, (marks() + page).map { it.toString() }.toSet()).apply()
        toast("Halaman ${page + 1} ditandai")
    }

    private fun choose(title: String, pages: List<Int>) {
        if (pages.isEmpty()) return toast("$title: tidak ada")
        AlertDialog.Builder(this).setTitle(title)
            .setItems(pages.map { "Halaman ${it + 1}" }.toTypedArray()) { _, i -> go(pages[i]) }.show()
    }

    private fun ask(title: String, done: (String) -> Unit) {
        val input = EditText(this)
        AlertDialog.Builder(this).setTitle(title).setView(input)
            .setPositiveButton("OK") { _, _ -> done(input.text.toString().trim()) }.show()
    }

    private fun background(job: () -> Unit) {
        busy = true
        status.text = "Memproses..."
        thread {
            try { job() } catch (e: Exception) { runOnUiThread { toast("Gagal: ${e.message}") } }
            runOnUiThread { busy = false; status.text = name }
        }
    }

    private fun search(query: String) {
        if (query.isEmpty()) return
        background {
            val hits = PDDocument.load(work).use { doc ->
                val stripper = PDFTextStripper()
                (0 until doc.numberOfPages).filter {
                    stripper.startPage = it + 1
                    stripper.endPage = it + 1
                    stripper.getText(doc).contains(query, ignoreCase = true)
                }
            }
            runOnUiThread { choose("Hasil pencarian", hits) }
        }
    }

    private fun save(doc: PDDocument) = doc.save(File(cacheDir, "out.pdf"))

    // Edit dijalankan di salinan; file asli baru berubah jika pengguna menekan Simpan
    private fun edit(change: (PDDocument) -> Unit) {
        val page = current()
        val out = File(cacheDir, "out.pdf")
        out.delete()
        background {
            PDDocument.load(work).use { doc ->
                change(doc)
                if (!out.exists()) save(doc)
            }
            runOnUiThread { close(); out.renameTo(work); show(page) }
        }
    }

    private fun annotate(marker: Boolean) {
        val index = current()
        val bitmap = renderer!!.openPage(index).use { p ->
            val width = 1440
            Bitmap.createBitmap(width, width * p.height / p.width, Bitmap.Config.ARGB_8888).also {
                it.eraseColor(Color.WHITE)
                p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
        }
        drawOn(bitmap, marker) { strokes -> edit { writeStrokes(it, index, strokes, marker) } }
    }

    private fun tools() {
        val items = arrayOf("Watermark", "Nomor halaman", "Ambil rentang halaman",
            "Halaman ini ke PNG", "Teks ke TXT", "OCR halaman ini", "OCR semua halaman")
        AlertDialog.Builder(this).setTitle("Alat").setItems(items) { _, i ->
            when (i) {
                0 -> ask("Teks watermark") { t -> if (t.isNotEmpty()) edit { watermark(it, t) } }
                1 -> edit { numberPages(it) }
                2 -> ask("Rentang, contoh 2-5") { extract(it) }
                3 -> exportImage()
                5 -> current().let { ocr(it..it) }
                6 -> ocr(null)
                4 -> export("txt", "text/plain") { out ->
                    PDDocument.load(work).use { out.write(PDFTextStripper().getText(it).toByteArray()) }
                }
            }
        }.show()
    }

    private fun scan() {
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        GmsDocumentScanning.getClient(options).getStartScanIntent(this)
            .addOnSuccessListener { startIntentSenderForResult(it, SCAN, null, 0, 0, 0) }
            .addOnFailureListener { toast("Scan tidak tersedia: ${it.message}") }
    }

    private fun ocr(pages: IntRange?) = background {
        val text = readText(work, pages)
        runOnUiThread { showText(text) }
    }

    private fun showText(text: String) {
        if (text.isBlank()) return toast("Tidak ada teks terbaca")
        val view = TextView(this).apply { this.text = text; setTextIsSelectable(true); setPadding(40, 24, 40, 24) }
        AlertDialog.Builder(this).setTitle("Hasil OCR")
            .setView(ScrollView(this).apply { addView(view) })
            .setPositiveButton("Simpan TXT") { _, _ -> export("txt", "text/plain") { it.write(text.toByteArray()) } }
            .setNegativeButton("Tutup", null).show()
    }

    private fun export(suffix: String, mime: String, write: (java.io.OutputStream) -> Unit) {
        writer = write
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType(mime).putExtra(Intent.EXTRA_TITLE, "${name.substringBeforeLast('.')}.$suffix")
        startActivityForResult(intent, EXPORT)
    }

    private fun extract(range: String) {
        val parts = range.split("-").mapNotNull { it.trim().toIntOrNull() }
        if (parts.size != 2 || parts[0] < 1 || parts[1] > renderer!!.pageCount || parts[0] > parts[1])
            return toast("Rentang tidak valid")
        export("hal-${parts[0]}-${parts[1]}.pdf", "application/pdf") { out ->
            PDDocument.load(work).use { source ->
                PDDocument().use { target ->
                    for (i in parts[0]..parts[1]) target.importPage(source.getPage(i - 1))
                    target.save(out)
                }
            }
        }
    }

    private fun exportImage() {
        val index = current()
        val bitmap = renderer!!.openPage(index).use { p ->
            Bitmap.createBitmap(2000, 2000 * p.height / p.width, Bitmap.Config.ARGB_8888).also {
                it.eraseColor(Color.WHITE)
                p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
        }
        export("hal-${index + 1}.png", "image/png") { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun sign() {
        val file = File(filesDir, "ttd.png")
        fun create() = signature { bitmap ->
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            put(bitmap, 0.3f)
        }
        if (!file.exists()) return create()
        AlertDialog.Builder(this).setTitle("Tanda tangan")
            .setItems(arrayOf("Tempel yang tersimpan", "Buat baru", "Hapus yang tersimpan")) { _, i ->
                when (i) {
                    0 -> BitmapFactory.decodeFile(file.path)?.let { put(it, 0.3f) }
                    1 -> create()
                    else -> file.delete()
                }
            }.show()
    }

    private fun put(item: Bitmap, size: Float?) {
        val index = current()
        val page = renderer!!.openPage(index).use { p ->
            Bitmap.createBitmap(1440, 1440 * p.height / p.width, Bitmap.Config.ARGB_8888).also {
                it.eraseColor(Color.WHITE)
                p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
        }
        val start = size ?: (item.width / 64f * 0.025f).coerceIn(0.05f, 0.9f)
        place(page, item, start) { point, chosen -> edit { addImage(it, index, item, point, chosen) } }
    }

    private fun delete() {
        if (renderer!!.pageCount < 2) return toast("Hanya ada satu halaman")
        val page = current()
        AlertDialog.Builder(this).setTitle("Hapus halaman ${page + 1}?")
            .setPositiveButton("Hapus") { _, _ -> edit { it.removePage(page) } }
            .setNegativeButton("Batal", null).show()
    }

    private fun toast(text: String) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show() }

    override fun onDestroy() { renderer?.close(); super.onDestroy() }
}
