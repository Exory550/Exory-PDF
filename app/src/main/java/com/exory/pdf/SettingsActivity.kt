package com.exory.pdf

import android.app.*
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.*

class SettingsActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        applyTheme()
        super.onCreate(state)
        val s = settings()
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, 64) }
        fun header(text: String) = page.addView(TextView(this).apply {
            this.text = text; textSize = 14f; setTextColor(0xFFC82828.toInt()); setPadding(48, 48, 48, 8) })
        fun row(title: String, sub: String, end: android.view.View? = null, action: () -> Unit) {
            page.addView(LinearLayout(this).apply {
                setPadding(48, 24, 48, 24); gravity = android.view.Gravity.CENTER_VERTICAL
                addView(TextView(context).apply {
                    text = android.text.SpannableString("$title\n$sub").apply {
                        setSpan(android.text.style.RelativeSizeSpan(0.8f), title.length, length, 0) }
                    textSize = 18f; setTextColor(ink())
                }, LinearLayout.LayoutParams(0, -2, 1f))
                end?.let { addView(it) }
                setOnClickListener { action() }
            })
        }
        fun toggle(title: String, sub: String, key: String, default: Boolean = false) {
            val sw = Switch(this).apply { isChecked = s.getBoolean(key, default); isClickable = false }
            row(title, sub, sw) { sw.isChecked = !sw.isChecked; s.edit().putBoolean(key, sw.isChecked).apply() }
        }
        fun choice(title: String, key: String, options: List<String>, changed: (Int) -> Unit = {}) =
            row(title, options[s.getInt(key, 0)]) {
                AlertDialog.Builder(this).setTitle(title)
                    .setSingleChoiceItems(options.toTypedArray(), s.getInt(key, 0)) { d, n ->
                        s.edit().putInt(key, n).apply(); d.dismiss(); changed(n); recreate() }.show()
            }

        page.addView(TextView(this).apply {
            text = tr("←  Pengaturan"); textSize = 22f; setTextColor(ink()); setPadding(48, 40, 48, 0)
            setOnClickListener { finish() } })
        header(tr("Tampilan"))
        choice(tr("Tema"), "tema", listOf(tr("Ikuti sistem"), tr("Terang"), tr("Gelap"), tr("AMOLED hitam pekat"), "Material You (Android 12+)")) {
            if (it == 1) s.edit().putBoolean("malam", false).apply() }
        choice(tr("Bahasa"), "bahasa", listOf(tr("Ikuti sistem"), "Indonesia", "English"))
        toggle(tr("Mode malam PDF"), tr("Warna halaman dibalik"), "malam")
        header(tr("Membaca"))
        toggle(tr("Lanjutkan membaca"), tr("Buka di halaman terakhir"), "lanjut", true)
        toggle(tr("Layar tetap menyala"), tr("Saat membaca PDF"), "nyala")
        header(tr("File"))
        choice(tr("Urutkan file"), "urut", listOf(tr("Terbaru"), tr("Nama"), tr("Ukuran")))
        toggle(tr("Balik urutan"), tr("Z–A, terlama, atau terkecil dulu"), "balik")
        row(tr("Bersihkan cache"), tr("Hapus file sementara")) {
            cacheDir.deleteRecursively()
            Toast.makeText(this, tr("Cache dibersihkan"), Toast.LENGTH_SHORT).show() }
        header("AI")
        row(tr("Pengaturan AI"), tr("API key, model, bahasa jawaban")) {
            startActivity(Intent(this, AiSettingsActivity::class.java)) }
        header(tr("Tentang"))
        row("Exory PDF", tr("Versi ") + packageManager.getPackageInfo(packageName, 0).versionName) {}
        row(tr("Kode sumber"), "github.com/Exory550/Exory-PDF") {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Exory550/Exory-PDF"))) }
        row(tr("Pustaka"), "PdfBox-Android, Google ML Kit, AndroidX") {}
        setContentView(ScrollView(this).apply { addView(page) })
    }
}
