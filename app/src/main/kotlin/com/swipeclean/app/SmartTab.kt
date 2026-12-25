package com.swipeclean.app

import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/** "Akıllı" sekmesi: analiz, öneri kategorileri, boyut/yaş filtreleri ve telefon temizliği. */
class SmartTab(private val a: MainActivity) {
    private var meter: Meter? = null
    private var pctTv: TextView? = null

    /** Analiz sürerken yüzdeyi, sekmeyi baştan kurmadan günceller. */
    fun onProgress(p: Int) {
        meter?.value = p / 100f
        pctTv?.text = "%" + p
    }

    private fun ran(): Boolean = Insights.analysed > 0 || Insights.dupGroups.isNotEmpty()

    fun build(col: LinearLayout) {
        meter = null
        pctTv = null
        col.addView(a.header(tr("Akıllı temizlik"), tr("Öneriler telefonunda hesaplanır. Hiçbir dosya otomatik silinmez.")), a.lp(MP, WC))
        col.addView(analysisCard(), a.lp(MP, WC, t = 12))

        val needs = !ran()
        col.addView(a.sectionTitle(tr("Öneriler")), a.lp(MP, WC, t = 24, b = 4))
        col.addView(catRow(a, Cat.DUPS, Ico.SPARK, C.VIOLET, needs), a.lp(MP, WC, t = 8))
        col.addView(catRow(a, Cat.DUPVID, Ico.SPARK, C.BLUE, needs), a.lp(MP, WC, t = 8))
        col.addView(catRow(a, Cat.SIMILAR, Ico.SPARK, C.PINK, needs), a.lp(MP, WC, t = 8))
        col.addView(catRow(a, Cat.BLUR, Ico.SPARK, C.AMBER, needs), a.lp(MP, WC, t = 8))
        col.addView(catRow(a, Cat.BLANK, Ico.SPARK, C.GREEN, needs), a.lp(MP, WC, t = 8))

        col.addView(a.sectionTitle(tr("Boyut ve yaş")), a.lp(MP, WC, t = 26, b = 4))
        col.addView(catRow(a, Cat.BIG, Ico.CHART, C.VIOLET), a.lp(MP, WC, t = 8))
        col.addView(catRow(a, Cat.BIGVID, Ico.CHART, C.BLUE), a.lp(MP, WC, t = 8))
        col.addView(catRow(a, Cat.LONGVID, Ico.CLOCK, C.PINK), a.lp(MP, WC, t = 8))
        col.addView(catRow(a, Cat.OLD, Ico.CLOCK, C.AMBER), a.lp(MP, WC, t = 8))
        col.addView(catRow(a, Cat.LOWRES, Ico.INFO, C.GREEN), a.lp(MP, WC, t = 8))

        col.addView(a.sectionTitle(tr("Telefon")), a.lp(MP, WC, t = 26, b = 4))
        col.addView(
            a.listRow(
                Ico.PHONE, C.GREEN, tr("Telefon temizliği"),
                tr("Önbellek, geçici ve yarım kalmış dosyalar, eski kurulum dosyaları. Silmeden önce sen seçersin."), null
            ) { a.startActivity(Intent(a, CleanerActivity::class.java)) },
            a.lp(MP, WC, t = 8)
        )
    }

    private fun analysisCard(): LinearLayout {
        val box = a.cardBox(18)
        val head = LinearLayout(a)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val badge = IconView(a, Ico.SPARK, C.ink(C.VIOLET))
        badge.setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10))
        badge.background = circle((C.VIOLET and 0x00FFFFFF) or 0x26000000)
        head.addView(badge, a.lp(a.dp(44), a.dp(44)))
        val title = if (Analyzer.running) tr("Analiz sürüyor…") else tr("Akıllı analiz")
        head.addView(a.label(title, 18f, C.TEXT, true), a.lp(0, WC, l = 12, weight = 1f))
        box.addView(head, a.lp(MP, WC))

        if (Analyzer.running) {
            val d = a.label(tr("Uygulamayı açık tut. İstersen durdurabilirsin; o ana kadar bulunanlar kaydedilir."), 13f, C.TEXT2)
            d.setLineSpacing(0f, 1.15f)
            box.addView(d, a.lp(MP, WC, t = 12))
            val row = LinearLayout(a)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            val m = Meter(a)
            m.value = Analyzer.percent / 100f
            row.addView(m, a.lp(0, a.dp(8), weight = 1f))
            val p = a.label("%" + Analyzer.percent, 14f, C.TEXT, true)
            row.addView(p, a.lp(WC, WC, l = 12))
            box.addView(row, a.lp(MP, WC, t = 14))
            meter = m
            pctTv = p
            val stop = a.button(tr("Durdur"), C.SURFACE2, C.TEXT)
            stop.setOnClickListener {
                Analyzer.cancel()
                a.toast(tr("Durduruluyor…"))
            }
            box.addView(stop, a.lp(MP, WC, t = 14))
        } else if (!ran()) {
            val d = a.label(
                tr("Yinelenen, benzer, bulanık ve boş fotoğrafları; yinelenen videoları bulur. Telefonunda çalışır, internet gerekmez. Büyük galerilerde birkaç dakika sürebilir."),
                13f, C.TEXT2
            )
            d.setLineSpacing(0f, 1.15f)
            box.addView(d, a.lp(MP, WC, t = 12))
            val go = a.button(tr("Analizi başlat"), C.VIOLET, Color.WHITE)
            go.setOnClickListener { startAnalysis() }
            box.addView(go, a.lp(MP, WC, t = 14))
        } else {
            val d = a.label(
                trf("%s fotoğraf analiz edildi. Yeni fotoğraf çektiysen yeniden tara; sadece yeniler işlenir.", fmtNum(Insights.analysed)),
                13f, C.TEXT2
            )
            d.setLineSpacing(0f, 1.15f)
            box.addView(d, a.lp(MP, WC, t = 12))
            val go = a.button(tr("Yeni dosyaları tara"), C.SURFACE2, C.TEXT)
            go.setOnClickListener { startAnalysis() }
            box.addView(go, a.lp(MP, WC, t = 14))
        }
        return box
    }

    private fun startAnalysis() {
        if (Repo.items.isEmpty()) {
            a.toast(tr("Önce galerinin yüklenmesini bekle"))
            return
        }
        Analyzer.start()
        a.rerender()
    }
}
