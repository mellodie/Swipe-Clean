package com.swipeclean.app

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView

/**
 * Ana ekran: izin → yükleme → 4 sekme (Galeri, Akıllı, İstatistik, Birlikte).
 * Dosya silme burada yapılmaz; silinecekler listesi ayrı ekranda (ReviewActivity) son kez kontrol edilir.
 */
class MainActivity : Activity() {
    private enum class Screen { WELCOME, DENIED, LOADING, EMPTY, READY }

    private class TabSpec(val title: String, val ico: Ico)

    private val tabs = ArrayList<TabSpec>()
    private var screen = Screen.WELCOME
    private var tab = 0
    private var loading = false
    private var loaded = false
    private var needsRefresh = false
    private var askedOnce = false
    private val scrollPos = IntArray(8)
    private var scroll: ScrollView? = null

    private lateinit var content: FrameLayout
    private lateinit var navBar: LinearLayout
    private lateinit var stagedBar: LinearLayout
    private lateinit var stagedTv: TextView

    private lateinit var home: HomeTab
    private lateinit var smart: SmartTab
    private lateinit var stats: StatsTab

    private var themeStamp = ""

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Prefs.init(this)
        Repo.init(this)
        Theme.apply(this)
        themeStamp = Theme.stamp(this)
        home = HomeTab(this)
        smart = SmartTab(this)
        stats = StatsTab(this)
        tabs.add(TabSpec(tr("Galeri"), Ico.GRID))
        tabs.add(TabSpec(tr("Akıllı"), Ico.SPARK))
        tabs.add(TabSpec(tr("İstatistik"), Ico.CHART))
        screen = if (hasAccess()) Screen.LOADING else Screen.WELCOME
        buildShell()
        render()
    }

    override fun onRestart() {
        super.onRestart()
        // başka bir ekrandan ya da uygulamadan dönünce galeri yeniden okunur (dışarıda silinen/eklenen dosyalar için)
        needsRefresh = true
    }

    override fun onResume() {
        super.onResume()
        if (themeChanged(themeStamp)) return
        Analyzer.onProgress = { p -> if (screen == Screen.READY && tab == TAB_SMART) smart.onProgress(p) }
        Analyzer.onDone = { if (!isFinishing && !isDestroyed) render() }
        route()
    }

    override fun onPause() {
        super.onPause()
        Analyzer.onProgress = null
        Analyzer.onDone = null
    }

    // ---------- izin ----------

    private fun granted(p: String): Boolean = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun hasAccess(): Boolean = when {
        Build.VERSION.SDK_INT >= 34 -> granted(P_IMG) || granted(P_VID) || granted(P_SEL)
        Build.VERSION.SDK_INT >= 33 -> granted(P_IMG) || granted(P_VID)
        else -> granted(P_EXT)
    }

    /** Android 14+ "seçili fotoğraflar" gibi sınırlı erişim. */
    fun partialOnly(): Boolean =
        Build.VERSION.SDK_INT >= 33 && hasAccess() && !(granted(P_IMG) && granted(P_VID))

    fun requestAccess() {
        askedOnce = true
        val perms = when {
            Build.VERSION.SDK_INT >= 34 -> arrayOf(P_IMG, P_VID, P_SEL)
            Build.VERSION.SDK_INT >= 33 -> arrayOf(P_IMG, P_VID)
            else -> arrayOf(P_EXT)
        }
        requestPermissions(perms, REQ_MEDIA)
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (code != REQ_MEDIA) return
        if (hasAccess() && partialOnly() && loaded) {
            toastLong(tr("Tam erişim için: Ayarlar → İzinler → Fotoğraflar ve videolar → Tümüne izin ver"))
        }
        if (hasAccess()) needsRefresh = true
        route()
    }

    private fun openAppSettings() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        } catch (e: Exception) {
            toast(tr("Ayarlar açılamadı"))
        }
    }

    // ---------- akış ----------

    private fun route() {
        if (isFinishing || isDestroyed) return
        if (!hasAccess()) {
            loaded = false
            screen = if (askedOnce) Screen.DENIED else Screen.WELCOME
            render()
            return
        }
        if (!loaded || Repo.dirty || needsRefresh) {
            startLoad()
        } else {
            screen = if (Repo.items.isEmpty()) Screen.EMPTY else Screen.READY
            render()
        }
    }

    private fun startLoad() {
        if (loading) return
        loading = true
        needsRefresh = false
        if (!loaded) {
            screen = Screen.LOADING
            render()
        }
        Repo.load {
            loading = false
            loaded = true
            if (!isFinishing && !isDestroyed) {
                screen = if (Repo.items.isEmpty()) Screen.EMPTY else Screen.READY
                render()
                Insights.rebuild { if (!isFinishing && !isDestroyed) render() }
            }
        }
    }

    // ---------- ana ekranın dışarıya açtığı işler (sekmeler kullanır) ----------

    fun rerender() = render()

    fun openScope(sc: Scope, startId: Long = -1L) {
        startActivity(sc.intent(this, startId))
    }

    fun openStaged() {
        startActivity(Intent(this, ReviewActivity::class.java))
    }

    fun openTrash() {
        val i = Intent(this, ReviewActivity::class.java)
        i.putExtra("mode", "trash")
        startActivity(i)
    }

    fun openGoal() {
        GoalUi.showSheet(this) { render() }
    }

    fun openSettings() {
        SettingsUi.show(this) { afterReset() }
    }

    private fun afterReset() {
        Insights.rebuild { }
        recreate()
    }

    /** Her sekmenin üstündeki başlık + ayarlar düğmesi. */
    fun header(title: String, sub: String?): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(8), 0, dp(4))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(label(title, 28f, C.TEXT, true), lp(MP, WC))
        if (sub != null) {
            val s = label(sub, 13f, C.TEXT2)
            s.setLineSpacing(0f, 1.1f)
            col.addView(s, lp(MP, WC, t = 2))
        }
        row.addView(col, lp(0, WC, weight = 1f))
        val b = iconBtn(Ico.SLIDERS, tr("Ayarlar"))
        b.setOnClickListener { openSettings() }
        row.addView(b, lp(dp(48), dp(48), l = 8))
        return row
    }

    // ---------- iskelet ----------

    private fun buildShell() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        content = FrameLayout(this)
        root.addView(content, lp(MP, 0, weight = 1f))

        stagedBar = LinearLayout(this)
        stagedBar.orientation = LinearLayout.HORIZONTAL
        stagedBar.gravity = Gravity.CENTER_VERTICAL
        stagedBar.setPadding(dp(16), dp(8), dp(12), dp(8))
        stagedBar.minimumHeight = dp(56)
        stagedBar.setBackgroundColor(C.CARD)
        stagedBar.isClickable = true
        stagedBar.press()
        val ic = IconView(this, Ico.CLOSE, Color.WHITE)
        ic.setPadding(dp(7), dp(7), dp(7), dp(7))
        ic.background = circle(C.ROSE_D)
        stagedBar.addView(ic, lp(dp(30), dp(30)))
        stagedTv = label("", 14f, C.TEXT, true)
        stagedBar.addView(stagedTv, lp(0, WC, l = 12, weight = 1f))
        stagedBar.addView(label(tr("İncele"), 14f, C.ink(C.VIOLET), true).also { it.setPadding(dp(8), dp(10), dp(8), dp(10)) }, lp(WC, WC))
        stagedBar.setOnClickListener { openStaged() }
        stagedBar.visibility = View.GONE
        root.addView(stagedBar, lp(MP, WC))

        navBar = LinearLayout(this)
        navBar.orientation = LinearLayout.HORIZONTAL
        navBar.setBackgroundColor(C.CARD)
        root.addView(navBar, lp(MP, WC))
        setContentView(root)
    }

    private fun buildNav() {
        navBar.removeAllViews()
        for (i in tabs.indices) {
            val t = tabs[i]
            val sel = i == tab
            val item = LinearLayout(this)
            item.orientation = LinearLayout.VERTICAL
            item.gravity = Gravity.CENTER_HORIZONTAL
            item.minimumHeight = dp(64)
            item.setPadding(0, dp(8), 0, dp(8))
            val wrap = FrameLayout(this)
            if (sel) wrap.background = rr((C.VIOLET and 0x00FFFFFF) or 0x33000000, dpf(16f))
            wrap.addView(IconView(this, t.ico, if (sel) C.ink(C.VIOLET) else C.TEXT2), FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
            item.addView(wrap, lp(dp(60), dp(32)))
            item.addView(label(t.title, 11f, if (sel) C.TEXT else C.TEXT2, sel), lp(WC, WC, t = 3))
            item.isClickable = true
            item.isFocusable = true
            item.press()
            item.contentDescription = t.title + if (sel) tr(", seçili") else ""
            item.setOnClickListener { selectTab(i) }
            navBar.addView(item, lp(0, WC, weight = 1f))
        }
    }

    private fun selectTab(i: Int) {
        if (i == tab) {
            // aynı sekmeye tekrar dokunmak en üste götürür
            scrollPos[tab] = 0
            scroll?.smoothScrollTo(0, 0)
            return
        }
        saveScroll()
        tab = i
        render()
    }

    private fun saveScroll() {
        val s = scroll
        if (s != null) scrollPos[tab] = s.scrollY
    }

    // ---------- çizim ----------

    private fun render() {
        if (isFinishing || isDestroyed) return
        saveScroll()
        scroll = null
        content.removeAllViews()
        when (screen) {
            Screen.WELCOME -> content.addView(welcomeView())
            Screen.DENIED -> content.addView(deniedView())
            Screen.LOADING -> content.addView(loadingView())
            Screen.EMPTY -> content.addView(emptyView())
            Screen.READY -> content.addView(tabView())
        }
        val ready = screen == Screen.READY
        navBar.visibility = if (ready) View.VISIBLE else View.GONE
        if (ready) buildNav()
        val n = Repo.stagedCount
        if (ready && n > 0) {
            stagedTv.text = trf("Silinecekler: %s dosya · %s", fmtNum(n), fmtSize(this, Repo.stagedBytes))
            stagedBar.contentDescription = trf("%s. İncelemek için dokun.", stagedTv.text.toString())
            stagedBar.visibility = View.VISIBLE
        } else {
            stagedBar.visibility = View.GONE
        }
    }

    private fun tabView(): View {
        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(8), dp(16), dp(28))
        when (tab) {
            TAB_HOME -> home.build(col)
            TAB_SMART -> smart.build(col)
            else -> stats.build(col)
        }
        sv.addView(col, FrameLayout.LayoutParams(MP, WC))
        sv.restoreScroll(scrollPos[tab])
        scroll = sv
        return sv
    }

    private fun centered(): Pair<ScrollView, LinearLayout> {
        val sv = ScrollView(this)
        sv.isFillViewport = true
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER
        col.setPadding(dp(28), dp(28), dp(28), dp(28))
        sv.addView(col, FrameLayout.LayoutParams(MP, MP))
        return Pair(sv, col)
    }

    private fun bullet(ico: Ico, text: String): View {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        val ic = IconView(this, ico, C.ink(C.VIOLET))
        ic.setPadding(dp(8), dp(8), dp(8), dp(8))
        ic.background = circle((C.VIOLET and 0x00FFFFFF) or 0x26000000)
        r.addView(ic, lp(dp(38), dp(38)))
        val t = label(text, 14f, C.TEXT)
        t.setLineSpacing(0f, 1.1f)
        r.addView(t, lp(0, WC, l = 12, weight = 1f))
        return r
    }

    private fun welcomeView(): View {
        val (sv, col) = centered()
        val logo = IconView(this, Ico.GRID, C.onAccent)
        logo.setPadding(dp(22), dp(22), dp(22), dp(22))
        logo.background = circle(C.VIOLET)
        col.addView(logo, lp(dp(88), dp(88)))
        val t = label("Swipe Clean", 30f, C.TEXT, true)
        t.gravity = Gravity.CENTER
        col.addView(t, lp(MP, WC, t = 20))
        val s = label(tr("Galerini sağa sola kaydırarak temizle."), 15f, C.TEXT2)
        s.gravity = Gravity.CENTER
        col.addView(s, lp(MP, WC, t = 6))
        col.addView(bullet(Ico.LOCK, tr("Hiçbir dosya senin onayın olmadan silinmez.")), lp(MP, WC, t = 28))
        col.addView(bullet(Ico.CHECK, tr("Silmeden önce “Silinecekler” listesinde son kez kontrol edersin.")), lp(MP, WC, t = 12))
        col.addView(bullet(Ico.PHONE, tr("Çalışmak için internet gerekmez. Dosyaların telefonundan çıkmaz.")), lp(MP, WC, t = 12))
        val why = label(tr("Fotoğraf ve videolarını gösterebilmem için galeri erişimine ihtiyacım var."), 13f, C.TEXT2)
        why.gravity = Gravity.CENTER
        why.setLineSpacing(0f, 1.1f)
        col.addView(why, lp(MP, WC, t = 28))
        val b = button(tr("Galeriye erişim ver"), C.VIOLET, Color.WHITE)
        b.setOnClickListener { requestAccess() }
        col.addView(b, lp(MP, WC, t = 14))
        return sv
    }

    private fun deniedView(): View {
        val (sv, col) = centered()
        val ic = IconView(this, Ico.LOCK, C.INK_ON_AMBER)
        ic.setPadding(dp(20), dp(20), dp(20), dp(20))
        ic.background = circle(C.AMBER)
        col.addView(ic, lp(dp(80), dp(80)))
        val t = label(tr("Galeri erişimi kapalı"), 22f, C.TEXT, true)
        t.gravity = Gravity.CENTER
        col.addView(t, lp(MP, WC, t = 20))
        val d = label(
            tr("Fotoğraf ve videoları gösterebilmek için erişim gerekli. İzin penceresi açılmazsa Ayarlar'dan aç: İzinler → Fotoğraflar ve videolar → İzin ver."),
            14f, C.TEXT2
        )
        d.gravity = Gravity.CENTER
        d.setLineSpacing(0f, 1.15f)
        col.addView(d, lp(MP, WC, t = 10))
        val b = button(tr("Tekrar dene"), C.VIOLET, Color.WHITE)
        b.setOnClickListener { requestAccess() }
        col.addView(b, lp(MP, WC, t = 24))
        val s = button(tr("Ayarları aç"), C.SURFACE2, C.TEXT)
        s.setOnClickListener { openAppSettings() }
        col.addView(s, lp(MP, WC, t = 10))
        return sv
    }

    private fun loadingView(): View {
        val (sv, col) = centered()
        val pb = ProgressBar(this)
        pb.isIndeterminate = true
        pb.indeterminateTintList = ColorStateList.valueOf(C.VIOLET)
        col.addView(pb, lp(dp(48), dp(48)))
        val t = label(tr("Galerin okunuyor…"), 16f, C.TEXT2)
        t.gravity = Gravity.CENTER
        col.addView(t, lp(MP, WC, t = 16))
        return sv
    }

    private fun emptyView(): View {
        val (sv, col) = centered()
        val ic = IconView(this, Ico.GRID, C.TEXT2)
        ic.setPadding(dp(20), dp(20), dp(20), dp(20))
        ic.background = circle(C.SURFACE2)
        col.addView(ic, lp(dp(80), dp(80)))
        val t = label(tr("Fotoğraf ya da video bulunamadı"), 20f, C.TEXT, true)
        t.gravity = Gravity.CENTER
        col.addView(t, lp(MP, WC, t = 20))
        val msg = if (partialOnly()) tr("Sınırlı erişim açık ve hiç dosya seçilmemiş olabilir. Tam erişim verirsen bütün galerin görünür.")
        else tr("Galeride dosya yoksa ya da okunamadıysa tekrar dene.")
        val d = label(msg, 14f, C.TEXT2)
        d.gravity = Gravity.CENTER
        d.setLineSpacing(0f, 1.15f)
        col.addView(d, lp(MP, WC, t = 10))
        val b = button(tr("Yenile"), C.VIOLET, Color.WHITE)
        b.setOnClickListener {
            needsRefresh = true
            route()
        }
        col.addView(b, lp(MP, WC, t = 24))
        if (partialOnly()) {
            val s = button(tr("Erişimi genişlet"), C.SURFACE2, C.TEXT)
            s.setOnClickListener { requestAccess() }
            col.addView(s, lp(MP, WC, t = 10))
        }
        return sv
    }

    companion object {
        private const val REQ_MEDIA = 11
        private const val TAB_HOME = 0
        private const val TAB_SMART = 1
        private const val P_IMG = "android.permission.READ_MEDIA_IMAGES"
        private const val P_VID = "android.permission.READ_MEDIA_VIDEO"
        private const val P_SEL = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
        private const val P_EXT = "android.permission.READ_EXTERNAL_STORAGE"
    }
}
