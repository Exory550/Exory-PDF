package com.exory.pdf

import android.app.*
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.view.*
import android.widget.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

fun Activity.library() = File(filesDir, "docs").apply { mkdirs() }

// Nama unik agar dokumen lama tidak tertimpa
fun Activity.freeName(name: String): String {
    val base = name.removeSuffix(".pdf")
    var result = "$base.pdf"
    var n = 2
    while (File(library(), result).exists()) result = "$base ($n).pdf".also { n++ }
    return result
}

fun Activity.sheet(view: View, title: String): Dialog = AlertDialog.Builder(this).setTitle(title)
    .setView(view).create().apply { window?.setGravity(Gravity.BOTTOM); show() }

fun Activity.settings() = getSharedPreferences("atur", android.content.Context.MODE_PRIVATE)

fun Activity.isDark() = when (settings().getInt("tema", 0)) {
    1 -> false
    2, 3 -> true
    else -> resources.configuration.uiMode and 0x30 == 0x20
}

fun Activity.ink() =
    if (settings().getInt("tema", 0) == 4 && android.os.Build.VERSION.SDK_INT >= 31)
        getColor(if (isDark()) android.R.color.system_accent1_200 else android.R.color.system_accent1_700)
    else if (isDark()) Color.rgb(225, 230, 245) else Color.rgb(27, 36, 65)

fun Activity.applyTheme(): Boolean {
    languageChoice = settings().getInt("bahasa", 0)
    val you = settings().getInt("tema", 0) == 4
    setTheme(if (you) { if (isDark()) android.R.style.Theme_DeviceDefault_NoActionBar else android.R.style.Theme_DeviceDefault_Light_NoActionBar }
        else if (isDark()) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar)
    if (settings().getInt("tema", 0) == 3)
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.BLACK))
    window.statusBarColor = if (isDark()) Color.BLACK else Color.WHITE
    window.decorView.systemUiVisibility = if (isDark()) 0 else android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
    return isDark()
}

class HomeActivity : Activity() {
    private var query = ""
    private var pinnedOnly = false
    private var recentOnly = false
    private fun trash() = File(filesDir, "trash").apply { mkdirs() }
    private lateinit var list: ListView
    private var files = listOf<File>()
    private fun stars() = getSharedPreferences("bintang", MODE_PRIVATE)

    override fun onCreate(state: Bundle?) {
        shownDark = applyTheme()
        shownLanguage = languageChoice
        super.onCreate(state)
        list = ListView(this).apply { divider = null }
        val title = TextView(this).apply {
            text = "Exory PDF"; textSize = 24f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink()); setPadding(24, 40, 40, 24)
        }
        val add = Button(this).apply {
            text = "+"; textSize = 30f; setTextColor(Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(accent()) }
            setOnClickListener { addMenu() }
        }
        val size = (64 * resources.displayMetrics.density).toInt()
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(context).apply {
                    text = "☰"; textSize = 28f; setTextColor(ink()); setPadding(40, 16, 16, 16)
                    setOnClickListener { drawer() }
                })
                addView(title)
            })
            addView(list) }
        setContentView(FrameLayout(this).apply {
            addView(body)
            addView(add, FrameLayout.LayoutParams(size, size, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, 48, 64) })
        })
        list.setOnItemClickListener { _, _, i, _ -> open(files[i]) }
    }

    private var shownDark = false
    private var shownLanguage = 0
    override fun onResume() {
        super.onResume()
        if (shownDark != isDark() || shownLanguage != settings().getInt("bahasa", 0)) recreate() else { refresh(); MainActivity.saver.execute { runOnUiThread { refresh() } } }
    }

    private fun refresh() {
        files = library().listFiles().orEmpty()
            .filter { it.name.contains(query, true) && (!pinnedOnly || stars().getBoolean(it.name, false)) }
            .sortedWith(compareByDescending<File> { stars().getBoolean(it.name, false) }.then(when (settings().getInt("urut", 0)) {
                1 -> compareBy<File> { it.name.lowercase() }
                2 -> compareByDescending<File> { it.length() }
                else -> compareByDescending<File> { it.lastModified() }
            }))
        if (recentOnly) files = files.sortedByDescending { it.lastModified() }.take(10)
        else if (settings().getBoolean("balik", false)) {
            val (pinned, rest) = files.partition { stars().getBoolean(it.name, false) }
            files = pinned + rest.reversed()
        }
        list.adapter = object : BaseAdapter() {
            override fun getCount() = files.size
            override fun getItem(i: Int) = files[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, old: View?, parent: ViewGroup) = row(files[i])
        }
    }

    private fun row(file: File) = LinearLayout(this).apply {
        setPadding(32, 20, 16, 20)
        gravity = Gravity.CENTER_VERTICAL
        addView(ImageView(context).apply { MainActivity.saver.execute { val image = thumb(file); post { setImageBitmap(image) } }; setBackgroundColor(Color.LTGRAY); setPadding(2, 2, 2, 2) }, 110, 140)
        val date = SimpleDateFormat("dd/MM/yy", Locale.US).format(Date(file.lastModified()))
        val star = if (stars().getBoolean(file.name, false)) "📌 " else ""
        addView(TextView(context).apply {
            text = "$star${file.nameWithoutExtension}\nPDF • $date • ${android.text.format.Formatter.formatShortFileSize(context, file.length())}"
            textSize = 15f; maxLines = 3; setPadding(32, 0, 8, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(TextView(context).apply {
            text = "⋮"; textSize = 24f; setPadding(24, 8, 24, 8)
            setOnClickListener { fileMenu(file) }
        })
    }

    private fun thumb(file: File): Bitmap? = try {
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            pdf.openPage(0).use { p ->
                Bitmap.createBitmap(110, 140, Bitmap.Config.ARGB_8888).also {
                    it.eraseColor(Color.WHITE); p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } }
        }
    } catch (e: Exception) { null }

    private fun fileMenu(file: File) {
        AlertDialog.Builder(this).setTitle(file.name).setItems(arrayOf(if (stars().getBoolean(file.name, false)) tr("Lepas sematan") else tr("Sematkan"), tr("Ganti nama"), tr("Hapus"))) { _, i ->
            if (i == 0) { stars().edit().putBoolean(file.name, !stars().getBoolean(file.name, false)).apply(); refresh() }
            else if (i == 1) rename(file)
            else AlertDialog.Builder(this).setTitle(tr("Hapus %s?", file.name))
                .setMessage(tr("File dipindahkan ke Tempat Sampah")).setPositiveButton(tr("Hapus")) { _, _ -> moveToTrash(file) }.setNegativeButton(tr("Batal"), null).show()
        }.show()
    }

    private fun moveToTrash(file: File) {
        var target = File(trash(), file.name)
        var n = 2
        while (target.exists()) target = File(trash(), "${file.nameWithoutExtension} [${n++}].pdf")
        file.renameTo(target)
        refresh()
    }

    private var overlay: View? = null
    private fun closeDrawer() { overlay?.let { (it.parent as ViewGroup).removeView(it) }; overlay = null }
    override fun onBackPressed() { if (overlay != null) closeDrawer() else super.onBackPressed() }

    private fun drawer() {
        closeDrawer()
        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; isClickable = true
            setBackgroundColor(if (isDark()) Color.rgb(30, 32, 40) else Color.WHITE)
        }
        menu.addView(TextView(this).apply {
            text = "Exory PDF"; textSize = 24f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE); setBackgroundColor(Color.rgb(27, 36, 65)); setPadding(48, 96, 48, 48) })
        for ((label, action) in listOf<Pair<String, () -> Unit>>(
            tr("📁   Semua file") to { recentOnly = false; pinnedOnly = false; query = ""; refresh() },
            tr("🕘   Terbaru") to { recentOnly = true; pinnedOnly = false; query = ""; refresh() },
            tr("📌   Disematkan") to { recentOnly = false; pinnedOnly = true; refresh() },
            tr("🔍   Cari file") to { search() },
            tr("✨   Tanya AI") to { chooseForAi() },
            tr("🔑   Pengaturan AI") to { startActivity(Intent(this, AiSettingsActivity::class.java)) },
            tr("🗑️   Tempat sampah") to { showTrash() },
            tr("⚙️   Pengaturan") to { startActivity(Intent(this, SettingsActivity::class.java)) },
            tr("ℹ️   Tentang") to { about() }))
            menu.addView(TextView(this).apply {
                text = label; textSize = 17f; setTextColor(ink()); setPadding(48, 36, 48, 36)
                setOnClickListener { closeDrawer(); action() }
            })
        overlay = FrameLayout(this).apply {
            setBackgroundColor(0x99000000.toInt())
            elevation = 40f
            setOnClickListener { closeDrawer() }
            addView(menu, (resources.displayMetrics.widthPixels * 0.78f).toInt(), -1)
        }
        findViewById<ViewGroup>(android.R.id.content).addView(overlay)
    }

    private fun chooseForAi() {
        val all = library().listFiles().orEmpty().sortedByDescending { it.lastModified() }
        if (all.isEmpty()) return Toast.makeText(this, tr("Impor PDF dulu"), Toast.LENGTH_SHORT).show()
        AlertDialog.Builder(this).setTitle(tr("Tanya tentang file"))
            .setItems(all.map { it.name }.toTypedArray()) { _, i ->
                startActivity(Intent(this, AiActivity::class.java).putExtra("doc", all[i].path)) }.show()
    }

    private fun search() {
        val input = EditText(this).apply { setText(query) }
        AlertDialog.Builder(this).setTitle(tr("Cari file")).setView(input)
            .setPositiveButton(tr("Cari")) { _, _ -> query = input.text.toString().trim(); refresh() }.show()
    }

    private fun showTrash() {
        val items = trash().listFiles().orEmpty()
        val dialog = AlertDialog.Builder(this).setTitle(if (items.isEmpty()) tr("Tempat sampah kosong") else tr("Tempat sampah"))
            .setItems(items.map { it.name }.toTypedArray()) { _, i ->
                AlertDialog.Builder(this).setTitle(items[i].name)
                    .setPositiveButton(tr("Pulihkan")) { _, _ ->
                        items[i].renameTo(File(library(), freeName(items[i].name))); refresh() }
                    .setNegativeButton(tr("Hapus permanen")) { _, _ -> items[i].delete(); showTrash() }.show()
            }.setPositiveButton(tr("Tutup"), null)
        if (items.isNotEmpty()) dialog.setNegativeButton(tr("Kosongkan")) { _, _ ->
            AlertDialog.Builder(this).setTitle(tr("Hapus permanen %s file?", items.size))
                .setPositiveButton(tr("Hapus")) { _, _ -> items.forEach { it.delete() } }
                .setNegativeButton(tr("Batal"), null).show()
        }
        dialog.show()
    }

    private fun about() {
        val version = packageManager.getPackageInfo(packageName, 0).versionName
        AlertDialog.Builder(this).setTitle("Exory PDF $version")
            .setMessage("Pembaca dan editor PDF untuk Android oleh Exory550.\n\nPustaka: PdfBox-Android, Google ML Kit, AndroidX.")
            .setPositiveButton(tr("Tutup"), null).show()
    }

    private fun rename(file: File) {
        val input = EditText(this).apply { setText(file.nameWithoutExtension) }
        AlertDialog.Builder(this).setTitle(tr("Ganti nama")).setView(input)
            .setPositiveButton(tr("Simpan")) { _, _ ->
                val name = input.text.toString().replace("/", "-").trim()
                if (name.isNotEmpty() && name != file.nameWithoutExtension) {
                    val starred = stars().getBoolean(file.name, false)
                    val target = File(library(), freeName(name))
                    if (file.renameTo(target)) {
                        stars().edit().putBoolean(target.name, starred).remove(file.name).apply()
                        val marks = getSharedPreferences("bookmark", MODE_PRIVATE)
                        marks.edit().putStringSet(target.name, marks.getStringSet(file.name, emptySet())).remove(file.name).apply()
                        val last = getSharedPreferences("posisi", MODE_PRIVATE)
                        last.edit().putInt(target.name, last.getInt(file.name, 0)).remove(file.name).apply()
                    }
                    refresh()
                }
            }.setNegativeButton(tr("Batal"), null).show()
    }

    private fun open(file: File) = startActivity(Intent(this, MainActivity::class.java).putExtra("doc", file.path))

    private fun addMenu() {
        val bar = LinearLayout(this)
        var dialog: Dialog? = null
        for ((label, image, action) in listOf<Triple<String, Int, () -> Unit>>(
            Triple(tr("Impor File"), R.drawable.ic_file, { pick("application/pdf", 1) }),
            Triple(tr("Impor Gambar"), R.drawable.ic_img, { pick("image/*", 2) }),
            Triple(tr("Memindai"), R.drawable.ic_camera,
                { startActivity(Intent(this, MainActivity::class.java).putExtra("scan", true)) })))
            bar.addView(TextView(this).apply {
                text = label; textSize = 14f; gravity = Gravity.CENTER; setTextColor(ink())
                setPadding(8, 40, 8, 48); compoundDrawablePadding = 16
                val icon = getDrawable(image)!!.mutate().apply { setTint(accent()) }
                val size = (32 * resources.displayMetrics.density).toInt()
                icon.setBounds(0, 0, size, size)
                setCompoundDrawables(null, icon, null, null)
                setOnClickListener { dialog?.dismiss(); action() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        dialog = sheet(bar, tr("Tambahkan Berkas"))
    }

    private fun pick(type: String, code: Int) = startActivityForResult(
        Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type)
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, code == 2), code)

    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        if (result != RESULT_OK || data == null) return
        val clip = data.clipData
        val uris = if (clip != null) (0 until clip.itemCount).map { clip.getItemAt(it).uri } else listOfNotNull(data.data)
        Toast.makeText(this, tr("Mengimpor..."), Toast.LENGTH_SHORT).show()
        kotlin.concurrent.thread {
            try {
                if (code == 1) uris.firstOrNull()?.let { importPdf(it) } else imagesToPdf(uris)
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, tr("Gagal mengimpor: %s", e.message), Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun importPdf(uri: Uri) {
        var name = "dokumen.pdf"
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) name = it.getString(0) }
        val target = File(library(), freeName(name))
        contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
        runOnUiThread { open(target) }
    }

    private fun imagesToPdf(uris: List<Uri>) {
        val pdf = PdfDocument()
        uris.forEachIndexed { i, uri ->
            val image = ImageDecoderCompat.load(this, uri)
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(image.width, image.height, i + 1).create())
            page.canvas.drawBitmap(image, 0f, 0f, null)
            pdf.finishPage(page)
        }
        val target = File(library(), freeName("gambar.pdf"))
        target.outputStream().use { pdf.writeTo(it) }
        pdf.close()
        runOnUiThread { open(target) }
    }
}

// Perkecil foto besar; ImageDecoder (Android 9+) juga memperbaiki orientasi
object ImageDecoderCompat {
    fun load(activity: Activity, uri: Uri): Bitmap {
        if (android.os.Build.VERSION.SDK_INT >= 28)
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(activity.contentResolver, uri)) { d, info, _ ->
                val s = minOf(1f, 1600f / maxOf(info.size.width, info.size.height))
                d.setTargetSize((info.size.width * s).toInt(), (info.size.height * s).toInt())
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        return activity.contentResolver.openInputStream(uri)!!.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 })!! }
    }
}
