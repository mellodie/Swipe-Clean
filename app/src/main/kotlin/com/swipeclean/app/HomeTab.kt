package com.swipeclean.app

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout

/** "Galeri" sekmesi: devam et, günlük hedef, sıralama seçimi, ay / albüm kartları, filtreler ve listeler. */
class HomeTab(private val a: MainActivity) {
    private var monthShown = PAGE
    private var albumShown = PAGE
    private var lastSort: Sort? = null

    fun build(col: LinearLayout) {
        val sort = Prefs.sort()
        if (sort != lastSort) {
            monthShown = PAGE
            albumShown = PAGE
            lastSort = sort
        }
        var photos = 0
        var videos = 0
        var bytes = 0L
        for (m in Repo.items) {
            if (m.isVideo) videos++ else photos++
            bytes += m.size
        }
        col.addView(
            a.header("Swipe Clean", trf("%s fotoğraf · %s video · %s", fmtNum(photos), fmtNum(videos), fmtSize(a, bytes))),
            a.lp(MP, WC)
        )
        if (a.partialOnly()) col.addView(partialBanner(), a.lp(MP, WC, t = 12))
        continueCard(col)
        col.addView(GoalUi.homeCard(a) { a.openGoal() }, a.lp(MP, WC, t = 12))

        col.addView(a.sectionTitle(tr("Gözden geçir")), a.lp(MP, WC, t = 24, b = 8))
        col.addView(sortChips(sort), a.lp(MP, WC))
        col.addView(spacer(12), a.lp(MP, WC))
        when (sort) {
            Sort.MONTH -> monthGrid(col)
            Sort.ALBUM -> albumGrid(col)
            else -> hero(col, sort)
        }

        col.addView(a.sectionTitle(tr("Filtreler")), a.lp(MP, WC, t = 26, b = 4))
        val filters = listOf(
            Triple(Cat.ALL_PHOTOS, Ico.FOLDER, C.VIOLET),
            Triple(Cat.ALL_VIDEOS, Ico.PLAY, C.BLUE),
            Triple(Cat.CAMERA, Ico.FOLDER, C.GREEN),
            Triple(Cat.SHOTS, Ico.PHONE, C.AMBER),
            Triple(Cat.DOWNLOADS, Ico.OPEN, C.BLUE),
            Triple(Cat.WHATSAPP, Ico.FOLDER, C.GREEN),
            Triple(Cat.OTHER, Ico.FOLDER, C.PINK)
        )
        for (f in filters) col.addView(catRow(a, f.first, f.second, f.third), a.lp(MP, WC, t = 8))

        col.addView(a.sectionTitle(tr("Listelerim")), a.lp(MP, WC, t = 26, b = 4))
        lists(col)
    }

    private fun spacer(h: Int): View = View(a).also { it.minimumHeight = a.dp(h) }

    // ---------- üst kartlar ----------

    private fun partialBanner(): View {
        val box = a.cardBox(14)
        box.background = rr((C.AMBER and 0x00FFFFFF) or 0x2E000000, a.dpf(18f))
        val r = LinearLayout(a)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.addView(IconView(a, Ico.INFO, C.ink(C.AMBER)), a.lp(a.dp(24), a.dp(24)))
        r.addView(
            a.label(tr("Galeri erişimin sınırlı: yalnızca izin verdiğin fotoğraf ve videolar görünüyor. Bütün galeriyi temizlemek için tam erişim ver."), 13f, C.TEXT),
            a.lp(0, WC, l = 12, weight = 1f)
        )
        box.addView(r, a.lp(MP, WC))
        val b = a.button(tr("Erişimi genişlet"), C.AMBER, C.INK_ON_AMBER)
        b.setOnClickListener { a.requestAccess() }
        box.addView(b, a.lp(MP, WC, t = 12))
        return box
    }

    private fun continueScope(): Scope? {
        val last = Scope.parse(Prefs.last)
        if (last != null && last.kind != Scope.KIND_LATER && last.kind != Scope.KIND_FAVS && last.queue().isNotEmpty()) return last
        for (g in Repo.groups()) if (Repo.remaining(g.items) > 0) return Scope.month(g.key)
        return null
    }

    private fun continueCard(col: LinearLayout) {
        if (Repo.items.isEmpty()) return
        val sc = continueScope()
        if (sc == null) {
            val box = a.cardBox(16)
            val r = LinearLayout(a)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = Gravity.CENTER_VERTICAL
            val badge = IconView(a, Ico.CHECK, C.INK_ON_GREEN)
            badge.setPadding(a.dp(11), a.dp(11), a.dp(11), a.dp(11))
            badge.background = circle(C.GREEN)
            r.addView(badge, a.lp(a.dp(46), a.dp(46)))
            val t = LinearLayout(a)
            t.orientation = LinearLayout.VERTICAL
            t.addView(a.label(tr("Hepsini inceledin"), 17f, C.TEXT, true), a.lp(MP, WC))
            t.addView(a.label(tr("Yeni fotoğraf çekince burada görünür."), 13f, C.TEXT2), a.lp(MP, WC, t = 3))
            r.addView(t, a.lp(0, WC, l = 14, weight = 1f))
            box.addView(r, a.lp(MP, WC))
            col.addView(box, a.lp(MP, WC, t = 12))
            return
        }
        val n = sc.queue().size
        val card = LinearLayout(a)
        card.orientation = LinearLayout.HORIZONTAL
        card.gravity = Gravity.CENTER_VERTICAL
        card.setPadding(a.dp(20), a.dp(18), a.dp(18), a.dp(18))
        card.background = rr(C.VIOLET, a.dpf(24f))
        card.isClickable = true
        card.isFocusable = true
        card.press()
        val t = LinearLayout(a)
        t.orientation = LinearLayout.VERTICAL
        val onA = C.onAccent
        t.addView(a.label(tr("Devam et"), 13f, onA, true), a.lp(MP, WC))
        t.addView(a.label(sc.title(), 20f, onA, true), a.lp(MP, WC, t = 4))
        t.addView(a.label(trf("%s dosya kaldı", fmtNum(n)), 13f, onA), a.lp(MP, WC, t = 4))
        card.addView(t, a.lp(0, WC, weight = 1f))
        val play = IconView(a, Ico.PLAY, onA)
        play.filled = true
        play.setPadding(a.dp(15), a.dp(15), a.dp(13), a.dp(15))
        play.background = circle(if (onA == Color.WHITE) 0x33FFFFFF else 0x22000000)
        card.addView(play, a.lp(a.dp(56), a.dp(56), l = 10))
        card.contentDescription = trf("Devam et: %s, %s dosya kaldı", sc.title(), n)
        card.setOnClickListener { a.openScope(sc) }
        col.addView(card, a.lp(MP, WC, t = 12))
    }

    private fun sortChips(cur: Sort): View {
        val hs = HorizontalScrollView(a)
        hs.isHorizontalScrollBarEnabled = false
        val row = LinearLayout(a)
        row.orientation = LinearLayout.HORIZONTAL
        for (s in Sort.values()) {
            val c = a.chip(sortTitle(s), s == cur)
            c.setOnClickListener {
                Prefs.sortName = s.name
                a.rerender()
            }
            row.addView(c, a.lp(WC, WC, r = 8))
        }
        hs.addView(row)
        return hs
    }

    // ---------- ay / albüm kartları ----------

    private fun coverCard(title: String, sub: String, cover: Media?, total: Int, remaining: Int, onClick: () -> Unit): View {
        val f = FrameLayout(a)
        f.roundClip(a.dpf(20f))
        f.setBackgroundColor(C.SURFACE2)
        val iv = ImageView(a)
        iv.scaleType = ImageView.ScaleType.CENTER_CROP
        if (cover != null) loadInto(iv, cover, false)
        f.addView(iv, FrameLayout.LayoutParams(MP, MP))

        val scrim = View(a)
        scrim.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x00000000, 0xD9000000.toInt()))
        f.addView(scrim, FrameLayout.LayoutParams(MP, a.dp(104), Gravity.BOTTOM))

        val tx = LinearLayout(a)
        tx.orientation = LinearLayout.VERTICAL
        tx.setPadding(a.dp(12), 0, a.dp(12), a.dp(16))
        tx.addView(a.label(title, 16f, Color.WHITE, true), a.lp(MP, WC))
        tx.addView(a.label(sub, 12f, Color.WHITE), a.lp(MP, WC, t = 2))
        f.addView(tx, FrameLayout.LayoutParams(MP, WC, Gravity.BOTTOM))

        val done = total > 0 && remaining == 0
        val frac = if (total > 0) (total - remaining).toFloat() / total else 0f
        val m = Meter(a)
        m.value = frac
        m.fill = if (done) C.GREEN else C.VIOLET
        m.track = 0x55FFFFFF
        val ml = FrameLayout.LayoutParams(MP, a.dp(4), Gravity.BOTTOM)
        ml.setMargins(a.dp(12), 0, a.dp(12), a.dp(8))
        f.addView(m, ml)

        if (done) {
            val ok = IconView(a, Ico.CHECK, C.INK_ON_GREEN)
            ok.setPadding(a.dp(6), a.dp(6), a.dp(6), a.dp(6))
            ok.background = circle(C.GREEN)
            val ol = FrameLayout.LayoutParams(a.dp(28), a.dp(28), Gravity.TOP or Gravity.END)
            ol.setMargins(0, a.dp(8), a.dp(8), 0)
            f.addView(ok, ol)
        } else if (remaining > 0) {
            val pill = a.label(trf("%s kaldı", fmtNum(remaining)), 11f, Color.WHITE, true)
            pill.setPadding(a.dp(8), a.dp(4), a.dp(8), a.dp(4))
            pill.background = rr(0x99000000.toInt(), a.dpf(10f))
            val pl = FrameLayout.LayoutParams(WC, WC, Gravity.TOP or Gravity.END)
            pl.setMargins(0, a.dp(8), a.dp(8), 0)
            f.addView(pill, pl)
        }

        f.isClickable = true
        f.isFocusable = true
        f.press()
        f.contentDescription = title + ", " + sub + ", " + (if (done) tr("tamamlandı") else trf("%s dosya kaldı", remaining.toString()))
        f.setOnClickListener { onClick() }
        return f
    }

    private fun addGrid(col: LinearLayout, cards: List<View>) {
        var i = 0
        while (i < cards.size) {
            val row = LinearLayout(a)
            row.orientation = LinearLayout.HORIZONTAL
            row.addView(cards[i], a.lp(0, a.dp(164), 0, 0, 6, 0, 1f))
            if (i + 1 < cards.size) row.addView(cards[i + 1], a.lp(0, a.dp(164), 6, 0, 0, 0, 1f))
            else row.addView(View(a), a.lp(0, a.dp(164), 6, 0, 0, 0, 1f))
            col.addView(row, a.lp(MP, WC, b = 12))
            i += 2
        }
    }

    private fun moreButton(col: LinearLayout, left: Int, onMore: () -> Unit) {
        if (left <= 0) return
        val b = a.button(trf("Daha fazla göster (%s)", fmtNum(left)), C.SURFACE2, C.TEXT)
        b.setOnClickListener { onMore() }
        col.addView(b, a.lp(MP, WC, t = 2))
    }

    private fun monthGrid(col: LinearLayout) {
        val groups = Repo.groups()
        if (groups.isEmpty()) return
        val shown = minOf(monthShown, groups.size)
        val cards = ArrayList<View>()
        for (i in 0 until shown) {
            val g = groups[i]
            var bytes = 0L
            for (m in g.items) bytes += m.size
            val rem = Repo.remaining(g.items)
            cards.add(
                coverCard(monthTitle(g.key), trf("%s dosya · %s", fmtNum(g.items.size), fmtSize(a, bytes)), g.items.firstOrNull(), g.items.size, rem) {
                    a.openScope(Scope.month(g.key))
                }
            )
        }
        addGrid(col, cards)
        moreButton(col, groups.size - shown) {
            monthShown += PAGE
            a.rerender()
        }
    }

    private fun albumGrid(col: LinearLayout) {
        val albums = Repo.albums()
        if (albums.isEmpty()) return
        val shown = minOf(albumShown, albums.size)
        val cards = ArrayList<View>()
        for (i in 0 until shown) {
            val (name, list) = albums[i]
            var bytes = 0L
            for (m in list) bytes += m.size
            val rem = Repo.remaining(list)
            cards.add(
                coverCard(albumLabel(name), trf("%s dosya · %s", fmtNum(list.size), fmtSize(a, bytes)), list.firstOrNull(), list.size, rem) {
                    a.openScope(Scope.album(name))
                }
            )
        }
        addGrid(col, cards)
        moreButton(col, albums.size - shown) {
            albumShown += PAGE
            a.rerender()
        }
    }

    // ---------- büyükten küçüğe / tarih / tür: tek kart + küçük resim şeridi ----------

    private fun badgeFor(sort: Sort, m: Media): String = when (sort) {
        Sort.BIG -> fmtSize(a, m.size)
        Sort.TYPE -> if (m.isVideo) tr("Video") else m.format
        else -> fmtDate(m.date)
    }

    private fun hero(col: LinearLayout, sort: Sort) {
        val sc = Scope.all()
        val queue = sc.queue()
        val box = a.cardBox(18)
        box.addView(a.label(tr("Tüm medya"), 20f, C.TEXT, true), a.lp(MP, WC))
        val sub = trf("%s sıralı · %s dosya kaldı", sortTitle(sort), fmtNum(queue.size))
        box.addView(a.label(sub, 13f, C.TEXT2), a.lp(MP, WC, t = 4))

        if (queue.isNotEmpty()) {
            val hs = HorizontalScrollView(a)
            hs.isHorizontalScrollBarEnabled = false
            val strip = LinearLayout(a)
            strip.orientation = LinearLayout.HORIZONTAL
            for (m in queue.take(15)) {
                val f = FrameLayout(a)
                f.roundClip(a.dpf(14f))
                f.setBackgroundColor(C.SURFACE2)
                val iv = ImageView(a)
                loadInto(iv, m, false)
                f.addView(iv, FrameLayout.LayoutParams(MP, MP))
                val tag = a.label(badgeFor(sort, m), 10f, Color.WHITE, true)
                tag.setPadding(a.dp(6), a.dp(3), a.dp(6), a.dp(3))
                tag.background = rr(0x99000000.toInt(), a.dpf(8f))
                val tl = FrameLayout.LayoutParams(WC, WC, Gravity.BOTTOM or Gravity.START)
                tl.setMargins(a.dp(5), 0, 0, a.dp(5))
                f.addView(tag, tl)
                f.isClickable = true
                f.press()
                f.contentDescription = m.name + ", " + badgeFor(sort, m)
                f.setOnClickListener { a.openScope(sc, m.id) }
                strip.addView(f, a.lp(a.dp(100), a.dp(100), r = 8))
            }
            hs.addView(strip)
            box.addView(hs, a.lp(MP, WC, t = 14))
        }
        val go = a.button(if (queue.isEmpty()) tr("Hepsi incelendi") else tr("Başla"), if (queue.isEmpty()) C.SURFACE2 else C.VIOLET, if (queue.isEmpty()) C.TEXT2 else Color.WHITE)
        go.setOnClickListener {
            if (queue.isEmpty()) a.toast(tr("Bu sırada incelenecek dosya kalmadı")) else a.openScope(sc)
        }
        box.addView(go, a.lp(MP, WC, t = 14))
        col.addView(box, a.lp(MP, WC, b = 4))
    }

    // ---------- listeler ----------

    private fun lists(col: LinearLayout) {
        val staged = Repo.stagedCount
        col.addView(
            a.listRow(
                Ico.CLOSE, C.ROSE, tr("Silinecekler"),
                if (staged > 0) trf("%s dosya · %s · silmeden önce son kontrol", fmtNum(staged), fmtSize(a, Repo.stagedBytes)) else tr("Sola attığın dosyalar burada toplanır"),
                if (staged > 0) tr("İncele") else null
            ) { a.openStaged() },
            a.lp(MP, WC, t = 8)
        )
        val later = Repo.withState(ST_LATER).size
        col.addView(
            a.listRow(
                Ico.CLOCK, C.AMBER, tr("Sonra bakılacaklar"),
                if (later > 0) trf("%s dosya", fmtNum(later)) else tr("Liste boş"),
                null, later > 0
            ) { if (later > 0) a.openScope(Scope.later()) else a.toast(tr("Sonra bakılacak dosya yok")) },
            a.lp(MP, WC, t = 8)
        )
        val favs = Repo.favorites().size
        col.addView(
            a.listRow(
                Ico.HEART, C.PINK, tr("Favoriler"),
                if (favs > 0) trf("%s dosya", fmtNum(favs)) else tr("Kartlardaki kalp simgesiyle favori ekle"),
                null, favs > 0
            ) { if (favs > 0) a.openScope(Scope.cat(Cat.FAVS)) else a.toast(tr("Henüz favori yok")) },
            a.lp(MP, WC, t = 8)
        )
        col.addView(
            a.listRow(Ico.TRASH, C.BLUE, tr("Çöp kutusu"), tr("Çöpe taşıdıkların. Buradan geri yükleyebilir ya da kalıcı silebilirsin"), null) { a.openTrash() },
            a.lp(MP, WC, t = 8)
        )
    }

    companion object {
        private const val PAGE = 20
    }
}
