package com.exory.pdf

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*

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
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_fg) }, px(170), px(170))
            addView(TextView(context).apply {
                text = "Exory PDF"; textSize = 26f; typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.rgb(27, 36, 65))
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = -px(28) })
        }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        addView(TextView(context).apply {
            text = "Powered by Exory550"; textSize = 15f
            setTextColor(Color.rgb(110, 110, 110))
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
