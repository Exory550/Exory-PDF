package com.exory.pdf

import android.app.Activity
import android.graphics.Color

val ICONS = mapOf(
    "Pena" to R.drawable.ic_pen,
    "Stabilo" to R.drawable.ic_mark,
    "Teks" to R.drawable.ic_text,
    "Tandai" to R.drawable.ic_flag,
    "Bookmark" to R.drawable.ic_bm,
    "Mode malam" to R.drawable.ic_moon,
    "Halaman" to R.drawable.ic_grid,
    "Ekstraksi Halaman" to R.drawable.ic_extract,
    "Susun Ulang" to R.drawable.ic_sort,
    "Konversi" to R.drawable.ic_swap,
    "Tanda Air" to R.drawable.ic_drop,
    "Kompres File" to R.drawable.ic_zip,
    "Kata Sandi" to R.drawable.ic_lock,
    "Cetak" to R.drawable.ic_print,
    "Sematkan" to R.drawable.ic_pin,
    "Ke halaman" to R.drawable.ic_goto,
    "Putar halaman" to R.drawable.ic_rotate,
    "Putar tampilan" to R.drawable.ic_turn,
    "Hapus halaman" to R.drawable.ic_del,
    "Gabung" to R.drawable.ic_merge,
    "Nomor halaman" to R.drawable.ic_num,
    "Simpan PDF" to R.drawable.ic_save,
    "Ke PNG" to R.drawable.ic_img,
    "Ke TXT" to R.drawable.ic_txt,
    "OCR halaman" to R.drawable.ic_ocr,
    "OCR semua" to R.drawable.ic_ocr,
    "Garis besar" to R.drawable.ic_list,
    "Anotasi" to R.drawable.ic_note,
    "Tanda tangani" to R.drawable.ic_sign,
    "Lebih lanjut" to R.drawable.ic_more,
    "back" to R.drawable.ic_back,
    "search" to R.drawable.ic_search,
    "share" to R.drawable.ic_share)

fun Activity.isYou() = settings().getInt("tema", 0) == 4 && android.os.Build.VERSION.SDK_INT >= 31

fun Activity.accent(): Int =
    if (isYou())
        getColor(if (isDark()) android.R.color.system_accent1_200 else android.R.color.system_accent1_600)
    else Color.parseColor(if (isDark()) "#4DB6AC" else "#00796B")

fun Activity.icon(name: String) = getDrawable(ICONS.getValue(name))!!.mutate().apply { setTint(accent()) }
