package com.exory.pdf

import android.app.*
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.*
import java.io.File

fun Activity.dp(value: Int) = (value * resources.displayMetrics.density).toInt()

fun Activity.selectable() = TypedValue().also {
    theme.resolveAttribute(android.R.attr.selectableItemBackground, it, true) }.resourceId

fun Activity.background() = TypedValue().also {
    theme.resolveAttribute(android.R.attr.colorBackground, it, true) }.data
    .let { if (settings().getInt("tema", 0) == 3) Color.BLACK else it }

fun Button.tintButton() {
    val activity = context as Activity
    if (!activity.isYou()) return
    val states = arrayOf(intArrayOf(android.R.attr.state_enabled), intArrayOf())
    backgroundTintList = ColorStateList(states, intArrayOf(activity.accent(), Color.GRAY))
    setTextColor(if (activity.isDark()) Color.BLACK else Color.WHITE)
}

// Ikon besar (32dp) dengan area sentuh 56dp
fun Activity.navButton(image: Int, label: String, action: () -> Unit) = ImageView(this).apply {
    setImageDrawable(getDrawable(image)!!.mutate().apply { setTint(ink()) })
    scaleType = ImageView.ScaleType.FIT_CENTER
    contentDescription = label
    setPadding(dp(12), dp(12), dp(12), dp(12))
    setBackgroundResource(selectable())
    layoutParams = LinearLayout.LayoutParams(dp(56), dp(56))
    setOnClickListener { action() }
}

fun Activity.backArrow(action: () -> Unit) = navButton(R.drawable.ic_back, tr("Kembali"), action)

fun Activity.header(title: String, image: Int = R.drawable.ic_back, label: String = tr("Kembali"),
                    action: () -> Unit = { finish() }) = LinearLayout(this).apply {
    gravity = Gravity.CENTER_VERTICAL
    setPadding(dp(4), dp(8), dp(8), dp(8))
    addView(navButton(image, label, action))
    addView(TextView(context).apply {
        text = title; textSize = 22f; typeface = Typeface.DEFAULT_BOLD
        setTextColor(ink()); setPadding(dp(8), 0, 0, 0)
    })
}

// Halaman layar penuh untuk isi menu: Cari, Tanya AI, Tempat sampah, Tentang
class PageActivity : Activity() {
    private lateinit var content: LinearLayout
    private fun trash() = File(filesDir, "trash").apply { mkdirs() }

    override fun onCreate(state: Bundle?) {
        applyTheme()
        super.onCreate(state)
        val page = intent.getStringExtra("page")
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(32)) }
        val title = tr(when (page) { "search" -> "Cari file"; "ai" -> "Tanya AI"; "trash" -> "Tempat sampah"; else -> "Tentang" })
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(header(title))
            if (page == "search") addView(EditText(context).apply {
                hint = tr("Ketik nama file"); isSingleLine = true
                addTextChangedListener(object : TextWatcher {
                    override fun afterTextChanged(s: Editable) = files(s.toString().trim()) { open(it, MainActivity::class.java) }
                    override fun beforeTextChanged(s: CharSequence, a: Int, b: Int, c: Int) {}
                    override fun onTextChanged(s: CharSequence, a: Int, b: Int, c: Int) {}
                })
            })
            addView(ScrollView(context).apply { addView(content) })
        })
        when (page) {
            "search" -> files("") { open(it, MainActivity::class.java) }
            "ai" -> files("") { open(it, AiActivity::class.java) }
            "trash" -> showTrash()
            else -> about()
        }
    }

    private fun open(file: File, target: Class<*>) = startActivity(Intent(this, target).putExtra("doc", file.path))

    private fun text(value: String, size: Float = 16f, action: (() -> Unit)? = null) = TextView(this).apply {
        text = value; textSize = size; setTextColor(ink()); setPadding(dp(20), dp(10), dp(20), dp(10))
        if (action != null) { setBackgroundResource(selectable()); setOnClickListener { action() } }
        content.addView(this)
    }

    private fun files(query: String, action: (File) -> Unit) {
        content.removeAllViews()
        val found = library().listFiles().orEmpty().filter { it.name.contains(query, true) }
            .sortedByDescending { it.lastModified() }
        if (found.isEmpty()) text(tr("Tidak ada file"))
        found.forEach { file -> text(file.nameWithoutExtension) { action(file) } }
    }

    private fun showTrash() {
        content.removeAllViews()
        val items = trash().listFiles().orEmpty()
        if (items.isEmpty()) { text(tr("Tempat sampah kosong")); return }
        fun button(label: String, action: () -> Unit) = Button(this).apply {
            text = label; tintButton(); setOnClickListener { action() } }
        fun confirm(message: String, action: () -> Unit) {
            AlertDialog.Builder(this).setTitle(message)
                .setPositiveButton(tr("Hapus")) { _, _ -> action(); showTrash() }
                .setNegativeButton(tr("Batal"), null).show()
        }
        items.forEach { file ->
            text(file.name)
            content.addView(LinearLayout(this).apply {
                setPadding(dp(16), 0, dp(16), dp(8))
                addView(button(tr("Pulihkan")) { file.renameTo(File(library(), freeName(file.name))); showTrash() })
                addView(button(tr("Hapus permanen")) { confirm(tr("Hapus %s?", file.name)) { file.delete() } })
            })
        }
        content.addView(button(tr("Kosongkan")) {
            confirm(tr("Hapus permanen %s file?", items.size)) { items.forEach { it.delete() } } })
    }

    private fun about() {
        fun heading(value: String) = text(tr(value), 14f).apply {
            setTextColor(accent()); typeface = Typeface.DEFAULT_BOLD; setPadding(dp(20), dp(24), dp(20), 0) }
        fun link(label: String, url: String) = text(label) {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            catch (e: Exception) { Toast.makeText(this, url, Toast.LENGTH_LONG).show() }
        }.apply { setTextColor(accent()) }
        val info = packageManager.getPackageInfo(packageName, 0)
        content.addView(ImageView(this).apply { setImageResource(R.mipmap.ic_launcher) },
            LinearLayout.LayoutParams(dp(88), dp(88)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        text("Exory PDF", 24f).apply { gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD }
        text(tr("Versi ") + info.versionName).gravity = Gravity.CENTER
        text(tr("Pembaca dan editor PDF untuk Android")).gravity = Gravity.CENTER
        heading("Pengembang")
        link("Exory550", "https://github.com/Exory550")
        heading("Fitur")
        text(tr("Baca, cari, dan bookmark\nPena, stabilo, teks, dan tanda tangan\nAtur, gabung, dan ekstrak halaman\nTanda air, kata sandi, dan kompres\nPindai dokumen dan OCR\nCetak, bagikan, dan Tanya AI"))
        heading("Privasi")
        text(tr("Dokumen diproses di perangkat, kecuali saat memakai Tanya AI: teks PDF dikirim ke penyedia yang Anda pilih setelah Anda setujui. API key disimpan terenkripsi dan cadangan otomatis dimatikan. Pustaka ML Kit bisa mengirim data diagnostik. Scan memakai Google Play Services."))
        heading("Persyaratan")
        text(tr("Android 8.0 atau lebih baru"))
        heading("Pustaka")
        text("PdfBox-Android (Apache 2.0)\nAndroidX (Apache 2.0)\nGoogle ML Kit (ML Kit Terms of Service)")
        heading("Lisensi")
        link("Apache License 2.0", "https://www.apache.org/licenses/LICENSE-2.0")
        heading("Kode sumber")
        link("github.com/Exory550/Exory-PDF", "https://github.com/Exory550/Exory-PDF")
    }
}
