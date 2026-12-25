package com.swipeclean.app

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Tam ekran fotoğraf / GIF görüntüleyici: çift dokunuşla ve iki parmakla yakınlaştırma. */
class ViewerActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private var bar: View? = null
    private var hint: TextView? = null
    private var livePill: View? = null
    private var live: LiveOverlay? = null
    private val hideHint = Runnable { hint?.animate()?.alpha(0f)?.setDuration(300)?.start() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Prefs.init(this)
        Repo.init(this)
        C.set(true)
        window.decorView
        window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(0, mask)

        val id = intent.getLongExtra("id", -1L)
        val m = Repo.items.firstOrNull { it.id == id } ?: Repo.trash.firstOrNull { it.id == id }
        if (m == null) {
            finish()
            return
        }

        val root = FrameLayout(this)
        val zoom = ZoomImageView(this)
        root.addView(zoom, FrameLayout.LayoutParams(MP, MP))
        try {
            Preview.loadLarge(zoom, m) { showUnreadable(root, m) }
        } catch (e: Exception) {
            showUnreadable(root, m)
        }

        // üst çubuk
        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.setPadding(dp(6), dp(6), dp(6), dp(18))
        val g = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xCC000000.toInt(), 0x00000000))
        top.background = g
        val back = iconBtn(Ico.BACK, tr("Geri"), Color.WHITE)
        back.setOnClickListener { finish() }
        top.addView(back, lp(dp(48), dp(48)))
        val name = label(m.name + "  ·  " + fmtSize(this, m.size), 14f, Color.WHITE, true)
        name.maxLines = 1
        name.ellipsize = TextUtils.TruncateAt.MIDDLE
        top.addView(name, lp(0, WC, l = 4, weight = 1f))
        val share = iconBtn(Ico.SHARE, tr("Paylaş"), Color.WHITE)
        share.setOnClickListener { shareMedia(this, m) }
        top.addView(share, lp(dp(48), dp(48)))
        val open = iconBtn(Ico.OPEN, tr("Başka uygulamada aç"), Color.WHITE)
        open.setOnClickListener { openWith(this, m) }
        top.addView(open, lp(dp(48), dp(48)))
        root.addView(top, FrameLayout.LayoutParams(MP, WC, Gravity.TOP))
        bar = top

        // canlı / hareketli fotoğraf: rozete dokununca video fotoğrafın üstünde oynar
        val liveOv = LiveOverlay(root, 1)
        liveOv.onState = { on -> livePill?.let { livePillOn(it, on) } }
        liveOv.onBroken = {
            LiveBridge.markBroken(m)
            livePill?.visibility = View.GONE
        }
        LiveBridge.detect(this, m) { src ->
            if (src == null || isFinishing || isDestroyed) return@detect
            val pill = livePill(this, m.companion != null)
            livePill = pill
            pill.setOnClickListener { liveOv.toggle(src, Prefs.muted) }
            val plp = FrameLayout.LayoutParams(WC, WC, Gravity.TOP or Gravity.START)
            plp.setMargins(dp(14), dp(76), 0, 0)
            root.addView(pill, plp)
        }
        live = liveOv

        zoom.onTap = {
            val b2 = bar
            if (b2 != null) {
                val show = b2.visibility != View.VISIBLE
                b2.visibility = if (show) View.VISIBLE else View.GONE
            }
        }

        // ilk açılışta kısa ipucu
        val h = label(tr("Çift dokun: yakınlaştır  ·  İki parmakla büyüt"), 13f, Color.WHITE, true)
        h.setPadding(dp(16), dp(10), dp(16), dp(10))
        h.background = rr(0xAA000000.toInt(), dpf(20f))
        val hl = FrameLayout.LayoutParams(WC, WC, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        hl.bottomMargin = dp(36)
        root.addView(h, hl)
        hint = h
        ui.postDelayed(hideHint, 3500)

        setContentView(root)
    }

    /** Hiçbir yolla açılamayan resim: siyah ekran yerine açıklama ve "başka uygulamada aç". */
    private fun showUnreadable(root: FrameLayout, m: Media) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER_HORIZONTAL
        box.setPadding(dp(20), dp(20), dp(20), dp(20))
        box.background = rr(0xE6101420.toInt(), dpf(22f))
        val t = label(tr("Bu dosya uygulama içinde açılamadı"), 16f, Color.WHITE, true)
        t.gravity = Gravity.CENTER
        box.addView(t, lp(MP, WC))
        val why = label(
            trf("Biçim (%s) bu telefonda desteklenmiyor ya da dosya bozuk olabilir.", Preview.formatLabel(m)),
            13f, 0xCCFFFFFF.toInt()
        )
        why.gravity = Gravity.CENTER
        box.addView(why, lp(MP, WC, t = 8))
        val b = button(tr("Başka uygulamada aç"), C.VIOLET, Color.WHITE)
        b.setOnClickListener { openWith(this, m) }
        box.addView(b, lp(MP, WC, t = 14))
        root.addView(box, FrameLayout.LayoutParams(MP, WC, Gravity.CENTER).also { it.setMargins(dp(24), 0, dp(24), 0) })
    }

    override fun onPause() {
        live?.pause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        live?.resume()
    }

    override fun onDestroy() {
        ui.removeCallbacks(hideHint)
        live?.stop()
        super.onDestroy()
    }
}
