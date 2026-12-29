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

// Tekan lama lalu seret untuk menggeser halaman yang diperbesar
class HoldPan(
    private val view: android.view.View,
    private val canPan: () -> Boolean,
    private val start: () -> Unit,
    private val move: (Float, Float) -> Unit
) {
    private val slop = android.view.ViewConfiguration.get(view.context).scaledTouchSlop
    private var panning = false
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private val hold = Runnable {
        panning = true
        view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        start()
    }

    // true berarti sentuhan dipakai untuk menggeser
    fun handle(e: android.view.MotionEvent): Boolean {
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                panning = false
                downX = e.x; downY = e.y; lastX = e.x; lastY = e.y
                if (canPan()) view.postDelayed(hold, 400)
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                if (panning) move(e.x - lastX, e.y - lastY)
                else if (Math.hypot((e.x - downX).toDouble(), (e.y - downY).toDouble()) > slop) view.removeCallbacks(hold)
                lastX = e.x; lastY = e.y
            }
            android.view.MotionEvent.ACTION_POINTER_DOWN -> view.removeCallbacks(hold)
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                view.removeCallbacks(hold)
                val was = panning
                panning = false
                return was
            }
        }
        return panning
    }
}
