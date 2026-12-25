package com.swipeclean.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Kaydırma ekranı: kartlar, düğmeler, geri al, ayrıntılar, günlük hedef sayacı. */
class SwipeActivity : Activity(), SwipeDeck.Listener {
    private class Hist(val index: Int, val dir: Dir, val act: Act, val prevState: Int, val prevFav: Boolean, val day: Long)

    private var scope: Scope = Scope.all()
    private var queue: List<Media> = emptyList()
    private var pos = 0
    private val hist = ArrayList<Hist>()
    private var itemsRef: List<Media> = emptyList()
    private var revAtPause = -1
    private var sessionCount = 0
    private var pendingAct: Act? = null
    private var ready = false

    private var leftAct = Act.DELETE
    private var rightAct = Act.KEEP
    private var upAct = Act.FAV

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var root: FrameLayout
    private lateinit var deck: SwipeDeck
    private lateinit var titleTv: TextView
    private lateinit var countTv: TextView
    private lateinit var meter: Meter
    private lateinit var stagedPill: LinearLayout
    private lateinit var stagedTv: TextView
    private lateinit var heart: IconView
    private lateinit var undoBox: LinearLayout
    private lateinit var toastPill: LinearLayout
    private lateinit var toastMsg: TextView
    private var finishView: View? = null

    private val hideToast = Runnable {
        toastPill.animate().alpha(0f).setDuration(200).withEndAction { toastPill.visibility = View.GONE }.start()
    }

    private var themeStamp = ""

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Prefs.init(this)
        Repo.init(this)
        Theme.apply(this)
        themeStamp = Theme.stamp(this)
        val sc = Scope.parse(intent.getStringExtra("scope"))
        // uygulama süreci öldürüldüyse liste boştur: ana ekrana dön, orası yeniden yükler
        if (sc == null || Repo.items.isEmpty()) {
            finish()
            return
        }
        scope = sc
        Prefs.last = sc.code
        leftAct = if (Prefs.swapped) Act.KEEP else Act.DELETE
        rightAct = if (Prefs.swapped) Act.DELETE else Act.KEEP
        upAct = if (Prefs.upFav) Act.FAV else Act.LATER
        queue = scope.queue()
        val start = intent.getLongExtra("start", -1L)
        pos = if (start >= 0L) maxOf(0, queue.indexOfFirst { it.id == start }) else 0
        itemsRef = Repo.items
        buildUi()
        ready = true
        showCurrent()
    }

    // ---------- arayüz ----------

    private fun actIco(a: Act): Ico = when (a) {
        Act.KEEP -> Ico.CHECK
        Act.DELETE -> Ico.TRASH
        Act.LATER -> Ico.CLOCK
        Act.FAV -> Ico.HEART
    }

    private fun actText(a: Act): String = when (a) {
        Act.KEEP -> tr("Sakla")
        Act.DELETE -> tr("Sil")
        Act.LATER -> tr("Sonra")
        Act.FAV -> tr("Favori")
    }

    private fun actionBtn(ico: Ico, text: String, accent: Int, size: Int, desc: String, onClick: () -> Unit): LinearLayout {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER_HORIZONTAL
        box.isClickable = true
        box.contentDescription = desc
        val ic = IconView(this, ico, C.ink(accent))
        val pad = dp((size * 0.27f).toInt())
        ic.setPadding(pad, pad, pad, pad)
        ic.background = circle(C.SURFACE, C.ink(accent), dp(2))
        box.addView(ic, lp(dp(size), dp(size)))
        box.addView(label(text, 12f, C.TEXT2, true), lp(WC, WC, t = 6))
        box.setOnClickListener { onClick() }
        box.press()
        return box
    }

    private fun buildUi() {
        root = FrameLayout(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        root.addView(col, FrameLayout.LayoutParams(MP, MP))

        // üst çubuk
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(6), dp(4), dp(12), dp(4))
        val back = iconBtn(Ico.BACK, tr("Geri"))
        back.setOnClickListener { finish() }
        bar.addView(back, lp(dp(48), dp(48)))
        val titles = LinearLayout(this)
        titles.orientation = LinearLayout.VERTICAL
        titleTv = label(scope.title(), 17f, C.TEXT, true)
        titleTv.maxLines = 1
        titleTv.ellipsize = TextUtils.TruncateAt.END
        countTv = label("", 12f, C.TEXT2)
        titles.addView(titleTv, lp(MP, WC))
        titles.addView(countTv, lp(MP, WC, t = 3))
        bar.addView(titles, lp(0, WC, l = 4, weight = 1f))

        stagedPill = LinearLayout(this)
        stagedPill.orientation = LinearLayout.HORIZONTAL
        stagedPill.gravity = Gravity.CENTER_VERTICAL
        stagedPill.setPadding(dp(12), 0, dp(14), 0)
        stagedPill.background = rr(C.SURFACE2, dpf(22f))
        stagedPill.isClickable = true
        stagedPill.contentDescription = tr("Silinecekler listesini aç")
        stagedPill.press()
        stagedPill.setOnClickListener { startActivity(Intent(this, ReviewActivity::class.java)) }
        stagedPill.addView(IconView(this, Ico.TRASH, C.ink(C.ROSE)), lp(dp(20), dp(20)))
        stagedTv = label("", 13f, C.TEXT, true)
        stagedPill.addView(stagedTv, lp(WC, WC, l = 6))
        bar.addView(stagedPill, lp(WC, dp(44)))
        col.addView(bar, lp(MP, WC))

        meter = Meter(this)
        col.addView(meter, lp(MP, dp(4), l = 16, r = 16))

        // kart destesi + kalp düğmesi
        val stack = FrameLayout(this)
        deck = SwipeDeck(this)
        deck.listener = this
        stack.addView(deck, FrameLayout.LayoutParams(MP, MP))
        heart = iconBtn(Ico.HEART, tr("Favori ekle / çıkar"), Color.WHITE, 0x66000000)
        heart.setOnClickListener { toggleFav() }
        val hl = FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP or Gravity.END)
        hl.setMargins(0, dp(16), dp(22), 0)
        stack.addView(heart, hl)
        col.addView(stack, lp(MP, 0, t = 8, weight = 1f))

        // alt düğmeler: [sol] [geri al] [yukarı] [detay] [sağ]
        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        actions.gravity = Gravity.CENTER_VERTICAL
        actions.setPadding(dp(8), dp(6), dp(8), dp(10))
        actions.addView(
            actionBtn(actIco(leftAct), actText(leftAct), leftAct.color, 64, trf("%s (sola kaydır)", actText(leftAct))) { commit(Dir.LEFT) },
            lp(0, WC, weight = 1f)
        )
        undoBox = actionBtn(Ico.UNDO, tr("Geri al"), C.BLUE, 52, tr("Son işlemi geri al")) { undo() }
        actions.addView(undoBox, lp(0, WC, weight = 1f))
        actions.addView(
            actionBtn(actIco(upAct), actText(upAct), upAct.color, 52, trf("%s (yukarı kaydır)", actText(upAct))) { commit(Dir.UP) },
            lp(0, WC, weight = 1f)
        )
        actions.addView(
            actionBtn(Ico.INFO, tr("Detay"), C.VIOLET, 52, tr("Dosya ayrıntıları (aşağı kaydır)")) { showDetails() },
            lp(0, WC, weight = 1f)
        )
        actions.addView(
            actionBtn(actIco(rightAct), actText(rightAct), rightAct.color, 64, trf("%s (sağa kaydır)", actText(rightAct))) { commit(Dir.RIGHT) },
            lp(0, WC, weight = 1f)
        )
        col.addView(actions, lp(MP, WC))

        // geçici bildirim + "geri al"
        toastPill = LinearLayout(this)
        toastPill.orientation = LinearLayout.HORIZONTAL
        toastPill.gravity = Gravity.CENTER_VERTICAL
        toastPill.setPadding(dp(18), dp(2), dp(4), dp(2))
        toastPill.background = rr(C.TEXT, dpf(24f))
        toastMsg = label("", 14f, C.BG, true)
        toastPill.addView(toastMsg, lp(WC, WC))
        val undoCol = if (C.custom) Col.readableOn(C.VIOLET, listOf(C.TEXT), 4.5) else if (C.dark) 0xFF4A2FE0.toInt() else 0xFFB9ACFF.toInt()
        val undoTxt = label(tr("GERİ AL"), 14f, undoCol, true)
        undoTxt.setPadding(dp(14), dp(14), dp(14), dp(14))
        undoTxt.isClickable = true
        undoTxt.setOnClickListener { undo() }
        toastPill.addView(undoTxt, lp(WC, WC, l = 4))
        toastPill.visibility = View.GONE
        val tl = FrameLayout.LayoutParams(WC, WC, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        tl.bottomMargin = dp(118)
        root.addView(toastPill, tl)

        setContentView(root)
    }

    // ---------- kartlar ----------

    private fun cardFor(i: Int): MediaCard? {
        val m = queue.getOrNull(i) ?: return null
        return MediaCard(this, m, leftAct, rightAct, upAct)
    }

    private fun showCurrent() {
        if (pos >= queue.size) {
            deck.setCards(null, null)
            showFinish()
            refreshBars()
            return
        }
        hideFinish()
        deck.setCards(cardFor(pos), cardFor(pos + 1))
        deck.top?.activate(Prefs.autoplay)
        refreshBars()
    }

    private fun refreshBars() {
        val total = queue.size
        val shown = if (total == 0) 0 else minOf(pos + 1, total)
        var line = "$shown / $total"
        val g = Prefs.goal
        if (g > 0) line += trf("   ·   Bugün %s/%s", Repo.doneToday(), g)
        countTv.text = line
        meter.value = if (total == 0) 1f else pos.toFloat() / total
        if (Repo.stagedCount > 0) {
            stagedPill.visibility = View.VISIBLE
            stagedTv.text = Repo.stagedCount.toString() + "  ·  " + fmtSize(this, Repo.stagedBytes)
        } else {
            stagedPill.visibility = View.GONE
        }
        undoBox.alpha = if (hist.isEmpty()) 0.35f else 1f
        val m = queue.getOrNull(pos)
        val fav = m != null && Repo.isFav(m)
        heart.filled = fav
        heart.set(Ico.HEART, if (fav) C.PINK else Color.WHITE)
        heart.visibility = if (m == null) View.GONE else View.VISIBLE
    }

    // ---------- kararlar ----------

    private fun actFor(dir: Dir): Act = when (dir) {
        Dir.LEFT -> leftAct
        Dir.RIGHT -> rightAct
        Dir.UP -> upAct
        Dir.DOWN -> Act.KEEP
    }

    private fun applyAct(m: Media, a: Act) {
        when (a) {
            Act.KEEP -> Repo.setState(m, ST_KEEP)
            Act.DELETE -> Repo.setState(m, ST_DELETE)
            Act.LATER -> Repo.setState(m, ST_LATER)
            Act.FAV -> {
                Repo.setState(m, ST_KEEP)
                Repo.setFav(m, true)
            }
        }
    }

    /** Düğmeyle karar: kartı o yöne uçurur. */
    private fun commit(dir: Dir, act: Act? = null) {
        if (pos >= queue.size || deck.isBusy() || deck.top == null) return
        pendingAct = act
        deck.fling(dir)
        if (!deck.isBusy()) pendingAct = null
    }

    override fun onSwipe(m: Media, dir: Dir) {
        val act = pendingAct ?: actFor(dir)
        pendingAct = null
        val idx = if (queue.getOrNull(pos)?.id == m.id) pos else queue.indexOfFirst { it.id == m.id }
        if (idx < 0) {
            showCurrent()
            return
        }
        val day = Goal.today()
        hist.add(Hist(idx, dir, act, Repo.stateOf(m), Repo.isFav(m), day))
        if (hist.size > 300) hist.removeAt(0)
        applyAct(m, act)
        Repo.addReview(1, day)
        sessionCount++
        pos = idx + 1
        if (pos < queue.size) {
            if (deck.top?.media?.id != queue[pos].id) {
                showCurrent()
            } else {
                deck.setNext(cardFor(pos + 1))
                deck.top?.activate(Prefs.autoplay)
            }
        } else {
            showFinish()
        }
        refreshBars()
        showMsg(
            when (act) {
                Act.KEEP -> tr("Saklandı")
                Act.DELETE -> tr("Silinecekler listesine eklendi")
                Act.LATER -> tr("Sonra bakılacaklara eklendi")
                Act.FAV -> tr("Favorilere eklendi")
            }
        )
        checkGoal()
    }

    private fun undo() {
        if (deck.isBusy() || hist.isEmpty()) return
        val h = hist.removeAt(hist.size - 1)
        val m = queue.getOrNull(h.index) ?: return
        Repo.setState(m, h.prevState)
        if (Repo.isFav(m) != h.prevFav) Repo.setFav(m, h.prevFav)
        Repo.addReview(-1, h.day)
        if (sessionCount > 0) sessionCount--
        pos = h.index
        hideFinish()
        ui.removeCallbacks(hideToast)
        toastPill.animate().cancel()
        toastPill.visibility = View.GONE
        val c = cardFor(pos) ?: return
        deck.restore(c, h.dir)
        c.activate(Prefs.autoplay)
        refreshBars()
    }

    private fun toggleFav() {
        val m = queue.getOrNull(pos) ?: return
        val on = !Repo.isFav(m)
        Repo.setFav(m, on)
        refreshBars()
        toast(if (on) tr("Favorilere eklendi") else tr("Favoriden çıkarıldı"))
    }

    override fun onTap() {
        val c = deck.top ?: return
        if (c.media.isVideo) c.togglePlay() else openViewer(c.media)
    }

    override fun onDetails() {
        showDetails()
    }

    private fun openViewer(m: Media) {
        val i = Intent(this, ViewerActivity::class.java)
        i.putExtra("id", m.id)
        startActivity(i)
    }

    // ---------- bildirim / hedef ----------

    private fun showMsg(text: String) {
        toastMsg.text = text
        toastPill.animate().cancel()
        toastPill.visibility = View.VISIBLE
        toastPill.alpha = 1f
        ui.removeCallbacks(hideToast)
        ui.postDelayed(hideToast, 3500)
    }

    private fun checkGoal() {
        val g = Prefs.goal
        val today = Goal.today()
        if (g > 0 && Repo.doneToday() >= g && Prefs.cheerDay != today) {
            Prefs.cheerDay = today
            val info = Goal.info(today, Prefs.goalStart, g, Repo.days)
            showMsg(trf("Günlük hedef tamam!  Seri: %s gün", info.current))
        }
    }

    // ---------- ayrıntılar ----------

    private fun showDetails() {
        val m = queue.getOrNull(pos) ?: return
        deck.top?.pauseVideo()
        val s = Sheet(this)
        s.title(m.name)
        s.row(tr("Boyut"), fmtSize(this, m.size))
        if (m.w > 0 && m.h > 0) s.row(tr("Çözünürlük"), m.w.toString() + "×" + m.h)
        s.row(tr("Biçim"), m.format)
        if (m.isVideo) s.row(tr("Süre"), fmtDur(m.duration))
        s.row(tr("Çekim tarihi"), fmtDate(m.date))
        s.row(tr("Değiştirilme"), fmtDate(m.modified))
        s.row(tr("Albüm"), if (m.album.isEmpty()) "-" else m.album)
        s.row(tr("Konum"), trf("Telefon/%s", m.path))
        val hint = Insights.hints[m.id]
        if (hint != null) s.text(hint.text(), C.ink(C.AMBER))
        var favBtn: TextView? = null
        favBtn = s.button(if (Repo.isFav(m)) tr("Favoriden çıkar") else tr("Favorilere ekle"), C.SURFACE2, C.TEXT) {
            Repo.setFav(m, !Repo.isFav(m))
            favBtn?.text = if (Repo.isFav(m)) tr("Favoriden çıkar") else tr("Favorilere ekle")
            refreshBars()
        }
        if (upAct != Act.LATER) {
            s.button(tr("Sonra bak"), C.SURFACE2, C.TEXT) {
                s.dismiss()
                commit(Dir.UP, Act.LATER)
            }
        }
        s.pair(tr("Paylaş"), { shareMedia(this, m) }, tr("Başka uygulamada aç"), { openWith(this, m) })
        if (!m.isVideo) {
            s.button(tr("Yakınlaştırarak aç"), C.VIOLET, Color.WHITE) {
                s.dismiss()
                openViewer(m)
            }
        }
        s.onDismiss = { deck.top?.resumeVideo() }
        s.show()
    }

    // ---------- bitiş ekranı ----------

    private fun hideFinish() {
        val f = finishView ?: return
        root.removeView(f)
        finishView = null
    }

    private fun showFinish() {
        if (finishView != null) return
        val f = LinearLayout(this)
        f.orientation = LinearLayout.VERTICAL
        f.gravity = Gravity.CENTER
        f.background = C.bgDrawable()
        f.setPadding(dp(28), dp(28), dp(28), dp(28))
        f.isClickable = true

        val badge = IconView(this, Ico.CHECK, C.INK_ON_GREEN)
        badge.setPadding(dp(22), dp(22), dp(22), dp(22))
        badge.background = circle(C.GREEN)
        f.addView(badge, lp(dp(92), dp(92)))

        val empty = queue.isEmpty()
        f.addView(label(if (empty) tr("Burada bakılacak dosya yok") else tr("Hepsi tamam!"), 24f, C.TEXT, true).also { it.gravity = Gravity.CENTER }, lp(MP, WC, t = 22))
        val sub = if (empty) tr("Bu bölümdeki her şeye zaten karar verdin.")
        else trf("Bu turda %s dosyaya baktın.", sessionCount)
        f.addView(label(sub, 15f, C.TEXT2).also { it.gravity = Gravity.CENTER }, lp(MP, WC, t = 10))
        if (Repo.stagedCount > 0) {
            val st = trf("%s dosya silinecekler listesinde (%s). Henüz hiçbir şey silinmedi.", Repo.stagedCount.toString(), fmtSize(this, Repo.stagedBytes))
            f.addView(label(st, 14f, C.TEXT2).also { it.gravity = Gravity.CENTER }, lp(MP, WC, t = 14))
        }
        if (Repo.stagedCount > 0) {
            val b = button(tr("Silinecekleri incele"), C.VIOLET, Color.WHITE)
            b.setOnClickListener { startActivity(Intent(this, ReviewActivity::class.java)) }
            f.addView(b, lp(MP, WC, t = 26))
        }
        if (hist.isNotEmpty()) {
            val u = button(tr("Son işlemi geri al"), C.SURFACE2, C.TEXT)
            u.setOnClickListener { undo() }
            f.addView(u, lp(MP, WC, t = 10))
        }
        val home = button(tr("Ana ekrana dön"), if (Repo.stagedCount > 0) C.SURFACE2 else C.VIOLET, if (Repo.stagedCount > 0) C.TEXT else Color.WHITE)
        home.setOnClickListener { finish() }
        f.addView(home, lp(MP, WC, t = 10))

        root.addView(f, 1, FrameLayout.LayoutParams(MP, MP))
        finishView = f
    }

    // ---------- yaşam döngüsü ----------

    private fun resync() {
        val keep = HashSet<Long>()
        for (m in Repo.items) keep.add(m.id)
        var before = 0
        for (i in 0 until minOf(pos, queue.size)) if (queue[i].id in keep) before++
        queue = queue.filter { it.id in keep }
        pos = minOf(before, queue.size)
        itemsRef = Repo.items
        hist.clear()
        showCurrent()
    }

    override fun onResume() {
        super.onResume()
        if (themeChanged(themeStamp)) return
        if (!ready) return
        if (Repo.items !== itemsRef) resync()
        else if (revAtPause >= 0 && Repo.revision != revAtPause) hist.clear()
        refreshBars()
        deck.top?.resumeVideo()
    }

    override fun onPause() {
        if (ready) {
            revAtPause = Repo.revision
            deck.top?.pauseVideo()
        }
        super.onPause()
    }

    override fun onDestroy() {
        ui.removeCallbacks(hideToast)
        if (ready) deck.releaseAll()
        super.onDestroy()
    }
}
