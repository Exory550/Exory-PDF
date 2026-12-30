package com.exory.pdf

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*

// Layar pembuka: ikon di tengah, "Powered by" di bawah
fun Activity.showSplash() {
    val dp = resources.displayMetrics.density
    fun px(v: Int) = (v * dp).toInt()
    val before = window.statusBarColor
    val flags = window.decorView.systemUiVisibility
    window.statusBarColor = Color.WHITE
    window.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
    val splash = FrameLayout(this).apply {
        setBackgroundColor(Color.WHITE)
        elevation = px(100).toFloat()
        isClickable = true
        addView(ImageView(context).apply { setImageResource(R.drawable.ic_fg) },
            FrameLayout.LayoutParams(px(170), px(170), Gravity.CENTER))
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ImageView(context).apply { setImageResource(R.mipmap.ic_launcher) }, px(48), px(48))
            addView(TextView(context).apply {
                text = android.text.SpannableString("Powered by\nExory550").apply {
                    setSpan(android.text.style.RelativeSizeSpan(1.4f), 11, length, 0)
                    setSpan(android.text.style.StyleSpan(Typeface.BOLD), 11, length, 0)
                }
                textSize = 15f
                setTextColor(Color.rgb(70, 70, 70))
                setPadding(px(12), 0, 0, 0)
            })
        }, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = px(36) })
    }
    findViewById<ViewGroup>(android.R.id.content).addView(splash, -1, -1)
    splash.postDelayed({
        splash.animate().alpha(0f).setDuration(250).withEndAction {
            (splash.parent as? ViewGroup)?.removeView(splash)
            window.statusBarColor = before
            window.decorView.systemUiVisibility = flags
        }.start()
    }, 1100)
}
