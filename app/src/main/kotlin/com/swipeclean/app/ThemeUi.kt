package com.swipeclean.app

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Tema ekranında üstte duran küçük örnek uygulama ekranı. Renkleri GLOBAL temadan değil, düzenlenen
 * [ThemeSpec]'ten alır; böylece daha "Uygula"ya basmadan sonucu görürsün.
 */
class ThemePreview(ctx: Context) : FrameLayout(ctx) {
    init {
        contentDescription = tr("Tema önizlemesi")
    }

    fun show(spec: ThemeSpec) {
        removeAllViews()
        val c = context
        val r = ThemeResolve.resolve(spec)
        background = fillDrawable(spec.bg, c.dpf(20f))

        val col = LinearLayout(c)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(c.dp(14), c.dp(12), c.dp(14), c.dp(14))
        addView(col, LayoutParams(MP, WC))

        val head = LinearLayout(c)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(c.label("Swipe Clean", 15f, r.text, true), c.lp(0, WC, weight = 1f))
        val chip = c.label(tr("Ayarlar"), 11f, r.text2, true)
        chip.setPadding(c.dp(10), c.dp(5), c.dp(10), c.dp(5))
        chip.background = solidShape(r.surface2, c.dpf(12f))
        head.addView(chip, c.lp(WC, WC))
        col.addView(head, c.lp(MP, WC))

        val card = LinearLayout(c)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(c.dp(12), c.dp(10), c.dp(12), c.dp(12))
        card.background = fillDrawable(spec.card, c.dpf(16f))
        card.addView(c.label(tr("Bu ay: 124 dosya"), 14f, r.text, true), c.lp(MP, WC))
        card.addView(c.label(tr("Silince 1,2 GB yer açılır"), 12f, r.text2), c.lp(MP, WC, t = 3))
        val pills = LinearLayout(c)
        pills.orientation = LinearLayout.HORIZONTAL
        pills.addView(pill(c, tr("Sakla"), spec.green, r.inkOnGreen), c.lp(0, WC, weight = 1f))
        pills.addView(pill(c, tr("Sil"), r.roseD, Color.WHITE), c.lp(0, WC, l = 6, weight = 1f))
        pills.addView(pill(c, tr("Sonra"), spec.amber, r.inkOnAmber), c.lp(0, WC, l = 6, weight = 1f))
        card.addView(pills, c.lp(MP, WC, t = 9))
        col.addView(card, c.lp(MP, WC, t = 10))

        val btn = c.label(tr("Temizle"), 14f, r.onAccent, true)
        btn.gravity = Gravity.CENTER
        btn.setPadding(c.dp(16), c.dp(11), c.dp(16), c.dp(11))
        btn.background = fillDrawable(spec.accent, c.dpf(22f))
        col.addView(btn, c.lp(MP, WC, t = 10))
    }

    private fun pill(c: Context, text: String, bg: Int, fg: Int): TextView {
        val t = c.label(text, 12f, fg, true)
        t.gravity = Gravity.CENTER
        t.setPadding(c.dp(6), c.dp(6), c.dp(6), c.dp(6))
        t.background = solidShape(bg, c.dpf(12f))
        return t
    }
}

/** Geçiş yönü adları (0..7), [Fill.dir] sırasıyla. */
fun dirName(i: Int): String = when (i) {
    0 -> tr("Yukarıdan aşağı")
    1 -> tr("Aşağıdan yukarı")
    2 -> tr("Soldan sağa")
    3 -> tr("Sağdan sola")
    4 -> tr("Sol üstten sağ alta")
    5 -> tr("Sağ üstten sol alta")
    6 -> tr("Sol alttan sağ üste")
    else -> tr("Sağ alttan sol üste")
}

/** Düz bir renkten, ona yakın ama gözle görülür ikinci bir renk üretir (geçişe geçerken başlangıç). */
fun deriveSecond(c: Int): Int {
    val h = Col.toHsv(c)
    val v = h[2]
    val nv = if (v < 0.35f) v + 0.22f else if (v > 0.8f) v - 0.18f else v
    val ns = if (h[1] < 0.08f) 0.35f else h[1]
    return Col.fromHsv(h[0] + 40f, ns, nv)
}
