package com.swipeclean.app

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

/** "CANLI" rozeti. [withVideo]: iPhone usulü eşli dosya (silinirken video da gider). */
fun livePill(ctx: Context, withVideo: Boolean): LinearLayout {
    val box = LinearLayout(ctx)
    box.orientation = LinearLayout.HORIZONTAL
    box.gravity = Gravity.CENTER_VERTICAL
    box.setPadding(ctx.dp(8), ctx.dp(8), ctx.dp(12), ctx.dp(8))
    box.background = rr(0x99000000.toInt(), ctx.dpf(15f))
    box.isClickable = true
    box.contentDescription = tr("Canlı fotoğrafı oynat")
    val ic = IconView(ctx, Ico.LIVE, Color.WHITE)
    box.addView(ic, LinearLayout.LayoutParams(ctx.dp(16), ctx.dp(16)))
    val t = ctx.label(if (withVideo) tr("CANLI + VİDEO") else tr("CANLI"), 11f, Color.WHITE, true)
    t.letterSpacing = 0.04f
    val lp = LinearLayout.LayoutParams(WC, WC)
    lp.leftMargin = ctx.dp(5)
    box.addView(t, lp)
    return box
}

/** Rozetin rengini oynatma durumuna göre değiştirir. */
fun livePillOn(box: View, on: Boolean) {
    box.background = rr(if (on) C.VIOLET else 0x99000000.toInt(), box.context.dpf(15f))
}

/** Canlı fotoğraf videosunu bir kapsayıcının üstüne bindirir; bitince ya da hata olunca kendiliğinden kalkar. */
class LiveOverlay(private val host: FrameLayout, private val index: Int) {
    private var v: VideoTexture? = null
    var onState: ((Boolean) -> Unit)? = null

    /** Video oynatılamadı (kodek, bozuk dosya...): üst katman rozeti gizleyip bir daha denememeli. */
    var onBroken: (() -> Unit)? = null

    val playing: Boolean get() = v != null

    fun play(src: LiveSource, muted: Boolean) {
        if (v != null) return
        val t = VideoTexture(host.context)
        t.alpha = 0f
        t.onFirstFrame = { t.animate().alpha(1f).setDuration(120).start() }
        t.onEnd = { stop() }
        t.onFail = { _, _ ->
            stop()
            onBroken?.invoke()
        }
        host.addView(t, minOf(index, host.childCount), FrameLayout.LayoutParams(MP, MP, Gravity.CENTER))
        v = t
        onState?.invoke(true)
        if (src.length >= 0L) t.playRange(src.uri, src.offset, src.length, muted, false)
        else t.play(src.uri, muted, false)
    }

    fun stop() {
        val t = v ?: return
        v = null
        t.release()
        try { host.removeView(t) } catch (e: Exception) { }
        onState?.invoke(false)
    }

    fun toggle(src: LiveSource, muted: Boolean) {
        if (playing) stop() else play(src, muted)
    }

    fun pause() { v?.pause() }

    fun resume() { v?.resume() }
}
