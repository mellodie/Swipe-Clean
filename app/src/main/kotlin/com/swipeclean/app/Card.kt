package com.swipeclean.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

/** Kaydırılan kart: fotoğraf / GIF / video + bilgi + video kontrolleri + yön damgaları. */
class MediaCard(ctx: Context, val media: Media, leftAct: Act, rightAct: Act, upAct: Act) : FrameLayout(ctx) {
    val image = ImageView(ctx)
    private var video: VideoTexture? = null
    private val tint = View(ctx)
    private val stampL = makeStamp(ctx, leftAct.label, leftAct.color)
    private val stampR = makeStamp(ctx, rightAct.label, rightAct.color)
    private val stampU = makeStamp(ctx, upAct.label, upAct.color)
    private val stampD = makeStamp(ctx, tr("DETAY"), C.BLUE)
    private val leftColor = leftAct.color
    private val rightColor = rightAct.color
    private val upColor = upAct.color

    private var ctrl: LinearLayout? = null
    private var playBtn: IconView? = null
    private var seek: SeekBar? = null
    private var timeTv: TextView? = null
    private var soundBtn: IconView? = null
    private var scrubbing = false
    private var failed = false
    private var failBox: View? = null
    private val tags = LinearLayout(ctx)
    private var released = false
    private var liveChecked = false
    private var live: LiveSource? = null
    private var livePillView: View? = null
    private var liveOv: LiveOverlay? = null

    private val tickRun = object : Runnable {
        override fun run() {
            refreshCtrl()
            postDelayed(this, 300)
        }
    }

    init {
        background = rr(C.CARD, ctx.dpf(26f))
        roundClip(ctx.dpf(26f))

        addView(image, FrameLayout.LayoutParams(MP, MP))
        loadInto(image, media, true)

        // alt bilgi
        val info = LinearLayout(ctx)
        info.orientation = LinearLayout.VERTICAL
        info.setPadding(ctx.dp(18), ctx.dp(48), ctx.dp(18), ctx.dp(16))
        info.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0x00000000, 0xCC000000.toInt())
        )
        val name = ctx.label(media.name, 15f, Color.WHITE, true)
        name.maxLines = 1
        name.ellipsize = TextUtils.TruncateAt.MIDDLE
        var line = fmtSize(ctx, media.size) + "   ·   " + fmtDate(media.date)
        if (media.w > 0 && media.h > 0) line += "   ·   " + media.w + "×" + media.h
        val meta = ctx.label(line, 13f, 0xCCFFFFFF.toInt())
        info.addView(name, LinearLayout.LayoutParams(MP, WC))
        val mlp = LinearLayout.LayoutParams(MP, WC)
        mlp.topMargin = ctx.dp(5)
        info.addView(meta, mlp)
        addView(info, FrameLayout.LayoutParams(MP, WC, Gravity.BOTTOM))

        // sol üst: tür etiketi ve öneri
        tags.orientation = LinearLayout.VERTICAL
        if (media.isVideo || media.isGif) {
            val t = if (media.isVideo) trf("VİDEO  %s", fmtDur(media.duration)) else "GIF"
            tags.addView(pill(ctx, t, 0x99000000.toInt()))
        }
        val hint = Insights.hints[media.id]
        if (hint != null) {
            val bg = if (hint.recommended) 0xDD1F9D6B.toInt() else 0xDD8A5A00.toInt()
            val hp = pill(ctx, hint.text(), bg)
            val hlp = LinearLayout.LayoutParams(WC, WC)
            hlp.topMargin = ctx.dp(6)
            tags.addView(hp, hlp)
        }
        val tlp = FrameLayout.LayoutParams(WC, WC, Gravity.TOP or Gravity.START)
        tlp.setMargins(ctx.dp(14), ctx.dp(14), ctx.dp(70), 0)
        addView(tags, tlp)

        // video kontrolleri: oynat/durdur, zaman çizgisi, süre, ses
        if (media.isVideo) buildControls(ctx)

        tint.alpha = 0f
        addView(tint, FrameLayout.LayoutParams(MP, MP))

        val rl = FrameLayout.LayoutParams(WC, WC, Gravity.TOP or Gravity.START)
        rl.setMargins(ctx.dp(22), ctx.dp(80), 0, 0)
        stampR.rotation = -14f
        addView(stampR, rl)

        val ll = FrameLayout.LayoutParams(WC, WC, Gravity.TOP or Gravity.END)
        ll.setMargins(0, ctx.dp(80), ctx.dp(22), 0)
        stampL.rotation = 14f
        addView(stampL, ll)

        val ul = FrameLayout.LayoutParams(WC, WC, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        ul.bottomMargin = ctx.dp(150)
        addView(stampU, ul)

        val dl = FrameLayout.LayoutParams(WC, WC, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        dl.topMargin = ctx.dp(90)
        addView(stampD, dl)
    }

    private fun pill(ctx: Context, text: String, bg: Int): TextView {
        val b = ctx.label(text, 11f, Color.WHITE, true)
        b.letterSpacing = 0.04f
        b.setPadding(ctx.dp(10), ctx.dp(6), ctx.dp(10), ctx.dp(6))
        b.background = rr(bg, ctx.dpf(12f))
        return b
    }

    private fun makeStamp(ctx: Context, text: String, color: Int): TextView {
        val t = ctx.label(text, 28f, color, true)
        t.letterSpacing = 0.1f
        t.setPadding(ctx.dp(14), ctx.dp(8), ctx.dp(14), ctx.dp(8))
        t.background = rr(0x33000000, ctx.dpf(12f), color, ctx.dp(3))
        t.alpha = 0f
        return t
    }

    private fun buildControls(ctx: Context) {
        val bar = LinearLayout(ctx)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(ctx.dp(4), ctx.dp(2), ctx.dp(4), ctx.dp(2))
        bar.background = rr(0x99000000.toInt(), ctx.dpf(26f))

        val pb = IconView(ctx, Ico.PLAY, Color.WHITE)
        pb.setPadding(ctx.dp(11), ctx.dp(11), ctx.dp(11), ctx.dp(11))
        pb.setOnClickListener { togglePlay() }
        bar.addView(pb, LinearLayout.LayoutParams(ctx.dp(44), ctx.dp(44)))

        val sk = SeekBar(ctx)
        sk.max = 1000
        sk.progressTintList = ColorStateList.valueOf(Color.WHITE)
        sk.thumbTintList = ColorStateList.valueOf(Color.WHITE)
        sk.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                if (fromUser) {
                    val d = video?.durationMs() ?: 0
                    video?.seekTo((d.toLong() * p / 1000L).toInt())
                }
            }

            override fun onStartTrackingTouch(s: SeekBar) {
                scrubbing = true
            }

            override fun onStopTrackingTouch(s: SeekBar) {
                scrubbing = false
            }
        })
        bar.addView(sk, LinearLayout.LayoutParams(0, WC, 1f))

        val tv = ctx.label("0:00 / " + fmtDur(media.duration), 11f, Color.WHITE, true)
        val tlp = LinearLayout.LayoutParams(WC, WC)
        tlp.leftMargin = ctx.dp(6)
        bar.addView(tv, tlp)

        val sb = IconView(ctx, if (Prefs.muted) Ico.MUTE else Ico.SOUND, Color.WHITE)
        sb.setPadding(ctx.dp(11), ctx.dp(11), ctx.dp(11), ctx.dp(11))
        sb.setOnClickListener {
            Prefs.muted = !Prefs.muted
            video?.setMuted(Prefs.muted)
            refreshCtrl()
        }
        bar.addView(sb, LinearLayout.LayoutParams(ctx.dp(44), ctx.dp(44)))

        val lp = FrameLayout.LayoutParams(MP, WC, Gravity.BOTTOM)
        lp.setMargins(ctx.dp(12), 0, ctx.dp(12), ctx.dp(92))
        addView(bar, lp)

        ctrl = bar
        playBtn = pb
        seek = sk
        timeTv = tv
        soundBtn = sb
    }

    private fun refreshCtrl() {
        if (!media.isVideo) return
        val v = video
        val d = v?.durationMs() ?: 0
        val pos = v?.positionMs() ?: 0
        if (!scrubbing && d > 0) seek?.progress = (pos.toLong() * 1000L / d).toInt()
        val total = if (d > 0) d.toLong() else media.duration
        timeTv?.text = fmtDur(pos.toLong()) + " / " + fmtDur(total)
        playBtn?.set(if (v != null && v.isPlayingNow()) Ico.PAUSE else Ico.PLAY, Color.WHITE)
        soundBtn?.set(if (Prefs.muted) Ico.MUTE else Ico.SOUND, Color.WHITE)
    }

    /** l / r / u / d: sol, sağ, yukarı, aşağı kaydırma ilerlemesi (0..1) */
    fun setProgress(l: Float, r: Float, u: Float, d: Float) {
        stampL.alpha = l
        stampR.alpha = r
        stampU.alpha = u
        stampD.alpha = d
        val m = maxOf(maxOf(l, r), maxOf(u, d))
        if (m <= 0f) {
            tint.alpha = 0f
        } else {
            tint.setBackgroundColor(
                if (m == l) leftColor else if (m == r) rightColor else if (m == u) upColor else C.BLUE
            )
            tint.alpha = m * 0.28f
        }
    }

    /** Kart öne gelince çağrılır. Video ise ve otomatik oynatma açıksa oynatır. */
    fun activate(autoplay: Boolean) {
        if (!media.isVideo) {
            detectLive()
            return
        }
        if (autoplay) startVideo()
        refreshCtrl()
        removeCallbacks(tickRun)
        postDelayed(tickRun, 300)
    }

    private fun startVideo() {
        if (video != null || failed) return
        val v = VideoTexture(context)
        v.alpha = 0f
        v.onFirstFrame = { v.animate().alpha(1f).setDuration(150).start() }
        v.onFail = { what, extra -> onVideoFail(what, extra) }
        addView(v, 1, FrameLayout.LayoutParams(MP, MP, Gravity.CENTER))
        video = v
        v.play(media.uri, Prefs.muted)
    }

    /** Video oynatılamadı: siyah ekran bırakma; nedenini yaz, başka uygulamada açmayı öner. */
    private fun onVideoFail(what: Int, extra: Int) {
        failed = true
        stopVideo()
        ctrl?.visibility = View.GONE
        if (failBox != null) return
        val ctx = context
        val box = LinearLayout(ctx)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER_HORIZONTAL
        box.setPadding(ctx.dp(18), ctx.dp(18), ctx.dp(18), ctx.dp(18))
        box.background = rr(0xE6101420.toInt(), ctx.dpf(22f))
        val t = ctx.label(tr("Bu video uygulama içinde oynatılamadı"), 15f, Color.WHITE, true)
        t.gravity = Gravity.CENTER
        box.addView(t, LinearLayout.LayoutParams(MP, WC))
        val why = ctx.label(videoFailReason(what, extra), 12f, 0xCCFFFFFF.toInt())
        why.gravity = Gravity.CENTER
        why.setLineSpacing(0f, 1.1f)
        val wlp = LinearLayout.LayoutParams(MP, WC)
        wlp.topMargin = ctx.dp(6)
        box.addView(why, wlp)
        val b = ctx.button(tr("Başka uygulamada aç"), C.VIOLET, Color.WHITE)
        b.setOnClickListener { openWith(ctx, media) }
        val blp = LinearLayout.LayoutParams(MP, WC)
        blp.topMargin = ctx.dp(12)
        box.addView(b, blp)
        val flp = FrameLayout.LayoutParams(MP, WC, Gravity.CENTER)
        flp.setMargins(ctx.dp(24), 0, ctx.dp(24), ctx.dp(40))
        addView(box, flp)
        failBox = box
    }

    fun togglePlay() {
        if (!media.isVideo) return
        if (failed) {
            openWith(context, media)
            return
        }
        val v = video
        if (v == null) startVideo() else v.toggle()
        refreshCtrl()
    }

    // ---- Canlı / Hareketli fotoğraf ----

    private fun detectLive() {
        if (liveChecked || released) return
        liveChecked = true
        LiveBridge.detect(context, media) { src ->
            if (src == null || released) return@detect
            live = src
            val ov = LiveOverlay(this, 1)
            liveOv = ov
            val pill = livePill(context, media.companion != null)
            livePillView = pill
            ov.onState = { on -> livePillOn(pill, on) }
            ov.onBroken = {
                LiveBridge.markBroken(media)
                live = null
                pill.visibility = View.GONE
            }
            pill.setOnClickListener { ov.toggle(src, Prefs.muted) }
            val plp = LinearLayout.LayoutParams(WC, WC)
            plp.bottomMargin = context.dp(6)
            tags.addView(pill, 0, plp)
            if (Prefs.liveAuto) ov.play(src, Prefs.muted)
        }
    }

    fun pauseVideo() {
        video?.pause()
        liveOv?.pause()
    }

    fun resumeVideo() {
        video?.resume()
        liveOv?.resume()
    }

    fun stopVideo() {
        liveOv?.stop()
        removeCallbacks(tickRun)
        val v = video ?: return
        v.release()
        removeView(v)
        video = null
    }

    fun release() {
        released = true
        stopVideo()
        clearImg(image)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tickRun)
        super.onDetachedFromWindow()
    }
}
