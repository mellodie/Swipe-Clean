package com.swipeclean.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * İki iş yapar:
 *  - "Silinecekler" (varsayılan): sola kaydırılan dosyaların son kontrol ekranı. Silme buradan, Android'in onayıyla yapılır.
 *  - "Çöp kutusu" (mode=trash): çöpe taşınan dosyaları geri yükle veya kalıcı sil.
 */
class ReviewActivity : Activity() {
    private var trashMode = false
    private var list: List<Media> = emptyList()

    /** Silinecekler modunda: işaretliler SEÇİLMEMİŞ olanlardır. Çöp modunda: işaretliler seçili olanlardır. */
    private val marks = HashSet<Long>()
    private var loading = false
    private var ready = false

    private lateinit var root: FrameLayout
    private lateinit var grid: GridView
    private lateinit var titleTv: TextView
    private lateinit var subTv: TextView
    private lateinit var allBtn: TextView
    private lateinit var emptyBox: LinearLayout
    private lateinit var emptyTv: TextView
    private lateinit var bottom: LinearLayout
    private lateinit var summaryTv: TextView
    private lateinit var estimateTv: TextView
    private lateinit var btnA: TextView
    private lateinit var btnB: TextView
    private lateinit var deleter: Deleter
    private var overlay: View? = null
    private val adapter = Cells()

    private var themeStamp = ""

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Prefs.init(this)
        Repo.init(this)
        Theme.apply(this)
        themeStamp = Theme.stamp(this)
        trashMode = intent.getStringExtra("mode") == "trash"
        deleter = Deleter(this, { op, done -> onChunk(op, done) }, { res -> onFinished(res) })
        buildUi()
        ready = true
        reload()
    }

    // ---------- seçim ----------

    private fun isSel(id: Long): Boolean = if (trashMode) marks.contains(id) else !marks.contains(id)

    private fun toggle(id: Long) {
        if (!marks.add(id)) marks.remove(id)
    }

    private fun selectAll() {
        if (trashMode) for (m in list) marks.add(m.id) else marks.clear()
    }

    private fun clearSel() {
        if (trashMode) marks.clear() else for (m in list) marks.add(m.id)
    }

    private fun selected(): List<Media> = list.filter { isSel(it.id) }

    // ---------- arayüz ----------

    private fun buildUi() {
        root = FrameLayout(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        root.addView(col, FrameLayout.LayoutParams(MP, MP))

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(6), dp(4), dp(8), dp(4))
        val back = iconBtn(Ico.BACK, tr("Geri"))
        back.setOnClickListener { finish() }
        bar.addView(back, lp(dp(48), dp(48)))
        val titles = LinearLayout(this)
        titles.orientation = LinearLayout.VERTICAL
        titleTv = label("", 19f, C.TEXT, true)
        subTv = label("", 13f, C.TEXT2)
        titles.addView(titleTv, lp(MP, WC))
        titles.addView(subTv, lp(MP, WC, t = 3))
        bar.addView(titles, lp(0, WC, l = 4, weight = 1f))
        allBtn = label("", 14f, C.ink(C.VIOLET), true)
        allBtn.setPadding(dp(12), dp(14), dp(12), dp(14))
        allBtn.isClickable = true
        allBtn.press()
        allBtn.setOnClickListener {
            if (selected().size == list.size) clearSel() else selectAll()
            render()
        }
        bar.addView(allBtn, lp(WC, WC))
        col.addView(bar, lp(MP, WC))

        val hint = label(
            if (trashMode) tr("Dokun: seç  ·  Uzun bas: büyüt. Çöpteki dosyalar 30 gün sonra kendiliğinden silinir.")
            else tr("Dokun: seç / bırak  ·  Uzun bas: büyüt. Seçili olanlar silinir, diğerleri listede kalır."),
            12f, C.TEXT2
        )
        col.addView(hint, lp(MP, WC, l = 16, r = 16, b = 8))

        grid = GridView(this)
        grid.numColumns = 3
        grid.horizontalSpacing = dp(6)
        grid.verticalSpacing = dp(6)
        grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.setPadding(dp(10), 0, dp(10), dp(10))
        grid.clipToPadding = false
        grid.selector = ColorDrawable(Color.TRANSPARENT)
        grid.adapter = adapter

        emptyBox = LinearLayout(this)
        emptyBox.orientation = LinearLayout.VERTICAL
        emptyBox.gravity = Gravity.CENTER
        emptyBox.setPadding(dp(32), dp(32), dp(32), dp(32))
        emptyTv = label("", 16f, C.TEXT2)
        emptyTv.gravity = Gravity.CENTER
        emptyTv.setLineSpacing(0f, 1.15f)
        emptyBox.addView(emptyTv, lp(MP, WC))

        val body = FrameLayout(this)
        body.addView(grid, FrameLayout.LayoutParams(MP, MP))
        body.addView(emptyBox, FrameLayout.LayoutParams(MP, MP))
        col.addView(body, lp(MP, 0, weight = 1f))

        bottom = LinearLayout(this)
        bottom.orientation = LinearLayout.VERTICAL
        bottom.setPadding(dp(16), dp(12), dp(16), dp(14))
        bottom.setBackgroundColor(C.CARD)
        summaryTv = label("", 15f, C.TEXT, true)
        estimateTv = label("", 12f, C.TEXT2)
        bottom.addView(summaryTv, lp(MP, WC))
        bottom.addView(estimateTv, lp(MP, WC, t = 3))
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        btnA = button(if (trashMode) tr("Geri yükle") else tr("Listeden çıkar"), C.SURFACE2, C.TEXT)
        btnB = button(if (trashMode) tr("Kalıcı sil") else tr("Sil…"), C.ROSE_D, Color.WHITE)
        btnA.setOnClickListener { if (trashMode) restoreSelected() else keepSelected() }
        btnB.setOnClickListener { if (trashMode) deleteFromTrash() else askDelete() }
        row.addView(btnA, lp(0, WC, weight = 1f))
        row.addView(btnB, lp(0, WC, l = 10, weight = 1f))
        bottom.addView(row, lp(MP, WC, t = 12))
        col.addView(bottom, lp(MP, WC))

        setContentView(root)
    }

    private fun reload() {
        if (trashMode) {
            loading = true
            render()
            Repo.loadTrash {
                loading = false
                list = Repo.trash.sortedByDescending { it.size }
                if (ready) render()
            }
        } else {
            list = Repo.withState(ST_DELETE).sortedByDescending { it.size }
            render()
        }
    }

    private fun render() {
        val ids = HashSet<Long>()
        for (m in list) ids.add(m.id)
        marks.retainAll(ids)
        var total = 0L
        for (m in list) total += m.size
        titleTv.text = if (trashMode) tr("Çöp kutusu") else tr("Silinecekler")
        subTv.text = if (loading) tr("Okunuyor…") else trf("%s dosya  ·  %s", list.size.toString(), fmtSize(this, total))
        val empty = list.isEmpty()
        grid.visibility = if (empty) View.GONE else View.VISIBLE
        emptyBox.visibility = if (empty) View.VISIBLE else View.GONE
        emptyTv.text = when {
            loading -> tr("Çöp kutusu okunuyor…")
            trashMode -> tr("Çöp kutusu boş.")
            else -> tr("Silinecekler listesi boş.\nKaydırırken sola attığın dosyalar burada toplanır.")
        }
        bottom.visibility = if (empty) View.GONE else View.VISIBLE
        allBtn.visibility = if (empty) View.GONE else View.VISIBLE
        val sel = selected()
        allBtn.text = if (sel.size == list.size) tr("Seçimi kaldır") else tr("Tümünü seç")
        var sb = 0L
        for (m in sel) sb += m.size
        summaryTv.text = trf("Seçili: %s dosya  ·  %s", sel.size, fmtSize(this, sb))
        estimateTv.text = if (deleter.busy) tr("İşlem sürüyor. Dosyalar kontrol ediliyor, lütfen bekle…")
        else if (trashMode) trf("Kalıcı silersen yaklaşık %s yer açılır.", fmtSize(this, sb))
        else trf("Tahmini açılacak alan: %s (kalıcı silince hemen, çöpe taşırsan çöp boşalınca)", fmtSize(this, sb))
        val can = sel.isNotEmpty() && !deleter.busy
        btnA.alpha = if (can) 1f else 0.4f
        btnB.alpha = if (can) 1f else 0.4f
        adapter.notifyDataSetChanged()
    }

    // ---------- eylemler ----------

    private fun keepSelected() {
        val items = selected()
        if (items.isEmpty()) {
            toast(tr("Önce dosya seç"))
            return
        }
        for (m in items) Repo.setState(m, ST_KEEP)
        toast(trf("%s dosya listeden çıkarıldı, saklanacak", items.size.toString()))
        reload()
    }

    private fun askDelete() {
        val items = selected()
        if (items.isEmpty()) {
            toast(tr("Önce silinecek dosyaları seç"))
            return
        }
        if (deleter.busy) return
        var bytes = 0L
        for (m in items) bytes += m.size
        val s = Sheet(this)
        s.title(tr("Nasıl silinsin?"), trf("%s dosya  ·  %s", items.size.toString(), fmtSize(this, bytes)))
        s.add(
            choice(tr("Çöp kutusuna taşı"), tr("30 gün içinde geri alabilirsin. Alan, çöp boşalınca açılır."), C.VIOLET) {
                s.dismiss()
                run(Op.TRASH, items)
            }, 16
        )
        s.add(
            choice(tr("Kalıcı olarak sil"), tr("GERİ ALINAMAZ. Alan hemen açılır."), C.ROSE) {
                s.dismiss()
                confirmPermanent(items)
            }, 10
        )
        s.text(tr("Android, işlemden önce seni bir kez daha onaylamaya çağırır. Onaylamazsan hiçbir şey silinmez."), C.TEXT2, 13f)
        s.button(tr("Vazgeç"), C.SURFACE2, C.TEXT) { s.dismiss() }
        s.show()
    }

    private fun confirmPermanent(items: List<Media>) {
        var bytes = 0L
        for (m in items) bytes += m.size
        confirmDialog(
            this, tr("Kalıcı olarak silinsin mi?"),
            trf("%s dosya (%s) sonsuza kadar silinecek. Bu işlem geri alınamaz.", items.size.toString(), fmtSize(this, bytes)),
            tr("Evet, kalıcı sil"), C.ROSE_D, Color.WHITE
        ) { run(Op.DELETE, items) }
    }

    private fun restoreSelected() {
        val items = selected()
        if (items.isEmpty()) {
            toast(tr("Önce dosya seç"))
            return
        }
        run(Op.RESTORE, items)
    }

    private fun deleteFromTrash() {
        val items = selected()
        if (items.isEmpty()) {
            toast(tr("Önce dosya seç"))
            return
        }
        confirmPermanent(items)
    }

    private fun run(op: Op, items: List<Media>) {
        if (deleter.busy) return
        deleter.start(op, items)
        render()
    }

    private fun choice(title: String, desc: String, accent: Int, onClick: () -> Unit): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.setPadding(dp(16), dp(14), dp(16), dp(14))
        c.background = rr(C.SURFACE2, dpf(18f), C.ink(accent), dp(2))
        c.isClickable = true
        c.press()
        c.setOnClickListener { onClick() }
        c.addView(label(title, 16f, C.ink(accent), true), lp(MP, WC))
        c.addView(label(desc, 13f, C.TEXT2), lp(MP, WC, t = 4))
        return c
    }

    private fun onChunk(op: Op, done: List<Media>) {
        if (trashMode) {
            Repo.forgetTrash(done)
            if (op == Op.RESTORE) Repo.dirty = true
        } else {
            Repo.forget(done)
        }
    }

    private fun onFinished(res: DelResult) {
        val real = if (res.freeAfter >= 0L) maxOf(0L, res.freeAfter - res.freeBefore) else 0L
        // yalnızca KANITLANMIŞ işlemler geçmişe ve "kazanılan alan" toplamına yazılır
        if (res.done > 0) {
            val name = when (res.op) {
                Op.TRASH -> "trash"
                Op.DELETE -> "delete"
                Op.RESTORE -> "restore"
            }
            Repo.log(name, res.done, res.bytes, real)
            if (res.op == Op.DELETE) {
                Prefs.freed = Prefs.freed + res.bytes
                Prefs.freedMeasured = Prefs.freedMeasured + real
            }
        }
        // Her işlemden sonra galeri bir sonraki ekranda yeniden okunur: uygulamadaki liste gerçeğe uysun
        Repo.dirty = true
        if (isFinishing || isDestroyed) return
        reload()
        showResult(res, real)
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        if (!deleter.onResult(req, res)) super.onActivityResult(req, res, data)
    }

    private fun openMedia(m: Media) {
        if (m.isVideo) {
            openWith(this, m)
        } else {
            val i = Intent(this, ViewerActivity::class.java)
            i.putExtra("id", m.id)
            startActivity(i)
        }
    }

    // ---------- sonuç ekranı ----------

    private fun kv(k: String, v: String): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.addView(label(k, 13f, C.TEXT2), lp(0, WC, weight = 1f))
        val vv = label(v, 14f, C.TEXT, true)
        vv.gravity = Gravity.END
        r.addView(vv, lp(WC, WC, l = 12))
        return r
    }

    private fun hideOverlay() {
        val o = overlay ?: return
        root.removeView(o)
        overlay = null
    }

    private fun resultTitle(res: DelResult): String {
        val n = res.done
        return when (res.op) {
            Op.DELETE -> when {
                n > 0 -> trf("%d dosya kalıcı olarak silindi", n)
                res.problems > 0 -> tr("Silme doğrulanamadı")
                res.gone > 0 -> tr("Dosyalar zaten galeride yoktu")
                else -> tr("Hiçbir dosya silinmedi")
            }
            Op.TRASH -> when {
                n > 0 -> trf("%d dosya çöp kutusuna taşındı", n)
                res.problems > 0 -> tr("Çöpe taşıma doğrulanamadı")
                res.gone > 0 -> tr("Dosyalar zaten çöpteydi ya da yoktu")
                else -> tr("Hiçbir dosya taşınmadı")
            }
            Op.RESTORE -> when {
                n > 0 -> trf("%d dosya geri yüklendi", n)
                res.problems > 0 -> tr("Geri yükleme doğrulanamadı")
                else -> tr("Hiçbir dosya geri yüklenmedi")
            }
        }
    }

    /** Sonuç ekranındaki açıklama satırları: yalnızca gerçekten olan durumlar yazılır. */
    private fun resultNotes(res: DelResult): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>()
        val warn = C.ink(C.AMBER)
        if (res.cancelled) {
            out.add(Pair(tr("Android'in onay penceresinde izin vermedin; kalan dosyalara dokunulmadı."), warn))
        }
        if (res.stillThere > 0) {
            out.add(Pair(trf("%d dosya hâlâ galeride duruyor. Android onay verdi ama dosyayı kaldırmadı. Dosyalar listede duruyor; istersen tekrar dene.", res.stillThere), warn))
        }
        if (res.stillTrashed > 0) {
            val t = if (res.op == Op.RESTORE) trKey("%d dosya çöp kutusundan çıkmadı.") else trKey("%d dosya çöp kutusunda kaldı, kalıcı olarak silinmedi.")
            out.add(Pair(trf(t, res.stillTrashed), warn))
        }
        if (res.unsure > 0) {
            out.add(Pair(trf("%d dosya için emin olamadım: Android bu dosyaları bana göstermiyor. Silindiğinden emin olmadığım için listeden çıkarmadım. Galerini kontrol et.", res.unsure), warn))
            if (!res.full) {
                out.add(Pair(tr("Sebep: galeri erişimin kısıtlı. Ayarlar > İzinler > Fotoğraflar ve videolar > \"Tümüne izin ver\" seçeneğini aç."), warn))
            }
        }
        if (res.gone > 0) {
            out.add(Pair(trf("%d dosya zaten galeride yoktu (başka yerde silinmiş); listeden kaldırdım.", res.gone), C.TEXT2))
        }
        if (res.hidden > 0) {
            out.add(Pair(trf("%d dosya çöpe taşındı ama bu uygulamanın çöp kutusunda görünmüyor; telefonun kendi çöp kutusunda olabilir.", res.hidden), C.TEXT2))
        }
        if (res.direct > 0) {
            out.add(Pair(trf("%d dosyayı, Android onayı yetmediği için \"Tüm dosyalara erişim\" iznimle doğrudan işledim.", res.direct), C.TEXT2))
        }
        val err = res.error
        if (err != null) out.add(Pair(err, C.ink(C.ROSE)))
        return out
    }

    private fun resultDiag(res: DelResult): String {
        val sb = StringBuilder()
        sb.append(tr("Ayrıntı")).append(": ")
        sb.append(tr("galeri erişimi")).append(" = ").append(if (res.full) tr("tam") else tr("kısıtlı"))
        sb.append(" · ").append(tr("tüm dosyalar izni")).append(" = ").append(if (res.manager) tr("var") else tr("yok"))
        sb.append(" · ").append(tr("Android onayı")).append(" = ").append(res.answers)
        if (res.quick > 0) {
            sb.append(" · ").append(trf("%d onay, pencere görünmeden geldi", res.quick))
        }
        return sb.toString()
    }

    private fun showResult(res: DelResult, real: Long) {
        hideOverlay()
        val f = LinearLayout(this)
        f.orientation = LinearLayout.VERTICAL
        f.gravity = Gravity.CENTER
        f.background = C.bgDrawable()
        f.setPadding(dp(24), dp(24), dp(24), dp(24))
        f.isClickable = true

        val ok = res.done > 0 && res.problems == 0 && !res.cancelled && res.error == null
        val badge = IconView(this, if (ok) Ico.CHECK else Ico.INFO, if (ok) C.INK_ON_GREEN else C.INK_ON_AMBER)
        badge.setPadding(dp(22), dp(22), dp(22), dp(22))
        badge.background = circle(if (ok) C.GREEN else C.AMBER)
        f.addView(badge, lp(dp(88), dp(88)))

        val t = label(resultTitle(res), 22f, C.TEXT, true)
        t.gravity = Gravity.CENTER
        f.addView(t, lp(MP, WC, t = 20))

        if (res.done > 0) {
            val card = cardBox(14)
            when (res.op) {
                Op.DELETE -> {
                    card.addView(kv(tr("Beklenen kazanç (dosya boyutları)"), fmtBytes(this, res.bytes)), lp(MP, WC))
                    if (res.freeAfter >= 0L) {
                        card.addView(kv(tr("Gerçekten açılan alan (ölçülen)"), fmtBytes(this, real)), lp(MP, WC, t = 10))
                        card.addView(kv(tr("Boş alan: önce → sonra"), fmtSize(this, res.freeBefore) + " → " + fmtSize(this, res.freeAfter)), lp(MP, WC, t = 10))
                    }
                }
                Op.TRASH -> {
                    card.addView(kv(tr("Çöpe taşınan boyut"), fmtBytes(this, res.bytes)), lp(MP, WC))
                    card.addView(kv(tr("Şu an açılan alan"), "0 B"), lp(MP, WC, t = 10))
                }
                Op.RESTORE -> card.addView(kv(tr("Geri gelen boyut"), fmtBytes(this, res.bytes)), lp(MP, WC))
            }
            f.addView(card, lp(MP, WC, t = 18))
            val note = when (res.op) {
                Op.DELETE -> tr("“Beklenen” silinen dosyaların boyut toplamıdır. “Ölçülen” telefonun boş alanındaki gerçek artıştır; telefon aynı anda başka şeyler yazıyorsa biraz farklı çıkabilir.")
                Op.TRASH -> tr("Dosyalar çöp kutusunda duruyor, alan henüz açılmadı. Çöp kutusundan silince (ya da 30 gün dolunca) açılır.")
                Op.RESTORE -> tr("Dosyalar galeriye geri döndü.")
            }
            val n = label(note, 12f, C.TEXT2)
            n.setLineSpacing(0f, 1.15f)
            f.addView(n, lp(MP, WC, t = 12))
        }

        for (line in resultNotes(res)) {
            val l = label(line.first, 13f, line.second, true)
            l.setLineSpacing(0f, 1.1f)
            f.addView(l, lp(MP, WC, t = 12))
        }
        val dg = label(resultDiag(res), 11f, C.TEXT2)
        f.addView(dg, lp(MP, WC, t = 14))

        val okBtn = button(tr("Tamam"), C.VIOLET, Color.WHITE)
        okBtn.setOnClickListener {
            hideOverlay()
            if (!trashMode && list.isEmpty()) finish()
        }
        f.addView(okBtn, lp(MP, WC, t = 22))
        if (res.unsure > 0 && !res.full) {
            val sb = button(tr("İzin ayarlarını aç"), C.SURFACE2, C.TEXT)
            sb.setOnClickListener { Access.openSettings(this) }
            f.addView(sb, lp(MP, WC, t = 10))
        }
        if (res.op == Op.TRASH && res.done > 0) {
            val tb = button(tr("Çöp kutusunu aç"), C.SURFACE2, C.TEXT)
            tb.setOnClickListener {
                val i = Intent(this, ReviewActivity::class.java)
                i.putExtra("mode", "trash")
                startActivity(i)
            }
            f.addView(tb, lp(MP, WC, t = 10))
        }
        root.addView(f, FrameLayout.LayoutParams(MP, MP))
        overlay = f
    }

    override fun onResume() {
        super.onResume()
        if (themeChanged(themeStamp)) return
        if (ready && !deleter.busy && overlay == null) reload()
    }

    // ---------- ızgara ----------

    private inner class Cell {
        val view = Square(this@ReviewActivity)
        val img = ImageView(this@ReviewActivity)
        val ring = View(this@ReviewActivity)
        val check = IconView(this@ReviewActivity, Ico.CHECK, Color.WHITE)
        val zoom = IconView(this@ReviewActivity, Ico.ZOOM, Color.WHITE)
        val fav = IconView(this@ReviewActivity, Ico.HEART, C.PINK)
        val sizeTv = label("", 11f, Color.WHITE, true)
        val tagTv = label("", 11f, Color.WHITE, true)
        private val bgOn = circle(C.VIOLET)
        private val bgOff = circle(0x66000000, Color.WHITE, dp(2))
        var cur: Media? = null

        init {
            view.roundClip(dpf(12f))
            view.setBackgroundColor(C.SURFACE2)
            img.scaleType = ImageView.ScaleType.CENTER_CROP
            view.addView(img, FrameLayout.LayoutParams(MP, MP))
            ring.background = rr(0, dpf(12f), C.VIOLET, dp(3))
            view.addView(ring, FrameLayout.LayoutParams(MP, MP))

            val cl = FrameLayout.LayoutParams(dp(26), dp(26), Gravity.TOP or Gravity.START)
            cl.setMargins(dp(6), dp(6), 0, 0)
            check.setPadding(dp(5), dp(5), dp(5), dp(5))
            view.addView(check, cl)

            val fl = FrameLayout.LayoutParams(dp(18), dp(18), Gravity.TOP or Gravity.START)
            fl.setMargins(dp(36), dp(10), 0, 0)
            fav.filled = true
            view.addView(fav, fl)

            val zl = FrameLayout.LayoutParams(dp(36), dp(36), Gravity.TOP or Gravity.END)
            zl.setMargins(0, dp(4), dp(4), 0)
            zoom.setPadding(dp(8), dp(8), dp(8), dp(8))
            zoom.background = circle(0x77000000)
            zoom.contentDescription = tr("Büyüt")
            view.addView(zoom, zl)

            val sl = FrameLayout.LayoutParams(WC, WC, Gravity.BOTTOM or Gravity.START)
            sl.setMargins(dp(6), 0, 0, dp(6))
            sizeTv.setPadding(dp(6), dp(3), dp(6), dp(3))
            sizeTv.background = rr(0x99000000.toInt(), dpf(8f))
            view.addView(sizeTv, sl)

            val tl = FrameLayout.LayoutParams(WC, WC, Gravity.BOTTOM or Gravity.END)
            tl.setMargins(0, 0, dp(6), dp(6))
            tagTv.setPadding(dp(6), dp(3), dp(6), dp(3))
            tagTv.background = rr(0x99000000.toInt(), dpf(8f))
            view.addView(tagTv, tl)

            view.setOnClickListener {
                val m = cur
                if (m != null) {
                    toggle(m.id)
                    render()
                }
            }
            view.setOnLongClickListener {
                val m = cur
                if (m != null) openMedia(m)
                true
            }
            zoom.setOnClickListener {
                val m = cur
                if (m != null) openMedia(m)
            }
        }

        fun bind(m: Media) {
            cur = m
            loadInto(img, m, false)
            val on = isSel(m.id)
            ring.visibility = if (on) View.VISIBLE else View.GONE
            img.alpha = if (!trashMode && !on) 0.45f else 1f
            check.background = if (on) bgOn else bgOff
            check.set(Ico.CHECK, if (on) C.onAccent else Color.TRANSPARENT)
            fav.visibility = if (Repo.isFav(m)) View.VISIBLE else View.GONE
            sizeTv.text = fmtSize(this@ReviewActivity, m.size)
            if (m.isVideo) {
                tagTv.visibility = View.VISIBLE
                tagTv.text = fmtDur(m.duration)
            } else if (m.isGif) {
                tagTv.visibility = View.VISIBLE
                tagTv.text = "GIF"
            } else {
                tagTv.visibility = View.GONE
            }
        }
    }

    private inner class Cells : BaseAdapter() {
        override fun getCount(): Int = list.size
        override fun getItem(i: Int): Any = list[i]
        override fun getItemId(i: Int): Long = list[i].id

        override fun getView(i: Int, cv: View?, parent: ViewGroup?): View {
            val h: Cell
            val v: View
            if (cv == null) {
                h = Cell()
                v = h.view
                v.tag = h
            } else {
                v = cv
                h = cv.tag as Cell
            }
            if (i < list.size) h.bind(list[i])
            return v
        }
    }
}
