package com.exory.pdf

import android.content.Context
import android.view.MotionEvent
import android.widget.FrameLayout
import kotlin.math.hypot

// Jarak dua jari dihitung sendiri. Halaman dirender ulang setelah jari diangkat
class PinchLayout(
    context: Context,
    private val zoom: () -> Float,
    private val done: (ratio: Float, x: Float, y: Float) -> Unit
) : FrameLayout(context) {
    private var blocked = false
    private var active = false
    private var start = 1f
    private var ratio = 1f
    private var x = 0f
    private var y = 0f

    private fun span(e: MotionEvent) = hypot(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0)).coerceAtLeast(1f)

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        val child = getChildAt(0)
        val action = e.actionMasked
        if (action == MotionEvent.ACTION_DOWN) blocked = false
        if (action == MotionEvent.ACTION_POINTER_DOWN && e.pointerCount == 2) {
            if (!blocked) {
                // Batalkan scroll yang sedang berjalan
                val cancel = MotionEvent.obtain(e)
                cancel.action = MotionEvent.ACTION_CANCEL
                super.dispatchTouchEvent(cancel)
                cancel.recycle()
            }
            blocked = true
            active = true
            start = span(e)
            ratio = 1f
            x = (e.getX(0) + e.getX(1)) / 2
            y = (e.getY(0) + e.getY(1)) / 2
            child.pivotX = x
            child.pivotY = y
        }
        if (active && action == MotionEvent.ACTION_MOVE && e.pointerCount >= 2) {
            ratio = (span(e) / start).coerceIn(0.5f / zoom(), 3f / zoom())
            child.scaleX = ratio
            child.scaleY = ratio
        }
        if (active && (action == MotionEvent.ACTION_POINTER_UP || action == MotionEvent.ACTION_CANCEL)) {
            active = false
            child.scaleX = 1f
            child.scaleY = 1f
            done(ratio, x, y)
        }
        if (!blocked) super.dispatchTouchEvent(e)
        return true
    }
}
