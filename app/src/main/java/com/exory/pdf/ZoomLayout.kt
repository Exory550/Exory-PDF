package com.exory.pdf

import android.animation.ValueAnimator
import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.ListView
import kotlin.math.hypot

// Zoom hanya mengubah skala tampilan, tanpa menyusun ulang halaman, sehingga tidak melompat
class ZoomLayout(context: Context, private val list: ListView, private val settled: (Float) -> Unit) : FrameLayout(context) {
    var zoom = 1f
        private set
    private var tx = 0f
    private var ty = 0f
    private var multi = false
    private var dragging = false
    private var span = 1f
    private var lastX = 0f
    private var lastY = 0f
    private var animator: ValueAnimator? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    init { addView(list, -1, -1) }

    // Sisa geseran vertikal di luar batas diteruskan ke daftar halaman
    private fun move(x: Float, y: Float) {
        tx = x.coerceIn(width * (1 - zoom), 0f)
        ty = y.coerceIn(height * (1 - zoom), 0f)
        val over = y - ty
        if (over != 0f) list.scrollListBy((-over / zoom).toInt())
        list.pivotX = 0f
        list.pivotY = 0f
        list.scaleX = zoom
        list.scaleY = zoom
        list.translationX = tx
        list.translationY = ty
    }

    private fun scaleTo(target: Float, fx: Float, fy: Float) {
        val next = target.coerceIn(1f, 4f)
        val r = next / zoom
        zoom = next
        move(fx - (fx - tx) * r, fy - (fy - ty) * r)
    }

    fun animateTo(target: Float) {
        animator?.cancel()
        animator = ValueAnimator.ofFloat(zoom, target.coerceIn(1f, 4f)).apply {
            duration = 220
            addUpdateListener { scaleTo(it.animatedValue as Float, this@ZoomLayout.width / 2f, this@ZoomLayout.height / 2f) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) { settled(zoom) }
            })
            start()
        }
    }

    private fun cancelChild(e: MotionEvent) {
        val cancel = MotionEvent.obtain(e)
        cancel.action = MotionEvent.ACTION_CANCEL
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        val action = e.actionMasked
        if (action == MotionEvent.ACTION_DOWN) { animator?.cancel(); multi = false; dragging = false; lastX = e.x; lastY = e.y }
        if (e.pointerCount >= 2) {
            val d = maxOf(1f, hypot(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0)))
            val x = (e.getX(0) + e.getX(1)) / 2
            val y = (e.getY(0) + e.getY(1)) / 2
            if (action == MotionEvent.ACTION_POINTER_DOWN) {
                if (!multi && !dragging) cancelChild(e)
                multi = true
            } else if (action == MotionEvent.ACTION_MOVE) {
                move(tx + x - lastX, ty + y - lastY)
                scaleTo(zoom * d / span, x, y)
            }
            span = d; lastX = x; lastY = y
            return true
        }
        if (multi) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) settled(zoom)
            return true
        }
        // Saat diperbesar, satu jari menggeser ke segala arah
        if (zoom > 1f && action == MotionEvent.ACTION_MOVE) {
            if (!dragging && hypot(e.x - lastX, e.y - lastY) > slop) { dragging = true; cancelChild(e) }
            if (dragging) { move(tx + e.x - lastX, ty + e.y - lastY); lastX = e.x; lastY = e.y }
            if (dragging) return true
        }
        if (!dragging) super.dispatchTouchEvent(e)
        return true
    }
}
