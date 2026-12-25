package com.swipeclean.app

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

/** "İstatistik" sekmesi: gerçek depolama verileri, kazanılan alan (tahmini ve gerçek ayrı), günlük hedef ve temizleme geçmişi. */
class StatsTab(private val a: MainActivity) {

    private fun kv(k: String, v: String, valueColor: Int = C.TEXT): LinearLayout {
        val r = LinearLayout(a)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.addView(a.label(k, 14f, C.TEXT2), a.lp(0, WC, weight = 1f))
        val vv = a.label(v, 15f, valueColor, true)
        vv.gravity = Gravity.END
        r.addView(vv, a.lp(WC, WC, l = 12))
        return r
    }

    fun build(col: LinearLayout) {
        col.addView(a.header(tr("İstatistik"), tr("Telefonundan okunan gerçek veriler")), a.lp(MP, WC))

        // ---- depolama ----
        val total = totalBytes()
        val free = freeBytes()
        val used = maxOf(0L, total - free)
        val st = a.cardBox(18)
        st.addView(a.label(tr("Telefon belleği"), 16f, C.TEXT, true), a.lp(MP, WC))
        val m = Meter(a)
        m.value = if (total > 0L) used.toFloat() / total else 0f
        m.fill = if (total > 0L && free < total / 10) C.ROSE else C.VIOLET
        st.addView(m, a.lp(MP, a.dp(10), t = 14))
        st.addView(kv(tr("Boş alan"), fmtSize(a, free), C.ink(C.GREEN)), a.lp(MP, WC, t = 14))
        st.addView(kv(tr("Kullanılan"), fmtSize(a, used)), a.lp(MP, WC, t = 8))
        st.addView(kv(tr("Toplam"), fmtSize(a, total)), a.lp(MP, WC, t = 8))
        col.addView(st, a.lp(MP, WC, t = 12))

        // ---- galeri ----
        var photos = 0
        var videos = 0
        var bytes = 0L
        for (x in Repo.items) {
            if (x.isVideo) videos++ else photos++
            bytes += x.size
        }
        col.addView(a.sectionTitle(tr("Galeri")), a.lp(MP, WC, t = 24, b = 8))
        val g1 = LinearLayout(a)
        g1.orientation = LinearLayout.HORIZONTAL
        g1.addView(GoalUi.tile(a, fmtNum(photos), tr("Fotoğraf"), C.TEXT), a.lp(0, WC, weight = 1f))
        g1.addView(GoalUi.tile(a, fmtNum(videos), tr("Video"), C.TEXT), a.lp(0, WC, l = 10, weight = 1f))
        val g2 = LinearLayout(a)
        g2.orientation = LinearLayout.HORIZONTAL
        g2.addView(GoalUi.tile(a, fmtSize(a, bytes), tr("Galeri boyutu"), C.TEXT), a.lp(0, WC, weight = 1f))
        g2.addView(
            GoalUi.tile(a, fmtNum(Repo.stagedCount), trf("Silinecek dosya (≈ %s)", fmtSize(a, Repo.stagedBytes)), C.ink(C.ROSE)),
            a.lp(0, WC, l = 10, weight = 1f)
        )
        col.addView(g1, a.lp(MP, WC))
        col.addView(g2, a.lp(MP, WC, t = 10))

        // ---- kazanılan alan: tahmini ile gerçek ayrı tutulur ----
        col.addView(a.sectionTitle(tr("Kazanılan alan")), a.lp(MP, WC, t = 24, b = 8))
        val fr = a.cardBox(18)
        fr.addView(kv(tr("Tahmini (silinen dosya boyutları)"), fmtBytes(a, Prefs.freed)), a.lp(MP, WC))
        fr.addView(kv(tr("Gerçek (boş alanda ölçülen artış)"), fmtBytes(a, Prefs.freedMeasured), C.ink(C.GREEN)), a.lp(MP, WC, t = 10))
        val note = a.label(
            tr("İki değer ayrı tutulur, birbirine karıştırılmaz. Çöp kutusuna taşımak alan açmaz; alan, çöp kutusu boşalınca açılır. Ölçüm yaklaşıktır: telefon aynı anda başka şeyler yazıyorsa biraz sapabilir."),
            12f, C.TEXT2
        )
        note.setLineSpacing(0f, 1.15f)
        fr.addView(note, a.lp(MP, WC, t = 12))
        col.addView(fr, a.lp(MP, WC))

        // ---- günlük hedef ----
        col.addView(a.sectionTitle(tr("Günlük hedef")), a.lp(MP, WC, t = 24, b = 8))
        if (Prefs.goal <= 0) {
            col.addView(GoalUi.homeCard(a) { a.openGoal() }, a.lp(MP, WC))
        } else {
            col.addView(GoalUi.homeCard(a) { a.openGoal() }, a.lp(MP, WC))
            col.addView(GoalUi.statGrid(a), a.lp(MP, WC, t = 10))
            val cal = a.cardBox(14)
            cal.addView(GoalUi.calendar(a), a.lp(MP, WC))
            col.addView(cal, a.lp(MP, WC, t = 10))
        }

        // ---- geçmiş ----
        col.addView(a.sectionTitle(tr("Temizleme geçmişi")), a.lp(MP, WC, t = 24, b = 8))
        val hist = Repo.history(15)
        if (hist.isEmpty()) {
            val e = a.cardBox(18)
            e.addView(a.label(tr("Henüz bir temizlik yapmadın. Sildiğin, çöpe attığın ya da geri yüklediğin dosyalar burada listelenir."), 13f, C.TEXT2), a.lp(MP, WC))
            col.addView(e, a.lp(MP, WC))
        } else {
            for (h in hist) col.addView(histRow(h), a.lp(MP, WC, b = 8))
        }
    }

    private fun histRow(h: HistRec): View {
        val title = when (h.op) {
            "trash" -> tr("Çöp kutusuna taşındı")
            "delete" -> tr("Kalıcı olarak silindi")
            "restore" -> tr("Geri yüklendi")
            "junk" -> tr("Gereksiz dosyalar silindi")
            "cache" -> tr("Önbellek temizlendi")
            else -> tr("İşlem")
        }
        val sb = StringBuilder()
        sb.append(fmtDate(h.t)).append(" · ").append(trf("%s dosya", fmtNum(h.n)))
        when (h.op) {
            "trash" -> sb.append(" · ").append(fmtBytes(a, h.exp)).append(tr(" (alan henüz açılmadı)"))
            "delete", "junk", "cache" -> {
                sb.append(tr(" · beklenen ")).append(fmtBytes(a, h.exp))
                sb.append(tr(" · ölçülen ")).append(fmtBytes(a, h.real))
            }
            "restore" -> sb.append(" · ").append(fmtBytes(a, h.exp))
        }
        val box = a.cardBox(14)
        box.addView(a.label(title, 15f, C.TEXT, true), a.lp(MP, WC))
        val s = a.label(sb.toString(), 12f, C.TEXT2)
        s.setLineSpacing(0f, 1.1f)
        box.addView(s, a.lp(MP, WC, t = 4))
        box.contentDescription = title + ", " + sb.toString()
        return box
    }
}
