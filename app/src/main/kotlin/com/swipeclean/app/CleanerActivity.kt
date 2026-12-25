package com.swipeclean.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.storage.StorageManager
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.bumptech.glide.Glide
import java.io.File

/**
 * Telefon temizliği: ortak depolamada gereksiz dosyaları bulur, uygulamaların önbellek boyutlarını gösterir,
 * kendi önbelleğimizi temizler. Hiçbir şey kullanıcı seçip onaylamadan silinmez.
 */
class CleanerActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())

    private lateinit var root: FrameLayout
    private lateinit var scroll: ScrollView
    private lateinit var col: LinearLayout
    private lateinit var bar: LinearLayout
    private lateinit var barTv: TextView
    private lateinit var barBtn: TextView

    private var roots: List<File> = emptyList()
    private var scanning = false
    private var scanDirs = 0
    private var scanFiles = 0
    private var scanTv: TextView? = null
    private var result: ScanResult? = null
    private var items = ArrayList<Junk>()
    private val selected = HashSet<File>()
    private var deleting = false

    private var appCaches: List<AppCache>? = null
    private var appDenied = 0
    private var appIcons: Map<String, Drawable> = emptyMap()
    private var loadingApps = false
    private val guided = GuidedClean()
    private var oem: Pair<Intent, String>? = null
    private var clearingOwn = false

    private var overlay: View? = null

    private var themeStamp = ""

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Prefs.init(this)
        Repo.init(this)
        Theme.apply(this)
        themeStamp = Theme.stamp(this)
        roots = Cleaner.roots(this)
        oem = findOemCleaner()
        buildUi()
        render()
    }

    override fun onResume() {
        super.onResume()
        if (themeChanged(themeStamp)) return
        // izin ekranından ya da Uygulama Bilgisi'nden dönünce durum yenilenir
        render()
        loadApps()
    }

    override fun onDestroy() {
        Cleaner.cancelled = true
        super.onDestroy()
    }

    // ---------- iskelet ----------

    private fun buildUi() {
        root = FrameLayout(this)
        val page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        root.addView(page, FrameLayout.LayoutParams(MP, MP))

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.setPadding(dp(6), dp(4), dp(8), dp(4))
        val back = iconBtn(Ico.BACK, tr("Geri"))
        back.setOnClickListener { finish() }
        top.addView(back, lp(dp(48), dp(48)))
        val t = LinearLayout(this)
        t.orientation = LinearLayout.VERTICAL
        t.addView(label(tr("Telefon temizliği"), 19f, C.TEXT, true), lp(MP, WC))
        t.addView(label(tr("Önce sen seçersin, sonra silinir"), 13f, C.TEXT2), lp(MP, WC, t = 2))
        top.addView(t, lp(0, WC, l = 4, weight = 1f))
        page.addView(top, lp(MP, WC))

        scroll = ScrollView(this)
        scroll.isVerticalScrollBarEnabled = false
        col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(4), dp(16), dp(24))
        scroll.addView(col, FrameLayout.LayoutParams(MP, WC))
        page.addView(scroll, lp(MP, 0, weight = 1f))

        bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(16), dp(10), dp(16), dp(12))
        bar.setBackgroundColor(C.CARD)
        barTv = label("", 14f, C.TEXT, true)
        bar.addView(barTv, lp(0, WC, weight = 1f))
        barBtn = button(tr("Sil…"), C.ROSE_D, Color.WHITE)
        barBtn.setOnClickListener { askDelete() }
        bar.addView(barBtn, lp(WC, WC, l = 12))
        bar.visibility = View.GONE
        page.addView(bar, lp(MP, WC))

        setContentView(root)
    }

    private fun selectedItems(): List<Junk> = items.filter { it.file in selected }

    private fun updateBar() {
        val sel = selectedItems()
        var bytes = 0L
        for (j in sel) bytes += j.size
        val show = result != null && !scanning && !deleting && overlay == null && sel.isNotEmpty()
        bar.visibility = if (show) View.VISIBLE else View.GONE
        barTv.text = trf("Seçili: %s öğe · %s", fmtNum(sel.size), fmtSize(this, bytes))
    }

    private fun section(title: String, desc: String?): LinearLayout {
        val box = cardBox(18)
        box.addView(label(title, 17f, C.TEXT, true), lp(MP, WC))
        if (desc != null) {
            val d = label(desc, 13f, C.TEXT2)
            d.setLineSpacing(0f, 1.15f)
            box.addView(d, lp(MP, WC, t = 6))
        }
        return box
    }

    private fun render() {
        if (isFinishing || isDestroyed) return
        val y = scroll.scrollY
        scanTv = null
        col.removeAllViews()
        col.addView(spaceCard(), lp(MP, WC, t = 8))
        col.addView(junkCard(), lp(MP, WC, t = 12))
        col.addView(appsCard(), lp(MP, WC, t = 12))
        col.addView(ownCard(), lp(MP, WC, t = 12))
        val note = label(
            tr("Not: Android 11'den beri uygulamalar birbirinin önbelleğine ve Android/data klasörüne erişemez. Bu yüzden tarama ortak depolamadaki gereksiz dosyaları bulur; başka uygulamaların önbelleğini ise sistem ekranından sen temizlersin."),
            12f, C.TEXT2
        )
        note.setLineSpacing(0f, 1.15f)
        col.addView(note, lp(MP, WC, t = 14))
        scroll.restoreScroll(y)
        updateBar()
    }

    // ---------- boş alan ----------

    private fun spaceCard(): View {
        val total = totalBytes()
        val free = freeBytes()
        val box = cardBox(18)
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.addView(label(tr("Boş alan"), 14f, C.TEXT2), lp(0, WC, weight = 1f))
        r.addView(label(fmtSize(this, free) + " / " + fmtSize(this, total), 15f, C.TEXT, true), lp(WC, WC))
        box.addView(r, lp(MP, WC))
        val m = Meter(this)
        m.value = if (total > 0L) (total - free).toFloat() / total else 0f
        m.fill = if (total > 0L && free < total / 10) C.ROSE else C.VIOLET
        box.addView(m, lp(MP, dp(10), t = 12))
        return box
    }

    // ---------- gereksiz dosyalar ----------

    private fun askAllFiles() {
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            } catch (e2: Exception) {
                toastLong(tr("Ayarlar → Uygulamalar → Swipe Clean → İzinler → Tüm dosyalara erişim"))
            }
        }
    }

    private fun scanText(): String = trf("Taranıyor… %s klasör, %s dosya", fmtNum(scanDirs), fmtNum(scanFiles))

    private fun junkCard(): View {
        val box = section(
            tr("Gereksiz dosyalar"),
            tr("Telefonun tamamını tarar: küçük resim önbelleği, geçici dosyalar, günlükler, yarım kalan indirmeler ve kurulum dosyaları (APK).")
        )
        val res = result
        when {
            !Cleaner.hasAllFiles() -> {
                val n = label(
                    tr("Telefonun her yerini (gizli klasörler dahil) tarayabilmem için Android'in “Tüm dosyalara erişim” izni gerekir. Bu izin dosyalarını internete göndermez; ben de hiçbir dosyayı sen onaylamadan silmem."),
                    13f, C.TEXT2
                )
                n.setLineSpacing(0f, 1.15f)
                box.addView(n, lp(MP, WC, t = 10))
                val b = button(tr("İzin ver"), C.VIOLET, Color.WHITE)
                b.setOnClickListener { askAllFiles() }
                box.addView(b, lp(MP, WC, t = 14))
            }
            scanning -> {
                val tv = label(scanText(), 14f, C.TEXT, true)
                scanTv = tv
                box.addView(tv, lp(MP, WC, t = 14))
                val stop = button(tr("Durdur"), C.SURFACE2, C.TEXT)
                stop.setOnClickListener {
                    Cleaner.cancelled = true
                    toast(tr("Durduruluyor…"))
                }
                box.addView(stop, lp(MP, WC, t = 12))
            }
            res == null -> {
                val b = button(tr("Telefonu tara"), C.VIOLET, Color.WHITE)
                b.setOnClickListener { startScan() }
                box.addView(b, lp(MP, WC, t = 14))
            }
            else -> {
                var total = 0L
                for (j in items) total += j.size
                val head = if (items.isEmpty()) tr("Temiz! Gereksiz dosya bulunamadı.")
                else trf("%s öğe bulundu · toplam %s", fmtNum(items.size), fmtSize(this, total))
                box.addView(label(head, 15f, if (items.isEmpty()) C.ink(C.GREEN) else C.TEXT, true), lp(MP, WC, t = 14))
                box.addView(
                    label(trf("%s klasör, %s dosya tarandı%s", fmtNum(res.dirs), fmtNum(res.files), (if (res.cancelled) tr(" (durduruldu)") else "")), 12f, C.TEXT2),
                    lp(MP, WC, t = 3)
                )
                for (c in JunkCat.values()) {
                    val l = items.filter { it.cat == c }
                    if (l.isNotEmpty()) box.addView(catRowView(c, l), lp(MP, WC, t = 10))
                }
                if (items.isNotEmpty()) {
                    val hint = label(tr("İşaretli olanlar silinecek. Satıra dokunursan tek tek görüp seçebilirsin. Alttaki “Sil…” düğmesi önce sana sorar."), 12f, C.TEXT2)
                    hint.setLineSpacing(0f, 1.15f)
                    box.addView(hint, lp(MP, WC, t = 12))
                }
                val again = button(tr("Yeniden tara"), C.SURFACE2, C.TEXT)
                again.setOnClickListener { startScan() }
                box.addView(again, lp(MP, WC, t = 12))
            }
        }
        return box
    }

    private fun checkView(state: Int): View {
        // state: 0 hiçbiri, 1 bir kısmı, 2 hepsi
        val f = FrameLayout(this)
        val c = IconView(this, Ico.CHECK, if (state == 2) C.onAccent else if (state == 1) C.ink(C.VIOLET) else Color.TRANSPARENT)
        c.setPadding(dp(5), dp(5), dp(5), dp(5))
        c.background = when (state) {
            2 -> circle(C.VIOLET)
            1 -> circle(0, C.VIOLET, dp(2))
            else -> circle(0, C.TEXT2, dp(2))
        }
        f.addView(c, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER))
        return f
    }

    private fun catRowView(c: JunkCat, l: List<Junk>): View {
        var size = 0L
        for (j in l) size += j.size
        val sel = l.count { it.file in selected }
        val state = if (sel == 0) 0 else if (sel == l.size) 2 else 1

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = dp(64)
        row.background = rr(C.SURFACE2, dpf(16f))
        row.isClickable = true
        row.press()

        val chk = checkView(state)
        chk.isClickable = true
        chk.contentDescription = (if (state == 0) tr("Seç: ") else tr("Seçimi kaldır: ")) + c.title
        chk.setOnClickListener {
            if (sel > 0) for (j in l) selected.remove(j.file) else for (j in l) selected.add(j.file)
            render()
        }
        row.addView(chk, lp(dp(52), dp(52)))

        val tx = LinearLayout(this)
        tx.orientation = LinearLayout.VERTICAL
        tx.addView(label(c.title, 15f, C.TEXT, true), lp(MP, WC))
        tx.addView(label(trf("%s öğe · %s · %s seçili", fmtNum(l.size), fmtSize(this, size), sel), 12f, C.TEXT2), lp(MP, WC, t = 2))
        row.addView(tx, lp(0, WC, weight = 1f))
        row.addView(IconView(this, Ico.CHEVRON, C.TEXT2), lp(dp(20), dp(20), l = 6, r = 12))
        row.contentDescription = trf("%s, %s öğe, %s seçili. Ayrıntı için dokun.", c.title, l.size, sel)
        row.setOnClickListener { showItems(c, l) }
        return row
    }

    private fun relPath(f: File?): String {
        if (f == null) return ""
        val p = f.absolutePath
        for (r in roots) {
            val rp = r.absolutePath
            if (p == rp) return "/"
            if (p.startsWith("$rp/")) return p.substring(rp.length)
        }
        return p
    }

    private fun showItems(c: JunkCat, list: List<Junk>) {
        val s = Sheet(this)
        s.title(c.title, c.desc)
        val sorted = list.sortedByDescending { it.size }
        for (j in sorted.take(MAX_LIST)) s.add(itemRow(j), 8)
        if (sorted.size > MAX_LIST) {
            s.text(trf("İlk %s öğe gösteriliyor. Kategorideki işaret düğmesi hepsini kapsar.", MAX_LIST), C.TEXT2, 12f)
        }
        s.button(tr("Tamam"), C.SURFACE2, C.TEXT) { s.dismiss() }
        s.onDismiss = { render() }
        s.show()
    }

    private fun itemRow(j: Junk): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = dp(56)
        row.isClickable = true
        row.press()
        val chk = FrameLayout(this)
        fun paint() {
            chk.removeAllViews()
            chk.addView(checkView(if (j.file in selected) 2 else 0), FrameLayout.LayoutParams(MP, MP))
        }
        paint()
        row.addView(chk, lp(dp(48), dp(48)))
        val tx = LinearLayout(this)
        tx.orientation = LinearLayout.VERTICAL
        val nm = label(if (j.isDir) trf("%s  (%s dosya)", j.file.name, j.count) else j.file.name, 14f, C.TEXT, true)
        nm.maxLines = 1
        nm.ellipsize = TextUtils.TruncateAt.MIDDLE
        val pth = label(relPath(j.file.parentFile), 11f, C.TEXT2)
        pth.maxLines = 1
        pth.ellipsize = TextUtils.TruncateAt.START
        tx.addView(nm, lp(MP, WC))
        tx.addView(pth, lp(MP, WC, t = 2))
        row.addView(tx, lp(0, WC, weight = 1f))
        row.addView(label(fmtSize(this, j.size), 13f, C.TEXT, true), lp(WC, WC, l = 8))
        row.contentDescription = j.file.name + ", " + fmtSize(this, j.size)
        row.setOnClickListener {
            if (!selected.add(j.file)) selected.remove(j.file)
            paint()
        }
        return row
    }

    private fun startScan() {
        if (scanning || deleting) return
        if (!Cleaner.hasAllFiles()) {
            askAllFiles()
            return
        }
        scanning = true
        result = null
        items = ArrayList()
        selected.clear()
        scanDirs = 0
        scanFiles = 0
        Cleaner.cancelled = false
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        render()
        val r = roots
        Thread {
            val res: ScanResult? = try {
                Cleaner.scan(r) { d, f ->
                    ui.post {
                        scanDirs = d
                        scanFiles = f
                        scanTv?.text = scanText()
                    }
                }
            } catch (e: Throwable) {
                null
            }
            ui.post { finishScan(res) }
        }.start()
    }

    private fun finishScan(res: ScanResult?) {
        if (isDestroyed) return
        scanning = false
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        result = res
        if (res == null) {
            toast(tr("Tarama sırasında bir hata oldu. Tekrar dene."))
        } else {
            items = ArrayList(res.items)
            for (j in items) if (j.cat.defaultOn) selected.add(j.file)
            if (res.cancelled) toast(tr("Tarama durduruldu. O ana kadar bulunanlar listelendi."))
        }
        render()
    }

    // ---------- silme ----------

    private fun askDelete() {
        val sel = selectedItems()
        if (sel.isEmpty() || deleting) return
        var bytes = 0L
        for (j in sel) bytes += j.size
        confirmDialog(
            this, tr("Seçilenler silinsin mi?"),
            trf("%s öğe (%s) kalıcı olarak silinecek. Çöp kutusuna gitmez, geri alınamaz.", fmtNum(sel.size), fmtSize(this, bytes)),
            tr("Evet, sil"), C.ROSE_D, Color.WHITE
        ) { runDelete(sel) }
    }

    private fun runDelete(sel: List<Junk>) {
        if (deleting) return
        deleting = true
        render()
        showBusy(tr("Siliniyor…"))
        val before = freeBytes()
        val r = roots
        Thread {
            val out = try { Cleaner.delete(r, sel) } catch (e: Throwable) { DeleteOutcome(emptyList(), sel.size, 0L) }
            // boş alan ölçümü, sistemin kayıtları güncellemesi için kısa bir bekleyişten sonra yapılır
            ui.postDelayed({ finishDelete(out, before, freeBytes()) }, 900)
        }.start()
    }

    private fun finishDelete(out: DeleteOutcome, before: Long, after: Long) {
        if (isDestroyed) return
        deleting = false
        val gone = HashSet<File>()
        for (j in out.deleted) gone.add(j.file)
        items.removeAll { it.file in gone }
        selected.removeAll(gone)
        val real = maxOf(0L, after - before)
        if (out.deleted.isNotEmpty()) {
            Repo.log("junk", out.deleted.size, out.bytes, real)
            Prefs.freed = Prefs.freed + out.bytes
            Prefs.freedMeasured = Prefs.freedMeasured + real
        }
        hideOverlay()
        render()
        showResult(tr("Temizlik bitti"), out.deleted.size, out.failed, out.bytes, before, after, real)
    }

    private fun hideOverlay() {
        val o = overlay ?: return
        root.removeView(o)
        overlay = null
        updateBar()
    }

    private fun showBusy(msg: String) {
        hideOverlay()
        val f = LinearLayout(this)
        f.orientation = LinearLayout.VERTICAL
        f.gravity = Gravity.CENTER
        f.background = C.bgDrawable()
        f.isClickable = true
        val t = label(msg, 18f, C.TEXT, true)
        t.gravity = Gravity.CENTER
        f.addView(t, lp(MP, WC))
        root.addView(f, FrameLayout.LayoutParams(MP, MP))
        overlay = f
        updateBar()
    }

    private fun kv(k: String, v: String): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.addView(label(k, 13f, C.TEXT2), lp(0, WC, weight = 1f))
        val vv = label(v, 14f, C.TEXT, true)
        vv.gravity = Gravity.END
        r.addView(vv, lp(WC, WC, l = 12))
        return r
    }

    private fun showResult(title: String, done: Int, failed: Int, expected: Long, before: Long, after: Long, real: Long) {
        hideOverlay()
        val f = LinearLayout(this)
        f.orientation = LinearLayout.VERTICAL
        f.gravity = Gravity.CENTER
        f.background = C.bgDrawable()
        f.setPadding(dp(24), dp(24), dp(24), dp(24))
        f.isClickable = true
        val ok = done > 0 && failed == 0
        val badge = IconView(this, if (ok) Ico.CHECK else Ico.INFO, if (ok) C.INK_ON_GREEN else C.INK_ON_AMBER)
        badge.setPadding(dp(22), dp(22), dp(22), dp(22))
        badge.background = circle(if (ok) C.GREEN else C.AMBER)
        f.addView(badge, lp(dp(88), dp(88)))
        val t = label(if (done > 0) trf("%s öğe silindi", fmtNum(done)) else tr("Hiçbir şey silinmedi"), 22f, C.TEXT, true)
        t.gravity = Gravity.CENTER
        f.addView(t, lp(MP, WC, t = 20))
        if (done > 0) {
            val card = cardBox(14)
            card.addView(kv(tr("Beklenen kazanç (öğe boyutları)"), fmtBytes(this, expected)), lp(MP, WC))
            card.addView(kv(tr("Gerçekten açılan alan (ölçülen)"), fmtBytes(this, real)), lp(MP, WC, t = 10))
            card.addView(kv(tr("Boş alan: önce → sonra"), fmtSize(this, before) + " → " + fmtSize(this, after)), lp(MP, WC, t = 10))
            f.addView(card, lp(MP, WC, t = 18))
            val n = label(
                tr("“Beklenen”, silinen öğelerin boyut toplamıdır. “Ölçülen”, telefonun boş alanındaki gerçek artıştır; telefon aynı anda başka şeyler yazıyorsa biraz farklı çıkabilir."),
                12f, C.TEXT2
            )
            n.setLineSpacing(0f, 1.15f)
            f.addView(n, lp(MP, WC, t = 12))
        }
        if (failed > 0) {
            f.addView(label(trf("%s öğe silinemedi (kilitli, kullanımda ya da izin yok).", fmtNum(failed)), 13f, C.ink(C.AMBER), true), lp(MP, WC, t = 12))
        }
        val okBtn = button(tr("Tamam"), C.VIOLET, Color.WHITE)
        okBtn.setOnClickListener { hideOverlay() }
        f.addView(okBtn, lp(MP, WC, t = 22))
        root.addView(f, FrameLayout.LayoutParams(MP, MP))
        overlay = f
        updateBar()
    }

    // ---------- uygulama önbellekleri ----------

    private fun askUsageAccess() {
        try {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:$packageName")))
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            } catch (e2: Exception) {
                toastLong(tr("Ayarlar → Uygulamalar → Özel erişim → Kullanım erişimi"))
            }
        }
    }

    private fun loadApps() {
        if (loadingApps || !Cleaner.hasUsageAccess(this)) return
        loadingApps = true
        Thread {
            val scan = Cleaner.queryAppCaches(this)
            val icons = HashMap<String, Drawable>()
            val pm = packageManager
            for (a in scan.apps) {
                try {
                    icons[a.pkg] = pm.getApplicationIcon(a.pkg)
                } catch (e: Exception) {
                }
            }
            ui.post {
                loadingApps = false
                if (!isDestroyed) {
                    appCaches = scan.apps
                    appDenied = scan.denied
                    appIcons = icons
                    render()
                }
            }
        }.start()
    }

    private fun openAppInfo(pkg: String) {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
        } catch (e: Exception) {
            toast(tr("Uygulama bilgisi açılamadı"))
        }
    }

    /** Telefon üreticisinin kendi temizlik uygulaması bu telefonda varsa onu bulur. */
    private fun findOemCleaner(): Pair<Intent, String>? {
        for (c in OemCleaners.candidates) {
            try {
                val i = packageManager.getLaunchIntentForPackage(c.first)
                if (i != null) return Pair(i, tr(c.second))
            } catch (e: Exception) {
            }
        }
        return null
    }

    private fun note(box: LinearLayout, text: String, topDp: Int, color: Int = C.TEXT2, size: Float = 13f) {
        val n = label(text, size, color)
        n.setLineSpacing(0f, 1.15f)
        box.addView(n, lp(MP, WC, t = topDp))
    }

    private fun appsCard(): View {
        val box = section(
            tr("Uygulama önbellekleri"),
            tr("Her uygulamanın yalnızca ÖNBELLEK boyutu (uygulama verisi, giriş bilgisi ve ayarlar sayılmaz). Önbellek silinince bunlar gitmez; uygulama ilk açılışta biraz yavaş olabilir.")
        )
        val list = appCaches
        when {
            !Cleaner.hasUsageAccess(this) -> usageAccessBlock(box)
            list == null -> {
                box.addView(label(tr("Okunuyor…"), 14f, C.TEXT2, true), lp(MP, WC, t = 14))
            }
            list.isEmpty() -> {
                if (appDenied > 0) {
                    note(box, trf("Android %d uygulamanın boyutunu vermedi. Kullanım erişimini kapatıp yeniden açmayı dene.", appDenied), 12, C.ink(C.AMBER))
                } else {
                    box.addView(label(tr("Önbellek tutan uygulama bulunamadı."), 14f, C.TEXT2, true), lp(MP, WC, t = 14))
                }
            }
            else -> {
                var total = 0L
                for (a in list) total += a.cache
                box.addView(
                    label(trf("Toplam önbellek: %s · %d uygulama", fmtSize(this, total), list.size), 16f, C.TEXT, true),
                    lp(MP, WC, t = 14)
                )
                if (appDenied > 0) {
                    note(box, trf("Not: Android %d uygulamanın boyutunu vermedi, onlar listede yok.", appDenied), 6)
                }
                if (guided.active) guidedBlock(box, list, total) else actionsBlock(box, list, total)
                box.addView(label(tr("Hepsi (büyükten küçüğe)"), 13f, C.TEXT2, true), lp(MP, WC, t = 16))
                for (a in list) box.addView(appRow(a), lp(MP, WC, t = 4))
            }
        }
        return box
    }

    /** Kullanım erişimi yoksa: neden gerektiği + (Android 13+) "kısıtlı ayar" engelini aşma adımları. */
    private fun usageAccessBlock(box: LinearLayout) {
        note(box, tr("Boyutları okumak için Android'in “Kullanım erişimi” izni gerekir. Sadece boyutları okurum; hiçbir şey kaydedilmez ya da gönderilmez."), 10)
        val b = button(tr("Kullanım erişimi ver"), C.VIOLET, Color.WHITE)
        b.setOnClickListener { askUsageAccess() }
        box.addView(b, lp(MP, WC, t = 14))
        if (Build.VERSION.SDK_INT >= 35) {
            val hint = cardBox(12)
            hint.background = rr(C.SURFACE2, dpf(14f))
            hint.addView(label(tr("Anahtar gri mi, ya da “Kısıtlı ayar” mı diyor?"), 14f, C.TEXT, true), lp(MP, WC))
            note(
                hint,
                tr("Android, Play Store dışından kurulan uygulamalarda bu izni böyle korur; uygulamanın zararlı olduğu anlamına gelmez. Açmak için:\n1) Yukarıdaki düğmeye bas, anahtarı açmayı dene (engel çıkacak).\n2) Aşağıdaki düğmeyle Uygulama bilgisini aç.\n3) Sağ üstteki ⋮ (üç nokta) → “Kısıtlanmış ayarlara izin ver” de.\n4) Geri dön, yukarıdaki düğmeye tekrar bas ve anahtarı aç."),
                8
            )
            val ab = button(tr("Uygulama bilgisini aç"), C.SURFACE2, C.TEXT)
            ab.setOnClickListener { openAppInfo(packageName) }
            hint.addView(ab, lp(MP, WC, t = 10))
            box.addView(hint, lp(MP, WC, t = 12))
        }
    }

    /** Rehber kapalıyken: tek dokunuşa en yakın dürüst seçenekler. */
    private fun actionsBlock(box: LinearLayout, list: List<AppCache>, total: Long) {
        note(
            box,
            tr("Android, hiçbir uygulamanın başka uygulamanın önbelleğini kendi başına silmesine izin vermez (Google bunu kapattı). Bu yüzden en kısa yollar:"),
            10
        )
        val o = oem
        if (o != null) {
            val b = button(trf("%s uygulamasını aç (tek dokunuşla temizleyebilir)", tr(o.second)), C.VIOLET, Color.WHITE)
            b.setOnClickListener {
                try {
                    startActivity(o.first)
                } catch (e: Exception) {
                    toast(tr("Açılamadı"))
                }
            }
            box.addView(b, lp(MP, WC, t = 12))
            note(box, tr("Çoğu telefonda üreticinin kendi aracında “Temizle” ya da “Optimize et” düğmesi bütün önbelleği tek seferde siler."), 6)
        }
        val g = button(tr("Sırayla temizle (rehberli)"), if (o != null) C.SURFACE2 else C.VIOLET, if (o != null) C.TEXT else Color.WHITE)
        g.setOnClickListener {
            guided.start(total)
            openNextGuided(list)
        }
        box.addView(g, lp(MP, WC, t = 10))
        val s = button(tr("Android'in toplu temizleme ekranını dene"), C.SURFACE2, C.TEXT)
        s.setOnClickListener {
            try {
                startActivity(Intent(StorageManager.ACTION_CLEAR_APP_CACHE))
            } catch (e: Exception) {
                toastLong(tr("Bu telefon toplu önbellek temizlemeyi uygulamalara açmıyor. “Sırayla temizle” ya da telefonun kendi aracını kullan."))
            }
        }
        box.addView(s, lp(MP, WC, t = 8))
    }

    /** Rehber açıkken: ölçülen kazanç + sıradaki uygulama. */
    private fun guidedBlock(box: LinearLayout, list: List<AppCache>, total: Long) {
        val card = cardBox(12)
        card.background = rr((C.VIOLET and 0x00FFFFFF) or 0x26000000, dpf(14f))
        val nxt = guided.next(list)
        card.addView(label(trf("Temizlenen (ölçülen): %s", fmtBytes(this, guided.freed(total))), 15f, C.TEXT, true), lp(MP, WC))
        if (nxt == null) {
            note(card, tr("Hepsi bitti. Listede kalanlar temizlenmemiş ya da Android'in tekrar oluşturduğu önbellekler."), 6)
        } else {
            note(card, trf("Sıradaki: %s (%s) · kalan: %d uygulama", nxt.label, fmtSize(this, nxt.cache), guided.remaining(list)), 6, C.TEXT)
            note(card, tr("Açılan ekranda: Depolama → Önbelleği temizle → Geri tuşu. Buraya dönünce liste kendiliğinden yenilenir."), 6)
            val b = button(trf("Sıradakini aç: %s", nxt.label), C.VIOLET, Color.WHITE)
            b.setOnClickListener { openNextGuided(list) }
            card.addView(b, lp(MP, WC, t = 10))
        }
        val e = button(tr("Rehberi bitir"), C.SURFACE2, C.TEXT)
        e.setOnClickListener {
            guided.stop()
            render()
        }
        card.addView(e, lp(MP, WC, t = 8))
        box.addView(card, lp(MP, WC, t = 12))
    }

    private fun openNextGuided(list: List<AppCache>) {
        val nxt = guided.next(list)
        if (nxt == null) {
            render()
            return
        }
        guided.markOpened(nxt.pkg)
        openAppInfo(nxt.pkg)
    }

    private fun appRow(a: AppCache): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = dp(56)
        row.isClickable = true
        row.press()
        val ic = ImageView(this)
        val d = appIcons[a.pkg]
        if (d != null) ic.setImageDrawable(d)
        row.addView(ic, lp(dp(40), dp(40)))
        val nm = label(a.label, 14f, C.TEXT, true)
        nm.maxLines = 1
        nm.ellipsize = TextUtils.TruncateAt.END
        row.addView(nm, lp(0, WC, l = 12, weight = 1f))
        row.addView(label(fmtSize(this, a.cache), 13f, C.ink(C.VIOLET), true), lp(WC, WC, l = 8))
        row.addView(IconView(this, Ico.CHEVRON, C.TEXT2), lp(dp(20), dp(20), l = 6))
        row.contentDescription = trf("%s, önbellek %s. Uygulama bilgisini aç.", a.label, fmtSize(this, a.cache))
        row.setOnClickListener {
            if (guided.active) guided.markOpened(a.pkg)
            openAppInfo(a.pkg)
        }
        return row
    }

    // ---------- kendi önbelleğimiz ----------

    private fun ownCard(): View {
        val size = Cleaner.ownCacheSize(this)
        val box = section(tr("Bu uygulamanın önbelleği"), tr("Swipe Clean'in geçici dosyaları. Silinirse kendiliğinden yeniden oluşur; galerine dokunmaz."))
        box.addView(label(trf("Şu an: %s", fmtBytes(this, size)), 15f, C.TEXT, true), lp(MP, WC, t = 12))
        val b = button(if (clearingOwn) tr("Temizleniyor…") else tr("Önbelleği temizle"), C.SURFACE2, C.TEXT)
        val can = size > 0L && !clearingOwn
        b.alpha = if (can) 1f else 0.5f
        b.setOnClickListener {
            if (AppState.togetherActive) {
                toast(tr("Birlikte odası açıkken temizlenemez"))
            } else if (can) {
                clearOwn()
            }
        }
        box.addView(b, lp(MP, WC, t = 12))
        return box
    }

    private fun clearOwn() {
        clearingOwn = true
        render()
        try { Glide.get(applicationContext).clearMemory() } catch (e: Exception) { }
        Thread {
            try { Glide.get(applicationContext).clearDiskCache() } catch (e: Exception) { }
            val r = Cleaner.clearOwnCache(applicationContext)
            ui.post {
                clearingOwn = false
                if (!isDestroyed) {
                    if (r.first > 0L) {
                        Repo.log("cache", r.second, r.first, r.first)
                        toast(trf("%s önbellek temizlendi", fmtBytes(this, r.first)))
                    } else {
                        toast(tr("Temizlenecek önbellek yoktu"))
                    }
                    render()
                }
            }
        }.start()
    }

    companion object {
        private const val MAX_LIST = 300
    }
}
