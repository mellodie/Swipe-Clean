package com.swipeclean.app

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

private const val K_FILL = 0
private const val K_AUTO = 1
private const val K_SOLID = 2

/** Elle değiştirilen temanın adı: hiçbir hazır temayla eşleşmez, o yüzden hiçbir hazır tema seçili görünmez. */
private const val CUSTOM = "Özel"

/** Düzenlenebilir renk yuvaları. Adlar ve açıklamalar Türkçe anahtardır; ekranda tr() ile gösterilir. */
private enum class Slot(val title: String, val hint: String, val kind: Int) {
    BG(trKey("Arka plan"), trKey("Ekranın zemini"), K_FILL),
    CARD(trKey("Kartlar"), trKey("Kartlar, alt çubuklar, pencereler"), K_FILL),
    ACCENT(trKey("Vurgu"), trKey("Ana düğmeler, seçili sekmeler"), K_FILL),
    TEXT(trKey("Yazı"), trKey("Başlıklar ve ana yazılar"), K_AUTO),
    TEXT2(trKey("Soluk yazı"), trKey("Açıklamalar ve küçük yazılar"), K_AUTO),
    SURFACE2(trKey("İkinci yüzey"), trKey("Seçilmemiş düğmeler ve ayraçlar"), K_AUTO),
    GREEN(trKey("Sakla rengi"), trKey("Saklanan dosyalar, başarılı işlemler"), K_SOLID),
    ROSE(trKey("Sil rengi"), trKey("Silinecek dosyalar, uyarılar"), K_SOLID),
    AMBER(trKey("Sonra bak rengi"), trKey("Ertelenenler, dikkat"), K_SOLID),
    PINK(trKey("Favori rengi"), trKey("Favoriler"), K_SOLID),
    BLUE(trKey("Bilgi rengi"), trKey("Bilgi etiketleri"), K_SOLID)
}

/**
 * Tema düzenleyici: hazır temalar, renk renk ayar, düz ya da geçişli (2-3 renk, 8 yön) seçim.
 * Üstteki önizleme, "Uygula"ya basmadan sonucu gösterir. Kaydedilen tema [Prefs.themeSpec]'te durur.
 */
class ThemeActivity : Activity() {
    private lateinit var work: ThemeSpec
    private lateinit var preview: ThemePreview
    private lateinit var list: LinearLayout
    private lateinit var scroll: ScrollView
    private var warnBox: LinearLayout? = null

    private var openSlot: Slot? = null
    private var stop = 0
    private var dirty = false
    private var themeStamp = ""
    private var picker: ColorPicker? = null
    private var activeFill: Fill? = null

    private val headSwatch = HashMap<Slot, View>()
    private val headSub = HashMap<Slot, TextView>()
    private val cardView = HashMap<Slot, View>()
    private val presetTiles = ArrayList<Pair<ThemeSpec, View>>()
    private val stopOuter = ArrayList<View>()
    private val stopInner = ArrayList<View>()
    private val dirOuter = ArrayList<View>()
    private val dirInner = ArrayList<View>()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Prefs.init(this)
        Theme.apply(this)
        themeStamp = Theme.stamp(this)
        val restored = b?.getString("work")?.let { ThemeSpec.decode(it) }
        work = restored ?: Theme.spec() ?: Presets.forMode(Theme.isDark(this))
        dirty = b?.getBoolean("dirty", false) ?: false
        val on = b?.getString("open")
        openSlot = Slot.values().firstOrNull { it.name == on }
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        if (themeChanged(themeStamp)) return
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("work", work.encode())
        out.putBoolean("dirty", dirty)
        out.putString("open", openSlot?.name)
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (!dirty) {
            super.onBackPressed()
            return
        }
        confirmDialog(
            this, tr("Çıkılsın mı?"), tr("Yaptığın değişiklikler kaydedilmedi."),
            tr("Çık"), C.ROSE_D, Color.WHITE
        ) { finish() }
    }

    // ---------- ekran ----------

    private fun buildUi() {
        val root = FrameLayout(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        root.addView(col, FrameLayout.LayoutParams(MP, MP))

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(6), dp(4), dp(12), dp(4))
        val back = iconBtn(Ico.BACK, tr("Geri"))
        back.setOnClickListener { onBackPressed() }
        bar.addView(back, lp(dp(48), dp(48)))
        bar.addView(label(tr("Tema"), 18f, C.TEXT, true), lp(0, WC, l = 4, weight = 1f))
        col.addView(bar, lp(MP, WC))

        preview = ThemePreview(this)
        col.addView(preview, lp(MP, WC, l = 16, t = 2, r = 16))

        scroll = ScrollView(this)
        list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(16), dp(14), dp(16), dp(20))
        scroll.addView(list, FrameLayout.LayoutParams(MP, WC))
        col.addView(scroll, lp(MP, 0, weight = 1f))

        val bottom = LinearLayout(this)
        bottom.orientation = LinearLayout.VERTICAL
        bottom.setPadding(dp(16), dp(10), dp(16), dp(12))
        bottom.setBackgroundColor(C.CARD)
        val ok = button(tr("Uygula"), C.VIOLET, Color.WHITE)
        ok.setOnClickListener { apply() }
        bottom.addView(ok, lp(MP, WC))
        col.addView(bottom, lp(MP, WC))

        setContentView(root)
        renderList()
    }

    /** Listeyi baştan kurar. Yalnızca yapı değişince (tema seç, satır aç/kapa, düz/geçişli, renk sayısı) çağrılır. */
    private fun renderList() {
        list.removeAllViews()
        headSwatch.clear()
        headSub.clear()
        cardView.clear()
        presetTiles.clear()
        stopOuter.clear()
        stopInner.clear()
        dirOuter.clear()
        dirInner.clear()
        picker = null
        activeFill = null

        list.addView(sectionTitle(tr("Hazır temalar")), lp(MP, WC))
        list.addView(presetRow(), lp(MP, WC, t = 10))

        list.addView(sectionTitle(tr("Renkler")), lp(MP, WC, t = 22))
        list.addView(label(tr("Bir satıra dokun, rengi ayarla. Üstteki önizleme anında değişir."), 12f, C.TEXT2), lp(MP, WC, t = 6))
        for (s in Slot.values()) list.addView(slotCard(s), lp(MP, WC, t = 10))

        list.addView(sectionTitle(tr("Okunabilirlik kontrolü")), lp(MP, WC, t = 22))
        val wb = LinearLayout(this)
        wb.orientation = LinearLayout.VERTICAL
        wb.setPadding(dp(14), dp(12), dp(14), dp(12))
        wb.background = rr(C.CARD, dpf(18f))
        warnBox = wb
        list.addView(wb, lp(MP, WC, t = 10))

        if (Theme.spec() != null) {
            val reset = button(tr("Standart temaya dön"), C.SURFACE2, C.TEXT)
            reset.setOnClickListener { resetToStandard() }
            list.addView(reset, lp(MP, WC, t = 22))
        }

        refreshLight()
        styleTiles()
    }

    // ---------- hazır temalar ----------

    private fun presetRow(): View {
        val hs = HorizontalScrollView(this)
        hs.isHorizontalScrollBarEnabled = false
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, dp(3), 0, dp(3))
        for (p in Presets.all()) row.addView(presetTile(p), lp(WC, WC, r = 10))
        hs.addView(row, FrameLayout.LayoutParams(WC, WC))
        return hs
    }

    private fun presetTile(p: ThemeSpec): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER_HORIZONTAL
        box.isClickable = true
        box.contentDescription = tr(p.name)

        val outer = FrameLayout(this)
        outer.setPadding(dp(3), dp(3), dp(3), dp(3))
        val face = FrameLayout(this)
        face.background = fillDrawable(p.bg, dpf(12f))
        val cardBit = View(this)
        cardBit.background = fillDrawable(p.card, dpf(6f))
        val cl = FrameLayout.LayoutParams(dp(54), dp(24), Gravity.TOP or Gravity.START)
        cl.setMargins(dp(8), dp(8), 0, 0)
        face.addView(cardBit, cl)
        val accBit = View(this)
        accBit.background = fillDrawable(p.accent, dpf(8f))
        val al = FrameLayout.LayoutParams(dp(40), dp(14), Gravity.BOTTOM or Gravity.START)
        al.setMargins(dp(8), 0, 0, dp(8))
        face.addView(accBit, al)
        outer.addView(face, FrameLayout.LayoutParams(dp(92), dp(62)))

        box.addView(outer, lp(WC, WC))
        box.addView(label(tr(p.name), 12f, C.TEXT, true), lp(WC, WC, t = 4))
        box.setOnClickListener { pickPreset(p) }
        box.press()
        presetTiles.add(Pair(p, outer))
        return box
    }

    private fun styleTiles() {
        for (t in presetTiles) {
            val on = t.first.name == work.name
            t.second.background = if (on) solidShape(Color.TRANSPARENT, dpf(15f), C.ink(C.VIOLET), dp(2)) else null
        }
    }

    private fun pickPreset(p: ThemeSpec) {
        work = p.copy()
        dirty = true
        openSlot = null
        stop = 0
        renderList()
        preview.show(work)
    }

    // ---------- renk satırları ----------

    private fun fillOf(s: Slot): Fill = when (s) {
        Slot.BG -> work.bg
        Slot.CARD -> work.card
        else -> work.accent
    }

    private fun valueOf(s: Slot): Int = when (s) {
        Slot.TEXT -> work.text
        Slot.TEXT2 -> work.text2
        Slot.SURFACE2 -> work.surface2
        Slot.GREEN -> work.green
        Slot.ROSE -> work.rose
        Slot.AMBER -> work.amber
        Slot.PINK -> work.pink
        Slot.BLUE -> work.blue
        else -> 0
    }

    private fun setValue(s: Slot, c: Int) {
        when (s) {
            Slot.TEXT -> work.text = c
            Slot.TEXT2 -> work.text2 = c
            Slot.SURFACE2 -> work.surface2 = c
            Slot.GREEN -> work.green = c
            Slot.ROSE -> work.rose = c
            Slot.AMBER -> work.amber = c
            Slot.PINK -> work.pink = c
            Slot.BLUE -> work.blue = c
            else -> {}
        }
    }

    private fun autoColor(s: Slot, r: Resolved): Int = when (s) {
        Slot.TEXT -> r.text
        Slot.TEXT2 -> r.text2
        else -> r.surface2
    }

    private fun setStop(f: Fill, i: Int, c: Int) {
        if (!f.gradient) {
            f.c1 = c
            f.c2 = c
        } else when (i) {
            0 -> f.c1 = c
            1 -> f.c2 = c
            else -> f.c3 = c
        }
    }

    private fun line(): Int = Col.mix(C.CARD, C.TEXT, 0.3)

    private fun swatchBg(s: Slot, r: Resolved) = when (s.kind) {
        K_FILL -> fillDrawable(fillOf(s), dpf(10f), line(), dp(1))
        K_AUTO -> solidShape(if (valueOf(s) == 0) autoColor(s, r) else valueOf(s), dpf(10f), line(), dp(1))
        else -> solidShape(valueOf(s), dpf(10f), line(), dp(1))
    }

    private fun valueText(s: Slot): String = when (s.kind) {
        K_FILL -> {
            val f = fillOf(s)
            if (f.gradient) trf("Geçişli · %d renk", f.stops().size) else trf("Düz · %s", Col.hex(f.c1))
        }
        K_AUTO -> if (valueOf(s) == 0) tr("Otomatik") else Col.hex(valueOf(s))
        else -> Col.hex(valueOf(s))
    }

    private fun slotCard(s: Slot): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = rr(C.CARD, dpf(18f))

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.minimumHeight = dp(64)
        head.setPadding(dp(14), dp(10), dp(10), dp(10))
        val sw = View(this)
        headSwatch[s] = sw
        head.addView(sw, lp(dp(40), dp(40)))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(label(tr(s.title), 15f, C.TEXT, true), lp(MP, WC))
        val sub = label("", 12f, C.TEXT2)
        headSub[s] = sub
        col.addView(sub, lp(MP, WC, t = 2))
        head.addView(col, lp(0, WC, l = 12, weight = 1f))
        val chev = IconView(this, Ico.CHEVRON, C.TEXT2)
        chev.rotation = if (openSlot == s) 90f else 0f
        head.addView(chev, lp(dp(24), dp(24)))
        head.isClickable = true
        head.isFocusable = true
        head.contentDescription = tr(s.title) + ". " + tr(s.hint)
        head.setOnClickListener { toggle(s) }
        card.addView(head, lp(MP, WC))

        if (openSlot == s) card.addView(buildEditor(s), lp(MP, WC, l = 14, r = 14, b = 14))
        cardView[s] = card
        return card
    }

    private fun toggle(s: Slot) {
        openSlot = if (openSlot == s) null else s
        stop = 0
        renderList()
        val v = cardView[openSlot ?: return]
        if (v != null) scroll.post { scroll.smoothScrollTo(0, maxOf(0, v.top - dp(8))) }
    }

    // ---------- seçili satırın düzenleyicisi ----------

    private fun buildEditor(s: Slot): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        val pk = ColorPicker(this)
        picker = pk
        pk.onChange = { c -> onPick(s, c) }

        when (s.kind) {
            K_FILL -> {
                val f = fillOf(s)
                box.addView(
                    SettingsUi.chipRow(this, listOf(tr("Düz renk"), tr("Geçişli")), if (f.gradient) 1 else 0) { i -> setGradient(f, i == 1) },
                    lp(MP, WC)
                )
                if (f.gradient) {
                    activeFill = f
                    box.addView(small(tr("Geçiş yönü")), lp(MP, WC, t = 16))
                    box.addView(dirGrid(f), lp(MP, WC, t = 6))
                    box.addView(small(tr("Kaç renk olsun?")), lp(MP, WC, t = 14))
                    box.addView(
                        SettingsUi.chipRow(this, listOf(tr("2 renk"), tr("3 renk")), if (f.c3 != 0) 1 else 0) { i -> setStops(f, i + 2) },
                        lp(MP, WC, t = 8)
                    )
                    box.addView(small(tr("Renkler: birine dokun, aşağıdan ayarla")), lp(MP, WC, t = 14))
                    box.addView(stopRow(f), lp(MP, WC, t = 6))
                }
                stop = stop.coerceIn(0, f.stops().size - 1)
                pk.setColor(f.stops()[stop])
                box.addView(pk, lp(MP, WC, t = 14))
            }
            K_AUTO -> {
                val auto = valueOf(s) == 0
                box.addView(
                    SettingsUi.chipRow(this, listOf(tr("Otomatik"), tr("Elle seç")), if (auto) 0 else 1) { i ->
                        setValue(s, if (i == 0) 0 else autoColor(s, ThemeResolve.resolve(work)))
                        edited(true)
                    },
                    lp(MP, WC)
                )
                if (auto) {
                    box.addView(label(tr("Renk, zemine göre kendiliğinden seçilir ve hep okunur."), 12f, C.TEXT2), lp(MP, WC, t = 10))
                } else {
                    pk.setColor(valueOf(s))
                    box.addView(pk, lp(MP, WC, t = 14))
                }
            }
            else -> {
                pk.setColor(valueOf(s))
                box.addView(pk, lp(MP, WC))
            }
        }
        return box
    }

    private fun small(text: String): TextView = label(text, 12f, C.TEXT2, true)

    private fun onPick(s: Slot, c: Int) {
        if (s.kind == K_FILL) setStop(fillOf(s), stop, c) else setValue(s, c)
        edited(false)
    }

    private fun setGradient(f: Fill, on: Boolean) {
        if (on == f.gradient) return
        if (on) {
            f.gradient = true
            f.c2 = deriveSecond(f.c1)
            f.c3 = 0
            f.dir = 4
        } else {
            f.gradient = false
            f.c2 = f.c1
            f.c3 = 0
        }
        stop = 0
        edited(true)
    }

    private fun setStops(f: Fill, n: Int) {
        if (n == 3 && f.c3 == 0) {
            f.c3 = f.c2
            f.c2 = Col.mix(f.c1, f.c3, 0.5)
        } else if (n == 2 && f.c3 != 0) {
            f.c2 = f.c3
            f.c3 = 0
            if (stop > 1) stop = 1
        } else {
            return
        }
        edited(true)
    }

    private fun dirGrid(f: Fill): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        for (r in 0 until 2) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            for (k in 0 until 4) {
                val i = r * 4 + k
                val outer = FrameLayout(this)
                outer.setPadding(dp(3), dp(3), dp(3), dp(3))
                outer.isClickable = true
                outer.contentDescription = dirName(i)
                val inner = View(this)
                outer.addView(inner, FrameLayout.LayoutParams(MP, MP))
                outer.setOnClickListener {
                    f.dir = i
                    edited(false)
                }
                row.addView(outer, lp(0, dp(52), weight = 1f))
                dirOuter.add(outer)
                dirInner.add(inner)
            }
            box.addView(row, lp(MP, WC))
        }
        return box
    }

    private fun stopRow(f: Fill): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val n = f.stops().size
        for (i in 0 until n) {
            val outer = FrameLayout(this)
            outer.setPadding(dp(3), dp(3), dp(3), dp(3))
            outer.isClickable = true
            outer.contentDescription = trf("%d. renk", i + 1)
            val inner = View(this)
            outer.addView(inner, FrameLayout.LayoutParams(MP, MP))
            outer.setOnClickListener {
                stop = i
                styleStops()
                picker?.setColor(f.stops()[i])
            }
            row.addView(outer, lp(dp(60), dp(60), r = 8))
            stopOuter.add(outer)
            stopInner.add(inner)
        }
        return row
    }

    private fun styleStops() {
        val f = activeFill ?: return
        val st = f.stops()
        for (i in stopInner.indices) {
            if (i >= st.size) break
            stopInner[i].background = solidShape(st[i], dpf(10f), line(), dp(1))
            stopOuter[i].background = if (i == stop) solidShape(Color.TRANSPARENT, dpf(13f), C.ink(C.VIOLET), dp(2)) else null
        }
    }

    private fun styleDirs() {
        val f = activeFill ?: return
        val st = f.stops()
        val c3 = if (st.size > 2) st[2] else 0
        for (i in dirInner.indices) {
            dirInner[i].background = fillDrawable(Fill.grad(st[0], st[1], i, c3), dpf(8f))
            dirOuter[i].background = if (i == f.dir) solidShape(Color.TRANSPARENT, dpf(11f), C.ink(C.VIOLET), dp(2)) else null
        }
    }

    // ---------- güncelleme ----------

    /** Bir renk/ayar değişti. [rebuild]: yapı değiştiyse listeyi baştan kur; değilse sadece görünenleri tazele (sürüklerken). */
    private fun edited(rebuild: Boolean) {
        dirty = true
        work.name = CUSTOM
        if (rebuild) renderList() else refreshLight()
        preview.show(work)
    }

    private fun refreshLight() {
        val r = ThemeResolve.resolve(work)
        for (s in Slot.values()) {
            headSwatch[s]?.background = swatchBg(s, r)
            val v = valueText(s)
            headSub[s]?.text = tr(s.hint) + "\n" + v
        }
        styleStops()
        styleDirs()
        styleTiles()
        renderWarnings()
    }

    private fun warnText(w: ThemeWarn): String = when (w.code) {
        ThemeWarn.TEXT_ON_BG -> trf("Yazı, arka planda zor okunuyor (kontrast %.1f; en az 4,5 olmalı)", w.ratio)
        ThemeWarn.TEXT_ON_CARD -> trf("Yazı, kartların üstünde zor okunuyor (kontrast %.1f; en az 4,5 olmalı)", w.ratio)
        ThemeWarn.TEXT2_ON_CARD -> trf("Soluk yazı kartlarda neredeyse görünmüyor (kontrast %.1f; en az 3 olmalı)", w.ratio)
        ThemeWarn.ACCENT_ON_BG -> trf("Vurgu rengi arka plandan ayırt edilemiyor (kontrast %.1f)", w.ratio)
        ThemeWarn.ACCENT_TEXT -> trf("Düğme yazısı, vurgu renginin üstünde zor okunuyor (kontrast %.1f)", w.ratio)
        ThemeWarn.SURFACE2_ON_CARD -> tr("İkinci yüzey kartlardan ayırt edilemiyor; seçilmemiş düğmeler kaybolabilir")
        else -> ""
    }

    private fun renderWarnings() {
        val box = warnBox ?: return
        box.removeAllViews()
        val ws = ThemeResolve.warnings(work)
        if (ws.isEmpty()) {
            box.addView(noteRow(Ico.CHECK, C.ink(C.GREEN), tr("Her şey rahat okunuyor.")), lp(MP, WC))
            return
        }
        for ((n, w) in ws.withIndex()) box.addView(noteRow(Ico.INFO, C.ink(C.AMBER), warnText(w)), lp(MP, WC, t = if (n == 0) 0 else 10))
        val textRelated = ws.any { it.code == ThemeWarn.TEXT_ON_BG || it.code == ThemeWarn.TEXT_ON_CARD || it.code == ThemeWarn.TEXT2_ON_CARD }
        if (textRelated && (work.text != 0 || work.text2 != 0)) {
            val fix = button(tr("Yazı renklerini otomatik yap"), C.SURFACE2, C.TEXT)
            fix.setOnClickListener {
                ThemeResolve.autoFix(work)
                edited(true)
            }
            box.addView(fix, lp(MP, WC, t = 12))
        }
    }

    private fun noteRow(ico: Ico, tint: Int, text: String): View {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.addView(IconView(this, ico, tint), lp(dp(20), dp(20), t = 1))
        r.addView(label(text, 13f, C.TEXT), lp(0, WC, l = 10, weight = 1f))
        return r
    }

    // ---------- uygula / geri dön ----------

    private fun apply() {
        val ws = ThemeResolve.warnings(work)
        val unreadable = ws.any { (it.code == ThemeWarn.TEXT_ON_BG || it.code == ThemeWarn.TEXT_ON_CARD) && it.ratio < 3.0 }
        if (unreadable) {
            if (work.text != 0 || work.text2 != 0) {
                confirmDialog(
                    this, tr("Yazılar okunamaz"),
                    tr("Seçtiğin yazı renkleri zeminle karışıyor. Yazı renklerini otomatik yapayım mı?"),
                    tr("Otomatik yap"), C.VIOLET, Color.WHITE
                ) {
                    ThemeResolve.autoFix(work)
                    edited(true)
                    if (ThemeResolve.warnings(work).any { (it.code == ThemeWarn.TEXT_ON_BG || it.code == ThemeWarn.TEXT_ON_CARD) && it.ratio < 3.0 }) tooWide()
                }
            } else {
                tooWide()
            }
            return
        }
        Prefs.themeSpec = work.encode()
        finish()
    }

    private fun tooWide() {
        val s = Sheet(this, false)
        s.title(tr("Renkler çok uzak"))
        s.text(tr("Arka plan ya da kart renkleri birbirinden o kadar farklı ki hiçbir yazı rengi hepsinde okunmaz. Geçişin renklerini birbirine yaklaştır."))
        s.button(tr("Tamam"), C.VIOLET, Color.WHITE) { s.dismiss() }
        s.show()
    }

    private fun resetToStandard() {
        confirmDialog(
            this, tr("Standart temaya dönülsün mü?"),
            tr("Kendi temanın renkleri silinir. Sistem / Açık / Koyu seçimin geçerli olur."),
            tr("Evet, dön"), C.ROSE_D, Color.WHITE
        ) {
            Prefs.themeSpec = ""
            finish()
        }
    }
}
