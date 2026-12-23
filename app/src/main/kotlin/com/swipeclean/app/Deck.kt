package com.swipeclean.app

import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class Dir { LEFT, RIGHT, UP, DOWN }

/**
 * Kart destesi: en üstteki kartı parmakla sürükler, bırakınca yönüne göre karar verir.
 * Aynı anda yalnızca 2 kart (üstteki + sıradaki) tutulur; bellek şişmez.
 */
class SwipeDeck(ctx: Context) : FrameLayout(ctx) {
    interface Listener {
        /** Kart ekrandan tamamen çıktıktan sonra çağrılır. */
        fun onSwipe(m: Media, dir: Dir)

        /** Aşağı çekilip bırakıldı (kart yerine döndü): ayrıntıları göster. */
        fun onDetails()

        /** Karta kısa dokunuldu. */
        fun onTap()
    }

    var listener: Listener? = null
    var top: MediaCard? = null
        private set
    var next: MediaCard? = null
        private set

    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val flingV = ctx.dpf(480f)
    private val peek = ctx.dpf(14f)
    private var vt: VelocityTracker? = null
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var crossed = false
    private var busy = false

    fun isBusy(): Boolean = busy

    private fun cardLp(): LayoutParams {
        val lp = LayoutParams(MP, MP)
        lp.setMargins(context.dp(14), context.dp(4), context.dp(14), context.dp(8))
        return lp
    }

    private fun resetCard(c: MediaCard) {
        c.animate().cancel()
        c.translationX = 0f
        c.translationY = 0f
        c.rotation = 0f
        c.scaleX = 1f
        c.scaleY = 1f
        c.setProgress(0f, 0f, 0f, 0f)
    }

    private fun asNext(c: MediaCard) {
        c.animate().cancel()
        c.translationX = 0f
        c.translationY = peek
        c.rotation = 0f
        c.scaleX = 0.94f
        c.scaleY = 0.94f
        c.setProgress(0f, 0f, 0f, 0f)
    }

    private fun drop(c: MediaCard?) {
        if (c == null) return
        c.animate().cancel()
        c.release()
        removeView(c)
    }

    /** Desteyi sıfırdan kur. */
    fun setCards(newTop: MediaCard?, newNext: MediaCard?) {
        drop(top)
        drop(next)
        top = null
        next = null
        busy = false
        if (newNext != null) {
            asNext(newNext)
            addView(newNext, cardLp())
            next = newNext
        }
        if (newTop != null) {
            resetCard(newTop)
            addView(newTop, cardLp())
            top = newTop
        }
    }

    /** Sadece "sıradaki" kartı değiştir (üstteki kart kayıp gidince çağrılır). */
    fun setNext(c: MediaCard?) {
        drop(next)
        next = null
        if (c == null) return
        asNext(c)
        addView(c, 0, cardLp())
        next = c
    }

    /** Geri al: önceki kart geldiği yönden geri uçar; şimdiki üst kart "sıradaki" olur. */
    fun restore(card: MediaCard, from: Dir) {
        val oldTop = top
        drop(next)
        next = null
        if (oldTop != null) {
            oldTop.stopVideo()
            asNext(oldTop)
            next = oldTop
        }
        resetCard(card)
        addView(card, cardLp())
        top = card
        val w = max(width, 1).toFloat()
        val h = max(height, 1).toFloat()
        when (from) {
            Dir.LEFT -> {
                card.translationX = -w * 1.1f
                card.rotation = -14f
            }
            Dir.RIGHT -> {
                card.translationX = w * 1.1f
                card.rotation = 14f
            }
            Dir.UP -> card.translationY = -h * 1.0f
            Dir.DOWN -> card.translationY = h * 1.0f
        }
        busy = true
        card.animate().translationX(0f).translationY(0f).rotation(0f)
            .setDuration(260).setInterpolator(DecelerateInterpolator(1.4f))
            .withEndAction { busy = false }
            .start()
    }

    /** Düğmeyle kaydırma: kartı verilen yöne uçurur. */
    fun fling(dir: Dir) {
        val c = top ?: return
        if (busy) return
        fling(c, dir)
    }

    private fun fling(c: MediaCard, dir: Dir) {
        busy = true
        val w = max(width, 1).toFloat()
        val h = max(height, 1).toFloat()
        var tx = c.translationX
        var ty = c.translationY
        var rot = c.rotation
        when (dir) {
            Dir.LEFT -> {
                tx = -w * 1.4f
                rot = -16f
                c.setProgress(1f, 0f, 0f, 0f)
            }
            Dir.RIGHT -> {
                tx = w * 1.4f
                rot = 16f
                c.setProgress(0f, 1f, 0f, 0f)
            }
            Dir.UP -> {
                ty = -h * 1.3f
                c.setProgress(0f, 0f, 1f, 0f)
            }
            Dir.DOWN -> {
                ty = h * 1.3f
                c.setProgress(0f, 0f, 0f, 1f)
            }
        }
        next?.animate()?.scaleX(1f)?.scaleY(1f)?.translationY(0f)?.setDuration(220)?.start()
        c.animate().translationX(tx).translationY(ty).rotation(rot)
            .setDuration(220).setInterpolator(AccelerateInterpolator(1.1f))
            .withEndAction { finishFling(c, dir) }
            .start()
    }

    private fun finishFling(c: MediaCard, dir: Dir) {
        val n = next
        removeView(c)
        c.release()
        top = n
        next = null
        if (n != null) resetCard(n)
        busy = false
        listener?.onSwipe(c.media, dir)
    }

    private fun springBack(c: MediaCard) {
        c.setProgress(0f, 0f, 0f, 0f)
        c.animate().translationX(0f).translationY(0f).rotation(0f)
            .setDuration(240).setInterpolator(OvershootInterpolator(1.3f)).start()
        next?.animate()?.scaleX(0.94f)?.scaleY(0.94f)?.translationY(peek)?.setDuration(200)?.start()
    }

    fun releaseAll() {
        drop(top)
        drop(next)
        top = null
        next = null
        listener = null
    }

    // ---------- dokunma ----------

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                dragging = false
                crossed = false
                vt?.recycle()
                vt = VelocityTracker.obtain()
            }
        }
        vt?.addMovement(e)
        return super.dispatchTouchEvent(e)
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        if (busy || top == null) return false
        if (e.actionMasked == MotionEvent.ACTION_MOVE) {
            // bir alt görünüm (ör. video düğmesi) dokunuşu almış olsa bile, belirgin sürükleme kartı alır
            if (abs(e.x - downX) > slop * 2 || abs(e.y - downY) > slop * 2) return true
        }
        return false
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val c = top ?: return false
        if (busy) return true
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                c.pivotX = c.width / 2f
                c.pivotY = c.height * 0.85f
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - downX
                val dy = e.y - downY
                if (!dragging && (abs(dx) > slop || abs(dy) > slop)) {
                    dragging = true
                    c.pivotX = c.width / 2f
                    c.pivotY = c.height * 0.85f
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (dragging) drag(c, dx, dy)
                return true
            }
            MotionEvent.ACTION_UP -> {
                val dx = e.x - downX
                val dy = e.y - downY
                if (dragging) {
                    vt?.computeCurrentVelocity(1000)
                    release(c, dx, dy, vt?.xVelocity ?: 0f, vt?.yVelocity ?: 0f)
                } else {
                    listener?.onTap()
                }
                dragging = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (dragging) springBack(c)
                dragging = false
                return true
            }
        }
        return true
    }

    private fun drag(c: MediaCard, dx: Float, dy: Float) {
        val w = max(width, 1).toFloat()
        val h = max(height, 1).toFloat()
        val thX = w * 0.28f
        val thY = h * 0.16f
        c.translationX = dx
        c.translationY = dy
        c.rotation = dx / w * 14f
        var l = 0f
        var r = 0f
        var u = 0f
        var d = 0f
        if (abs(dx) / thX >= abs(dy) / thY) {
            if (dx < 0f) l = min(1f, -dx / thX) else r = min(1f, dx / thX)
        } else {
            if (dy < 0f) u = min(1f, -dy / thY) else d = min(1f, dy / thY)
        }
        c.setProgress(l, r, u, d)
        val m = max(max(l, r), max(u, d))
        next?.let { n ->
            val s = 0.94f + 0.06f * m
            n.scaleX = s
            n.scaleY = s
            n.translationY = peek * (1f - m)
        }
        val now = m >= 1f
        if (now && !crossed) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        crossed = now
    }

    private fun release(c: MediaCard, dx: Float, dy: Float, vx: Float, vy: Float) {
        val w = max(width, 1).toFloat()
        val h = max(height, 1).toFloat()
        val thX = w * 0.28f
        val thY = h * 0.16f
        if (abs(dx) / thX >= abs(dy) / thY) {
            val far = abs(dx) >= thX
            val flick = abs(vx) > flingV && abs(dx) > w * 0.08f && dx * vx > 0f
            if (far || flick) {
                fling(c, if (dx < 0f) Dir.LEFT else Dir.RIGHT)
                return
            }
        } else if (dy < 0f) {
            val far = -dy >= thY
            val flick = vy < -flingV && -dy > h * 0.05f
            if (far || flick) {
                fling(c, Dir.UP)
                return
            }
        } else if (dy >= thY) {
            springBack(c)
            listener?.onDetails()
            return
        }
        springBack(c)
    }
}
