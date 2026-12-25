package com.swipeclean.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

/** Ayarlar penceresi. Her değişiklik anında kaydedilir. */
object SettingsUi {
    fun toggleRow(ctx: Context, title: String, desc: String?, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val row = LinearLayout(ctx)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = ctx.dp(56)
        row.setPadding(0, ctx.dp(6), 0, ctx.dp(6))
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        col.addView(ctx.label(title, 15f, C.TEXT, true), ctx.lp(MP, WC))
        if (desc != null) col.addView(ctx.label(desc, 12f, C.TEXT2), ctx.lp(MP, WC, t = 2))
        row.addView(col, ctx.lp(0, WC, weight = 1f))

        val sw = Switch(ctx)
        sw.isChecked = checked
        sw.isClickable = false
        sw.isFocusable = false
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        sw.thumbTintList = ColorStateList(states, intArrayOf(Color.WHITE, C.TEXT2))
        sw.trackTintList = ColorStateList(states, intArrayOf(C.VIOLET, C.SURFACE2))
        row.addView(sw, ctx.lp(WC, WC, l = 12))

        row.isClickable = true
        row.isFocusable = true
        row.contentDescription = title + if (desc != null) ". $desc" else ""
        row.setOnClickListener {
            sw.toggle()
            onChange(sw.isChecked)
        }
        return row
    }

    fun chipRow(a: Activity, labels: List<String>, selected: Int, onPick: (Int) -> Unit): View {
        val row = LinearLayout(a)
        row.orientation = LinearLayout.HORIZONTAL
        val chips = ArrayList<TextView>()
        for (i in labels.indices) {
            val c = a.chip(labels[i], i == selected)
            c.setOnClickListener {
                for (j in chips.indices) a.styleChip(chips[j], j == i)
                onPick(i)
            }
            chips.add(c)
            row.addView(c, a.lp(0, WC, r = if (i < labels.size - 1) 8 else 0, weight = 1f))
        }
        return row
    }

    private fun version(a: Activity): String = try {
        a.packageManager.getPackageInfo(a.packageName, 0).versionName ?: ""
    } catch (e: Exception) {
        ""
    }

    /** [onReset]: "her şeyi sıfırla" bitince çağrılır (ekran yeniden kurulmalı). */
    fun show(a: Activity, onReset: () -> Unit) {
        val s = Sheet(a)
        s.title(tr("Ayarlar"))

        s.add(a.sectionTitle(tr("Dil")), 18)
        s.add(chipRow(a, listOf(tr("Sistem"), "Türkçe", "English"), Prefs.lang) { i ->
            Prefs.lang = i
            s.dismiss()
            a.recreate()
        }, 10)

        s.add(a.sectionTitle(tr("Görünüm")), 22)
        val customOn = Theme.spec() != null
        s.add(chipRow(a, listOf(tr("Sistem"), tr("Açık"), tr("Koyu"), tr("Özel")), if (customOn) 3 else Prefs.theme) { i ->
            s.dismiss()
            if (i == 3) {
                a.startActivity(Intent(a, ThemeActivity::class.java))
            } else {
                Prefs.theme = i
                Prefs.themeSpec = ""
                a.recreate()
            }
        }, 10)
        s.text(
            if (customOn) tr("Özel temandaki renkleri değiştirmek için \"Özel\"e tekrar dokun.")
            else tr("\"Özel\": renkleri kendin seç. Düz ya da geçişli yapabilirsin."),
            C.TEXT2, 12f
        )

        s.add(a.sectionTitle(tr("Kaydırma")), 22)
        s.add(chipRow(a, listOf(tr("Yukarı: Favori"), tr("Yukarı: Sonra bak")), if (Prefs.upFav) 0 else 1) { i ->
            Prefs.upFav = (i == 0)
        }, 10)
        s.add(
            toggleRow(a, tr("Yönleri ters çevir"), tr("Kapalıyken: sola kaydır = sil listesine, sağa = sakla"), Prefs.swapped) { Prefs.swapped = it },
            8
        )

        s.add(a.sectionTitle(tr("Videolar")), 18)
        s.add(toggleRow(a, tr("Videolar kendiliğinden oynasın"), tr("Kapalıyken karta dokunarak başlatırsın"), Prefs.autoplay) { Prefs.autoplay = it }, 4)
        s.add(toggleRow(a, tr("Sessiz başlasın"), tr("Her videoda ses simgesinden açabilirsin"), Prefs.muted) { Prefs.muted = it }, 0)

        s.add(a.sectionTitle(tr("Canlı fotoğraflar")), 18)
        s.add(
            toggleRow(
                a, tr("Canlı fotoğraflar kendiliğinden oynasın"),
                tr("Kart açılınca bir kez, sessiz oynar. Kapalıyken CANLI rozetine dokunarak oynatırsın"),
                Prefs.liveAuto
            ) { Prefs.liveAuto = it },
            4
        )
        s.add(
            toggleRow(
                a, tr("Eşli dosyaları tek fotoğraf say"),
                tr("iPhone'dan gelen fotoğraf + kısa .MOV çiftini tek Canlı Fotoğraf yapar; silince ikisi birlikte gider"),
                Prefs.livePairs
            ) {
                Prefs.livePairs = it
                Repo.dirty = true
            },
            0
        )

        s.add(a.sectionTitle(tr("Veriler")), 18)
        s.button(tr("Her şeyi sıfırla"), C.SURFACE2, C.ink(C.ROSE)) {
            if (Analyzer.running) {
                a.toast(tr("Akıllı analiz çalışıyor. Önce bitmesini bekle ya da durdur."))
            } else {
                confirmDialog(
                    a, tr("Her şey sıfırlansın mı?"),
                    tr("Sakla / sil / sonra bak kararların, favorilerin, akıllı analiz sonuçların, günlük hedefin, serin ve geçmişin silinir. Telefondaki fotoğraf ve videolarına DOKUNULMAZ."),
                    tr("Evet, sıfırla"), C.ROSE_D, Color.WHITE
                ) {
                    s.dismiss()
                    Repo.resetAll { onReset() }
                }
            }
        }

        val priv = s.text(
            tr("Gizlilik: Bu uygulamada reklam, izleme ya da analiz kodu yoktur. Hiçbir dosya senin onayın olmadan silinmez, paylaşılmaz veya yüklenmez. Bu sürümde uygulamanın internet izni bile yoktur; her şey telefonunda çalışır."),
            C.TEXT2, 12f
        )
        priv.setPadding(0, a.dp(6), 0, 0)
        val v = version(a)
        if (v.isNotEmpty()) s.text(trf("Sürüm %s", v), C.TEXT2, 12f)
        s.show()
    }
}
