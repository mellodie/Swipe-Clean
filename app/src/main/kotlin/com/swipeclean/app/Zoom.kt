package com.swipeclean.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Matrix
import android.graphics.drawable.Drawable
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.ImageView

/**
 * Yakınlaştırılabilen resim: iki parmakla büyüt/küçült, tek parmakla kaydır, çift dokunuşla yakınlaştır.
 * Durum (zoom, cx, cy) [onViewChange] ile dışarı verilir ve [setViewState] ile dışarıdan uygulanır.
 */
class ZoomImageView(ctx: Context) : ImageView(ctx) {
    val z = ZoomMath()
    var onTap: (() -> Unit)? = null
    var onViewChange: ((Float, Float, Float) -> Unit)? = null

    private val m = Matrix()
    private var anim: ValueAnimator? = null

    private val scaler = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            z.zoomAround(d.scaleFactor, d.focusX, d.focusY)
            apply(true)
            return true
        }
    })

    private val gest = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (scaler.isInProgress) return false
            z.pan(-dx, -dy)
            apply(true)
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            toggleZoom(e.x, e.y)
            return true
        }

        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            onTap?.invoke()
            return true
        }
    })

    init {
        scaleType = ScaleType.MATRIX
    }

    override fun setImageDrawable(d: Drawable?) {
        super.setImageDrawable(d)
        z.dw = (d?.intrinsicWidth ?: 0).coerceAtLeast(0).toFloat()
        z.dh = (d?.intrinsicHeight ?: 0).coerceAtLeast(0).toFloat()
        z.zoom = 1f
        z.cx = 0.5f
        z.cy = 0.5f
        z.clamp()
        apply(false)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        z.vw = w.toFloat()
        z.vh = h.toFloat()
        z.clamp()
        apply(false)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        anim?.cancel()
        scaler.onTouchEvent(e)
        gest.onTouchEvent(e)
        return true
    }

    /** Dışarıdan (ör. başka bir cihazdan) gelen görünümü uygula. Geri bildirim tetiklemez. */
    fun setViewState(zoom: Float, cx: Float, cy: Float) {
        anim?.cancel()
        z.zoom = zoom
        z.cx = cx
        z.cy = cy
        z.clamp()
        apply(false)
    }

    fun resetView() = setViewState(1f, 0.5f, 0.5f)

    private fun apply(notify: Boolean) {
        val s = z.scale()
        m.setScale(s, s)
        m.postTranslate(z.tx(), z.ty())
        imageMatrix = m
        if (notify) onViewChange?.invoke(z.zoom, z.cx, z.cy)
    }

    private fun toggleZoom(fx: Float, fy: Float) {
        anim?.cancel()
        val from = z.zoom
        val to = if (from > 1.05f) 1f else 2.5f
        val target = ZoomMath()
        target.copyFrom(z)
        target.zoomAround(to / from, fx, fy)
        val z0 = z.zoom
        val x0 = z.cx
        val y0 = z.cy
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 220
        a.addUpdateListener { v ->
            val f = v.animatedFraction
            z.zoom = z0 + (target.zoom - z0) * f
            z.cx = x0 + (target.cx - x0) * f
            z.cy = y0 + (target.cy - y0) * f
            z.clamp()
            apply(true)
        }
        anim = a
        a.start()
    }
}
