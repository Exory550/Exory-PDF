package com.exory.pdf

import android.app.Activity
import android.app.AlertDialog
import android.os.CancellationSignal
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import java.io.FileOutputStream
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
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
    companion object { val saver: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newSingleThreadExecutor() }
    private lateinit var list: ListView
    private lateinit var status: TextView
    private var renderer: PdfRenderer? = null
    private val work by lazy { File(noBackupFilesDir, "work.pdf") }
    private var name = "dokumen.pdf"
    private var zoom = 1f
    private lateinit var pages: ZoomLayout
    private var sharp = 1.5f
    private var night = false
    private var turn = 0f
    private var busy = false
    private var secret: String? = null
    private val actions = mutableMapOf<String, () -> Unit>()
    private var writer: ((java.io.OutputStream) -> Unit)? = null

    override fun onCreate(state: Bundle?) {
        val dark = applyTheme()
        super.onCreate(state)
        val settings = getSharedPreferences("atur", MODE_PRIVATE)
        night = settings.getBoolean("malam", false)
        if (settings.getBoolean("nyala", false)) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        PDFBoxResourceLoader.init(applicationContext)
        val bar = LinearLayout(this)
        fun button(label: String, needsDoc: Boolean = true, action: () -> Unit) {
            actions[label] = {
                if (busy) toast(tr("Tunggu proses selesai"))
                else if (needsDoc && renderer == null) toast(tr("Buka PDF dulu"))
                else action()
            }
        }
        button("Buka", false) { pick(OPEN, Intent.ACTION_OPEN_DOCUMENT) }
        button("Scan", false) { scan() }
        button("Cari") { ask(tr("Cari teks")) { search(it) } }
        button("Ke halaman") { ask(tr("Nomor halaman")) { s -> s.toIntOrNull()?.let { go(it - 1) } } }
        button("Zoom +") { setZoom(zoom * 1.25f) }
        button("Zoom -") { setZoom(zoom / 1.25f) }
        button("Mode malam") {
            night = !night
            getSharedPreferences("atur", MODE_PRIVATE).edit().putBoolean("malam", night).apply()
            refresh()
        }
        button("Putar tampilan") { turn = (turn + 90) % 360; refresh() }
        button("Tandai") { mark() }
        button("Bookmark") { bookmarks() }
        button("Pena") { annotate(false) }
        button("Stabilo") { annotate(true) }
        button("Tanda tangan") { sign() }
        button("Teks") { ask(tr("Teks (satu baris)")) { if (it.isNotEmpty()) put(textImage(it), null) } }
        button("Putar halaman") { val p = current(); edit { it.getPage(p).apply { rotation = (rotation + 90) % 360 } } }
        button("Hapus halaman") { delete() }
        button("Gabung") { pick(MERGE, Intent.ACTION_OPEN_DOCUMENT) }
        button("Simpan") { pick(SAVE, Intent.ACTION_CREATE_DOCUMENT) }

        for ((icon, title, action) in listOf<Triple<String, String, () -> Unit>>(
            Triple("📑", "Garis besar", { actions["Garis besar"]!!() }),
            Triple("📝", "Anotasi", { panel("Anotasi", listOf("Pena", "Stabilo", "Teks", "Tandai", "Mode malam")) }),
            Triple("✍️", "Tanda tangani", { actions["Tanda tangan"]!!() }),
            Triple("⋮", "Lebih lanjut", { panel("Lebih lanjut", listOf("#Halaman", "Halaman", "Ekstraksi Halaman", "Susun Ulang",
                "#Edit", "Konversi", "Tanda Air", "Kompres File",
                "#Keamanan & lainnya", "Kata Sandi", "Cetak", "Sematkan")) })))
            bar.addView(tile(icon, title, action), LinearLayout.LayoutParams(0, -2, 1f))
        button("Garis besar") { outline() }
        button("Halaman") { panel("Halaman", listOf("Ke halaman", "Bookmark", "Putar halaman",
            "Hapus halaman", "Gabung", "Nomor halaman", "Putar tampilan")) }
        button("Ekstraksi Halaman") { ask(tr("Rentang, contoh 2-5")) { extract(it) } }
        button("Susun Ulang") { ask(tr("Pindahkan halaman, contoh 3-1")) { move(it) } }
        button("Konversi") { panel("Konversi", listOf("Simpan PDF", "Ke PNG", "Ke TXT", "OCR halaman", "OCR semua")) }
        button("Simpan PDF") { pick(SAVE, Intent.ACTION_CREATE_DOCUMENT) }
        button("Ke PNG") { exportImage() }
        button("Ke TXT") { export("txt", "text/plain") { out ->
            PDDocument.load(work).use { out.write(PDFTextStripper().getText(it).toByteArray()) } } }
        button("OCR halaman") { current().let { ocr(it..it) } }
        button("OCR semua") { ocr(null) }
        button("Nomor halaman") { edit { numberPages(it) } }
        button("Tanda Air") { ask(tr("Teks watermark")) { t -> if (t.isNotEmpty()) watermarkPreview(t) { scale, alpha -> edit { watermark(it, t, scale, alpha) } } } }
        button("Kompres File") {
            AlertDialog.Builder(this).setTitle(tr("Kompres File"))
                .setMessage(tr("Halaman diubah menjadi gambar. Teks tidak bisa dicari atau disalin lagi, dan ukuran belum tentu lebih kecil."))
                .setPositiveButton(tr("Lanjutkan")) { _, _ -> compress() }.setNegativeButton(tr("Batal"), null).show()
        }
        button("Kata Sandi") { lock() }
        button("Cetak") { print() }
        button("Sematkan") {
            val pins = getSharedPreferences("bintang", MODE_PRIVATE)
            val pinned = !pins.getBoolean(name, false)
            pins.edit().putBoolean(name, pinned).apply()
            toast(if (pinned) "📌 Disematkan di atas beranda" else tr("Sematan dilepas")) }

        fun flat(label: String, action: () -> Unit) = ImageButton(this).apply {
            setImageDrawable(icon(label)); contentDescription = label
            setBackgroundColor(Color.TRANSPARENT); setPadding(32, 28, 32, 28); setOnClickListener { action() } }
        val top = LinearLayout(this).apply {
            addView(backArrow { finish() })
            addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
            addView(flat("Mode malam") { actions["Mode malam"]!!() })
            addView(flat("search") { actions["Cari"]!!() })
            addView(flat("share") { share() })
        }
        val tabs = LinearLayout(this).apply {
            for ((label, active) in listOf("PDF" to true, "Mode Baca" to false))
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(TextView(context).apply {
                        text = tr(label); textSize = 15f; gravity = android.view.Gravity.CENTER; setPadding(0, 16, 0, 16)
                        setTextColor(if (active) accent() else ink())
                    }, -1, -2)
                    addView(View(context).apply { if (active) setBackgroundColor(accent()) }, -1, 6)
                    if (!active) setOnClickListener { readingMode() }
                }, LinearLayout.LayoutParams(0, -2, 1f))
        }

        status = TextView(this).apply { text = tr("Belum ada dokumen"); setPadding(24, 12, 24, 12) }
        list = ListView(this).apply { dividerHeight = 16; isVerticalScrollBarEnabled = false }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(top)
            addView(tabs)
            pages = ZoomLayout(context, list) { z ->
                zoom = z
                // Render ulang lebih tajam tanpa mengubah tata letak
                val wanted = z.coerceAtLeast(1.5f)
                if (renderer != null && Math.abs(wanted - sharp) > 0.4f) { sharp = wanted; refresh() }
            }
            addView(pages, LinearLayout.LayoutParams(-1, 0, 1f))
            status.maxLines = 1
            status.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            addView(status)
            addView(bar)
        })
        val doc = intent.getStringExtra("doc")
        val previous = state?.getString("nama")
        if (previous != null) {
            // Layar dibuat ulang: jangan salin lagi dari sumber
            name = previous
            val saved = File(library(), previous)
            if (state.getBoolean("terkunci") || !work.exists()) { if (saved.exists()) open(Uri.fromFile(saved), previous, true) }
            else show(getSharedPreferences("posisi", MODE_PRIVATE).getInt(name, 0))
        }
        else if (doc != null) open(Uri.fromFile(File(doc)), File(doc).name)
        else if (intent.getBooleanExtra("scan", false)) { if (state == null) scan() }
        else intent.data?.let { open(it) }
    }

    private fun outline() {
        if (renderer == null) return
        val items = PDDocument.load(work).use { d ->
            d.documentCatalog.documentOutline?.children()?.mapNotNull { item ->
                item.findDestinationPage(d)?.let { item.title to d.pages.indexOf(it) } }.orEmpty()
        }
        if (items.isEmpty()) return choose(tr("Tanpa garis besar. Bookmark"), marks())
        AlertDialog.Builder(this).setTitle(tr("Garis besar"))
            .setItems(items.map { it.first }.toTypedArray()) { _, i -> go(items[i].second) }.show()
    }

    private fun readingMode() {
        if (renderer == null || busy) return
        background {
            val text = PDDocument.load(work).use { PDFTextStripper().getText(it) }
            runOnUiThread { showText(text) }
        }
    }

    private fun move(input: String) {
        val p = input.split("-").mapNotNull { it.trim().toIntOrNull() }
        val count = renderer!!.pageCount
        if (p.size != 2 || p.any { it < 1 || it > count } || p[0] == p[1]) return toast(tr("Isian tidak valid"))
        edit { d ->
            val page = d.getPage(p[0] - 1)
            d.removePage(page)
            if (p[1] - 1 >= d.numberOfPages) d.addPage(page) else d.pages.insertBefore(page, d.getPage(p[1] - 1))
        }
    }

    // Halaman dijadikan gambar JPEG: ukuran bisa turun, tetapi teks tidak bisa dicari lagi
    private fun compress() {
        export("kecil.pdf", "application/pdf") { out ->
            PdfRenderer(ParcelFileDescriptor.open(work, ParcelFileDescriptor.MODE_READ_ONLY)).use { source ->
                PDDocument().use { target ->
                    for (i in 0 until source.pageCount) source.openPage(i).use { p ->
                        val bitmap = Bitmap.createBitmap(p.width * 3 / 2, p.height * 3 / 2, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        p.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        val page = PDPage(PDRectangle(p.width.toFloat(), p.height.toFloat()))
                        target.addPage(page)
                        val image = JPEGFactory.createFromImage(target, bitmap, 0.6f)
                        PDPageContentStream(target, page).use { it.drawImage(image, 0f, 0f, p.width.toFloat(), p.height.toFloat()) }
                        bitmap.recycle()
                    }
                    target.save(out)
                }
            }
        }
    }

    private fun passwordBox(title: String, done: (String) -> Unit) {
        val input = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this).setTitle(title).setView(LinearLayout(this).apply {
            setPadding(40, 0, 24, 0)
            addView(input, LinearLayout.LayoutParams(0, -2, 1f))
            addView(TextView(context).apply {
                text = "👁️"; textSize = 24f; setPadding(20, 12, 20, 12)
                var shown = false
                setOnClickListener {
                    shown = !shown
                    input.transformationMethod = if (shown) null else android.text.method.PasswordTransformationMethod.getInstance()
                    alpha = if (shown) 0.4f else 1f
                    input.setSelection(input.length())
                }
            })
        })
            .setPositiveButton("OK") { _, _ -> done(input.text.toString()) }
            .setNegativeButton(tr("Batal"), null).setNeutralButton(barLabel("PIN angka", "Number PIN"), null)
            .show().also { pinButton(it, input) }
    }

    private fun lock() = passwordBox(tr("Kata sandi baru (minimal 6 karakter)")) { secret ->
        if (secret.length < 6) toast(tr("Kata sandi terlalu pendek"))
        else passwordBox(tr("Ulangi kata sandi")) { again ->
        if (again != secret) toast(tr("Kata sandi tidak sama"))
        else export("terkunci.pdf", "application/pdf") { out ->
            PDDocument.load(work).use { doc ->
                val policy = StandardProtectionPolicy(secret, secret, AccessPermission())
                policy.encryptionKeyLength = 256
                doc.protect(policy)
                doc.save(out)
            }
        }
        }
    }

    // PDF terkunci: salinan kerja di dalam aplikasi disimpan tanpa kata sandi
    private fun unlock() = passwordBox(tr("PDF terkunci, masukkan kata sandi")) { secret ->
        try {
            val out = File(cacheDir, "out.pdf")
            PDDocument.load(work, secret).use { it.isAllSecurityToBeRemoved = true; it.save(out) }
            out.renameTo(work)
            this.secret = secret
            show(0)
        } catch (e: Exception) {
            toast(tr("Kata sandi salah atau file rusak"))
        }
    }

    private fun print() {
        val source = File(cacheDir, "print.pdf")
        work.copyTo(source, true)
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(old: PrintAttributes?, new: PrintAttributes, cancel: CancellationSignal,
                                  callback: LayoutResultCallback, extras: Bundle?) {
                if (cancel.isCanceled) return callback.onLayoutCancelled()
                callback.onLayoutFinished(PrintDocumentInfo.Builder(name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), true)
            }
            override fun onWrite(pages: Array<out PageRange>, to: ParcelFileDescriptor, cancel: CancellationSignal,
                                 callback: WriteResultCallback) {
                try {
                    source.inputStream().use { input -> FileOutputStream(to.fileDescriptor).use { input.copyTo(it) } }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) { callback.onWriteFailed(e.message) }
            }
        }
        (getSystemService(PRINT_SERVICE) as PrintManager).print(name, adapter, null)
    }

    private fun share() {
        if (renderer == null) return
        val copy = File(File(cacheDir, "share").apply { mkdirs() }, name)
        work.copyTo(copy, true)
        val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", copy)
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf")
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Bagikan"))
    }

    private fun tile(unused: String, label: String, action: () -> Unit) = TextView(this).apply {
        text = tr(label); textSize = 12f; gravity = android.view.Gravity.CENTER
        setTextColor(ink()); setPadding(4, 18, 4, 18); compoundDrawablePadding = 8
        setCompoundDrawablesWithIntrinsicBounds(null, icon(label), null, null)
        val ripple = android.util.TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
        setBackgroundResource(ripple.resourceId)
        setOnClickListener { action() }
    }

    // Item berawalan # menjadi judul kelompok
    // Menu yang sedang dipakai, supaya bisa kembali ke sana
    private val menus = mutableListOf<Pair<String, List<String>>>()
    private var menuShowing = false

    private fun resumeMenu() {
        window.decorView.postDelayed({
            if (!menuShowing && !busy && !isFinishing && hasWindowFocus())
                menus.lastOrNull()?.let { panel(it.first, it.second) }
        }, 120)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) resumeMenu()
    }

    private var menuDialog: AlertDialog? = null
    private var menuBox: LinearLayout? = null

    // Pantulan ringan saat menu muncul atau berpindah
    private fun spring(view: View, x: Float, y: Float) {
        view.translationX = x
        view.translationY = y
        view.alpha = 0f
        view.animate().translationX(0f).translationY(0f).alpha(1f).setDuration(160)
            .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
    }

    // Satu popup dipakai untuk semua tingkat menu, jadi tidak ada jeda tutup-buka
    private fun panel(title: String, items: List<String>) {
        if (menus.lastOrNull()?.first != title) menus.add(title to items)
        menuDialog?.let { if (it.isShowing) return fill(it, 1) }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 8, 24, 16) }
        val dialog = AlertDialog.Builder(this).setTitle(tr(title))
            .setView(ScrollView(this).apply { addView(box) })
            .setNegativeButton(tr("Tutup"), null)
            .create()
        menuDialog = dialog
        menuBox = box
        dialog.setOnCancelListener { menus.clear() }
        dialog.setOnDismissListener { menuShowing = false; menuDialog = null; resumeMenu() }
        dialog.setOnKeyListener { _, key, event ->
            if (key == android.view.KeyEvent.KEYCODE_BACK && menus.size > 1) {
                if (event.action == android.view.KeyEvent.ACTION_UP) previousMenu()
                true
            } else false
        }
        dialog.window?.setGravity(android.view.Gravity.BOTTOM)
        dialog.window?.setDimAmount(0.15f)
        dialog.window?.setWindowAnimations(0)
        menuShowing = true
        dialog.show()
        fill(dialog, 0)
    }

    private fun previousMenu() {
        menus.removeLastOrNull()
        menuDialog?.let { fill(it, -1) }
    }

    // direction: 1 maju, -1 kembali, 0 baru dibuka. Item berawalan # menjadi judul kelompok
    private fun fill(dialog: AlertDialog, direction: Int) {
        val current = menus.lastOrNull() ?: return dialog.dismiss()
        val box = menuBox ?: return
        dialog.setTitle(tr(current.first))
        // Tinggi popup dipertahankan supaya tidak melompat saat berpindah menu
        if (box.height > box.minimumHeight) box.minimumHeight = box.height
        box.removeAllViews()
        var row: LinearLayout? = null
        for (item in current.second) {
            if (item.startsWith("#")) {
                box.addView(TextView(this).apply {
                    text = tr(item.drop(1)); textSize = 13f; setTextColor(accent()); setPadding(16, 16, 0, 0) })
                row = null
                continue
            }
            val line = row?.takeIf { it.childCount < 3 }
                ?: LinearLayout(this).also { it.weightSum = 3f; box.addView(it) }
            row = line
            line.addView(tile("", item) { pickItem(dialog, item) }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).apply {
            text = if (menus.size > 1) barLabel("Kembali", "Back") else tr("Tutup")
            setOnClickListener { if (menus.size > 1) previousMenu() else { menus.clear(); dialog.dismiss() } }
        }
        val dp = resources.displayMetrics.density
        if (direction == 0) spring(dialog.window!!.decorView, 0f, 24 * dp)
        else spring(box, 0f, 0f)
    }

    private fun pickItem(dialog: AlertDialog, item: String) {
        // Submenu dan sakelar tidak menutup popup
        if (item !in setOf("Halaman", "Konversi", "Putar tampilan", "Mode malam", "Tandai", "Sematkan")) {
            dialog.setOnDismissListener(null)
            menuShowing = false
            menuDialog = null
            dialog.dismiss()
            actions[item]?.invoke()
            resumeMenu()
        } else actions[item]?.invoke()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        if (renderer != null) { out.putString("nama", name); out.putBoolean("terkunci", secret != null) }
    }

    // Ditulis di background; dokumen berkata sandi dikunci lagi sebelum disimpan
    private fun autosave() {
        if (renderer == null || busy) return
        val input = work.inputStream()
        val target = File(library(), name)
        val temp = File(cacheDir, "save.tmp")
        val key = secret
        saver.execute {
            try {
                input.use { source ->
                    if (key == null) temp.outputStream().use { source.copyTo(it) }
                    else PDDocument.load(source).use { doc ->
                        val policy = StandardProtectionPolicy(key, key, AccessPermission())
                        policy.encryptionKeyLength = 256
                        doc.protect(policy)
                        doc.save(temp)
                    }
                }
                temp.renameTo(target)
            } catch (e: Exception) {
                runOnUiThread { toast(tr("Gagal menyimpan otomatis")) }
            }
        }
    }

    override fun onPause() {
        // Simpan otomatis ke daftar file di beranda
        if (renderer != null) getSharedPreferences("posisi", MODE_PRIVATE).edit().putInt(name, current()).apply()
        autosave()
        super.onPause()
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
                    runOnUiThread { toast(tr("Tersimpan")) }
                }
            }
            SAVE -> try {
                contentResolver.openOutputStream(uri, "wt")!!.use { out -> work.inputStream().use { it.copyTo(out) } }
                toast(tr("Tersimpan"))
            } catch (e: Exception) { toast(tr("Gagal menyimpan: %s", e.message)) }
        }
    }

    private fun copy(uri: Uri, to: File) =
        contentResolver.openInputStream(uri)!!.use { input -> to.outputStream().use { input.copyTo(it) } }

    private fun open(uri: Uri, title: String? = null, again: Boolean = false) {
        secret = null
        try {
            close()
            copy(uri, work)
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) name = it.getString(0)
            }
            title?.let { name = it }
            if (!again && (uri.scheme != "file" || title?.startsWith("scan-") == true || intent.getStringExtra("doc") == null)) name = freeName(name)
            val s = getSharedPreferences("atur", MODE_PRIVATE)
            show(if (s.getBoolean("lanjut", true)) getSharedPreferences("posisi", MODE_PRIVATE).getInt(name, 0) else 0)
        } catch (e: Exception) {
            if (e is SecurityException) unlock() else toast(tr("Tidak bisa membuka, file mungkin rusak"))
        }
    }

    private fun close() { list.adapter = null; renderer?.close(); renderer = null }

    private fun show(page: Int) {
        renderer = PdfRenderer(ParcelFileDescriptor.open(work, ParcelFileDescriptor.MODE_READ_ONLY))
        list.adapter = Pages()
        go(page)
        status.text = tr("%s - %s halaman", name, renderer!!.pageCount)
    }

    private inner class Pages : BaseAdapter() {
        override fun getCount() = renderer?.pageCount ?: 0
        override fun getItem(i: Int) = i
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, old: View?, parent: ViewGroup): View {
            val view = old as? ImageView ?: ImageView(this@MainActivity).apply { adjustViewBounds = true }
            val width = (resources.displayMetrics.widthPixels * sharp).toInt().coerceAtMost(2400)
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
        zoom = z.coerceIn(1f, 4f)
        pages.animateTo(zoom)
    }

    private fun prefs() = getSharedPreferences("bookmark", MODE_PRIVATE)
    private fun marks() = prefs().getStringSet(name, emptySet())!!.map { it.toInt() }.sorted()
    private fun mark() {
        val page = current()
        prefs().edit().putStringSet(name, (marks() + page).map { it.toString() }.toSet()).apply()
        toast(tr("Halaman %s ditandai", page + 1))
    }

    private fun bookmarks() {
        val pages = marks()
        if (pages.isEmpty()) return toast(tr("Belum ada bookmark"))
        AlertDialog.Builder(this).setTitle(tr("Bookmark"))
            .setItems(pages.map { tr("Halaman %s", it + 1) }.toTypedArray()) { _, i ->
                AlertDialog.Builder(this).setTitle(tr("Halaman %s", pages[i] + 1))
                    .setPositiveButton(tr("Buka")) { _, _ -> go(pages[i]) }
                    .setNegativeButton(tr("Hapus")) { _, _ ->
                        prefs().edit().putStringSet(name, (pages - pages[i]).map { it.toString() }.toSet()).apply()
                        bookmarks()
                    }.show()
            }.setNegativeButton(tr("Tutup"), null).show()
    }

    private fun choose(title: String, pages: List<Int>) {
        if (pages.isEmpty()) return toast(tr("%s: tidak ada", title))
        AlertDialog.Builder(this).setTitle(title)
            .setItems(pages.map { tr("Halaman %s", it + 1) }.toTypedArray()) { _, i -> go(pages[i]) }.show()
    }

    private fun ask(title: String, done: (String) -> Unit) {
        val input = EditText(this)
        AlertDialog.Builder(this).setTitle(title).setView(input)
            .setPositiveButton("OK") { _, _ -> done(input.text.toString().trim()) }.show()
    }

    private fun background(job: () -> Unit) {
        busy = true
        status.text = tr("Memproses...")
        thread {
            try { job() } catch (e: Exception) { runOnUiThread { toast(tr("Gagal: %s", e.message)) } }
            runOnUiThread { busy = false; status.text = name; autosave(); resumeMenu() }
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
            runOnUiThread { choose(tr("Hasil pencarian"), hits) }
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
        drawOn(bitmap, marker) { strokes, colors -> edit { writeStrokes(it, index, strokes, colors, marker) } }
    }

    private fun scan() {
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        GmsDocumentScanning.getClient(options).getStartScanIntent(this)
            .addOnSuccessListener { startIntentSenderForResult(it, SCAN, null, 0, 0, 0) }
            .addOnFailureListener { toast(tr("Scan tidak tersedia: %s", it.message)) }
    }

    private fun ocr(pages: IntRange?) = background {
        val text = readText(work, pages)
        runOnUiThread { showText(text) }
    }

    private fun showText(text: String) {
        if (text.isBlank()) return toast(tr("Tidak ada teks terbaca"))
        val view = TextView(this).apply { this.text = text; setTextIsSelectable(true); setPadding(40, 24, 40, 24) }
        AlertDialog.Builder(this).setTitle(tr("Hasil OCR"))
            .setView(ScrollView(this).apply { addView(view) })
            .setPositiveButton(tr("Simpan TXT")) { _, _ -> export("txt", "text/plain") { it.write(text.toByteArray()) } }
            .setNegativeButton(tr("Tutup"), null).show()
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
            return toast(tr("Rentang tidak valid"))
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
        AlertDialog.Builder(this).setTitle(tr("Tanda tangan"))
            .setItems(arrayOf(tr("Tempel yang tersimpan"), tr("Buat baru"), tr("Hapus yang tersimpan"))) { _, i ->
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
        place(page, item, start) { point, chosen, image -> edit { addImage(it, index, image, point, chosen) } }
    }

    private fun delete() {
        if (renderer!!.pageCount < 2) return toast(tr("Hanya ada satu halaman"))
        val page = current()
        AlertDialog.Builder(this).setTitle(tr("Hapus halaman %s?", page + 1))
            .setPositiveButton(tr("Hapus")) { _, _ -> edit { it.removePage(page) } }
            .setNegativeButton(tr("Batal"), null).show()
    }

    private fun toast(text: String) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show() }

    override fun onDestroy() {
        renderer?.close()
        if (isFinishing) {
            if (secret != null) work.delete()
            File(cacheDir, "print.pdf").delete()
            File(cacheDir, "share").deleteRecursively()
        }
        super.onDestroy()
    }
}
