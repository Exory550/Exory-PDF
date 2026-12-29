package com.exory.pdf

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

private val TEAL = Color.parseColor("#00796B")

// Label mengikuti bahasa aplikasi
fun barLabel(id: String, en: String) = if (tr("Batal") == "Batal") id else en

// Bar alat: ikon besar berlabel di atas latar putih
fun Activity.toolBar(items: List<Triple<Int, String, () -> Unit>>) = LinearLayout(this).apply {
    setBackgroundColor(Color.WHITE)
    elevation = 8f
    val size = (30 * resources.displayMetrics.density).toInt()
    for ((image, name, action) in items) addView(TextView(context).apply {
        text = name; textSize = 12f; maxLines = 1; gravity = Gravity.CENTER
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.rgb(27, 36, 65)); setPadding(0, 24, 0, 20)
        val icon = getDrawable(image)!!.mutate().apply { setTint(TEAL); setBounds(0, 0, size, size) }
        setCompoundDrawables(null, icon, null, null)
        setOnClickListener { action() }
    }, LinearLayout.LayoutParams(0, -2, 1f))
}
