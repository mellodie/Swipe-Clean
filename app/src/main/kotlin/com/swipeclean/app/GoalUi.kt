package com.swipeclean.app

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDate

/** Günlük hedef ekranları: ana sayfa kartı, takvim, ayar penceresi. Hesaplar [Goal] içinde (saf, test edilmiş). */
object GoalUi {
    private val PRESETS = intArrayOf(50, 100, 250, 500, 1000)
    private const val MAX_GOAL = 50000
    private val DAY_NAMES = arrayOf(trKey("Pzt"), trKey("Sal"), trKey("Çar"), trKey("Per"), trKey("Cum"), trKey("Cmt"), trKey("Paz"))

    private fun info(): StreakInfo = Goal.info(Goal.today(), Prefs.goalStart, Prefs.goal, Repo.days)

    /** Bitiş planı cümlesi; hedef kapalıysa null. */
    fun planText(remaining: Int, goal: Int): String? {
        if (goal <= 0) return null
        if (remaining <= 0) return tr("Hepsi incelendi. Tebrikler!")
        val pl = Goal.plan(remaining, goal, Repo.doneToday(), Goal.today()) ?: return null
        val days = trf("%s günde", fmtNum(pl.days))
        return trf("Günde %s dosyayla kalan %s dosya yaklaşık %s biter. Bitiş: %s.", fmtNum(goal), fmtNum(remaining), days, Goal.dateText(pl.finishDay))
    }

    // ---------- ana sayfa kartı ----------

    fun homeCard(a: Activity, onOpen: () -> Unit): View {
        val goal = Prefs.goal
        val card = a.cardBox(16)
        card.isClickable = true
        card.press()
        card.setOnClickListener { onOpen() }
        val row = LinearLayout(a)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        card.addView(row, a.lp(MP, WC))

        if (goal <= 0) {
            val badge = IconView(a, Ico.FLAME, C.ink(C.AMBER))
            badge.setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12))
            badge.background = circle(C.SURFACE2)
            row.addView(badge, a.lp(a.dp(48), a.dp(48)))
            val col = LinearLayout(a)
            col.orientation = LinearLayout.VERTICAL
            col.addView(a.label(tr("Günlük hedef koy"), 16f, C.TEXT, true), a.lp(MP, WC))
            col.addView(
                a.label(tr("Örnek: günde 500 dosya → 20.000 dosya 40 günde biter. Serini ve kaçırdığın günleri takip et."), 13f, C.TEXT2),
                a.lp(MP, WC, t = 4)
            )
            row.addView(col, a.lp(0, WC, l = 14, weight = 1f))
            row.addView(IconView(a, Ico.CHEVRON, C.TEXT2), a.lp(a.dp(24), a.dp(24), l = 6))
            card.contentDescription = tr("Günlük hedef koy")
            return card
        }

        val done = Repo.doneToday()
        val frac = if (goal > 0) done.toFloat() / goal else 0f
        val ringBox = FrameLayout(a)
        val ring = Ring(a)
        ring.value = frac
        ring.fill = if (done >= goal) C.GREEN else C.VIOLET
        ringBox.addView(ring, FrameLayout.LayoutParams(MP, MP))
        val pct = a.label(minOf(100, (frac * 100f).toInt()).toString() + "%", 14f, C.TEXT, true)
        val pl = FrameLayout.LayoutParams(WC, WC, Gravity.CENTER)
        ringBox.addView(pct, pl)
        row.addView(ringBox, a.lp(a.dp(64), a.dp(64)))

        val col = LinearLayout(a)
        col.orientation = LinearLayout.VERTICAL
        col.addView(a.label(trf("Bugün %s / %s", fmtNum(done), fmtNum(goal)), 17f, C.TEXT, true), a.lp(MP, WC))
        if (done >= goal) {
            col.addView(a.label(tr("Bugünkü hedef tamam"), 13f, C.ink(C.GREEN), true), a.lp(MP, WC, t = 4))
        } else {
            col.addView(a.label(trf("%s dosya kaldı", (goal - done).toString()), 13f, C.TEXT2), a.lp(MP, WC, t = 4))
        }
        val plan = planText(Repo.undecided(), goal)
        if (plan != null) {
            val pt = a.label(plan, 12f, C.TEXT2)
            pt.setLineSpacing(0f, 1.1f)
            col.addView(pt, a.lp(MP, WC, t = 6))
        }
        row.addView(col, a.lp(0, WC, l = 14, weight = 1f))

        val inf = info()
        val streak = LinearLayout(a)
        streak.orientation = LinearLayout.VERTICAL
        streak.gravity = Gravity.CENTER_HORIZONTAL
        val fl = IconView(a, Ico.FLAME, if (inf.current > 0) C.ink(C.AMBER) else C.TEXT2)
        fl.filled = inf.current > 0
        streak.addView(fl, a.lp(a.dp(26), a.dp(26)))
        streak.addView(a.label(inf.current.toString(), 18f, C.TEXT, true), a.lp(WC, WC, t = 2))
        streak.addView(a.label(tr("gün seri"), 11f, C.TEXT2), a.lp(WC, WC, t = 1))
        row.addView(streak, a.lp(WC, WC, l = 8))

        card.contentDescription = trf("Günlük hedef: bugün %s / %s. Seri %s gün. Düzenlemek için dokun.", done, goal, inf.current)
        return card
    }

    // ---------- istatistik kutuları ----------

    fun tile(ctx: Context, big: String, small: String, tint: Int): LinearLayout {
        val t = LinearLayout(ctx)
        t.orientation = LinearLayout.VERTICAL
        t.setPadding(ctx.dp(14), ctx.dp(12), ctx.dp(14), ctx.dp(12))
        t.background = rr(C.SURFACE2, ctx.dpf(16f))
        t.addView(ctx.label(big, 22f, tint, true), ctx.lp(MP, WC))
        t.addView(ctx.label(small, 12f, C.TEXT2), ctx.lp(MP, WC, t = 3))
        return t
    }

    /** Seri / en iyi seri / tamamlanan gün / kaçırılan gün. */
    fun statGrid(ctx: Context): View {
        val inf = info()
        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        val r1 = LinearLayout(ctx)
        r1.orientation = LinearLayout.HORIZONTAL
        r1.addView(tile(ctx, inf.current.toString(), tr("Şu anki seri (gün)"), C.ink(C.AMBER)), ctx.lp(0, WC, weight = 1f))
        r1.addView(tile(ctx, inf.best.toString(), tr("En uzun seri (gün)"), C.TEXT), ctx.lp(0, WC, l = 10, weight = 1f))
        val r2 = LinearLayout(ctx)
        r2.orientation = LinearLayout.HORIZONTAL
        r2.addView(tile(ctx, inf.completed.toString(), tr("Tamamlanan gün"), C.ink(C.GREEN)), ctx.lp(0, WC, weight = 1f))
        r2.addView(tile(ctx, inf.missed.toString(), tr("Kaçırılan gün"), C.ink(C.ROSE)), ctx.lp(0, WC, l = 10, weight = 1f))
        col.addView(r1, ctx.lp(MP, WC))
        col.addView(r2, ctx.lp(MP, WC, t = 10))
        return col
    }

    // ---------- takvim ----------

    private fun cell(ctx: Context, day: Long, today: Long, start: Long, goal: Int, recs: Map<Long, DayRec>): View {
        val f = FrameLayout(ctx)
        if (day > today) {
            f.visibility = View.INVISIBLE
            return f
        }
        val st = Goal.stateOf(day, today, start, goal, recs)
        val n = recs[day]?.n ?: 0
        val date = LocalDate.ofEpochDay(day)
        val r = ctx.dpf(12f)
        val g = if (day == today) goal else (recs[day]?.goal?.takeIf { it > 0 } ?: goal)
        val dateText = Goal.dateText(day)
        var status = ""
        when (st) {
            DayState.DONE -> {
                f.background = rr(C.GREEN, r)
                status = tr("tamamlandı")
            }
            DayState.TODAY_DONE -> {
                f.background = rr(C.GREEN, r, C.VIOLET, ctx.dp(2))
                status = tr("bugün, hedef tamam")
            }
            DayState.MISSED -> {
                f.background = rr((C.ROSE and 0x00FFFFFF) or 0x38000000, r)
                status = tr("kaçırıldı")
            }
            DayState.TODAY -> {
                f.background = rr(0, r, C.VIOLET, ctx.dp(2))
                status = tr("bugün, devam ediyor")
            }
            DayState.NONE -> {
                f.background = rr(C.SURFACE2, r)
                status = tr("hedef yoktu")
            }
        }
        when (st) {
            DayState.DONE, DayState.TODAY_DONE -> {
                val ic = IconView(ctx, Ico.CHECK, C.INK_ON_GREEN)
                ic.setPadding(ctx.dp(9), ctx.dp(9), ctx.dp(9), ctx.dp(9))
                f.addView(ic, FrameLayout.LayoutParams(MP, MP))
            }
            DayState.MISSED -> {
                val ic = IconView(ctx, Ico.CLOSE, C.ink(C.ROSE))
                ic.setPadding(ctx.dp(10), ctx.dp(10), ctx.dp(10), ctx.dp(10))
                f.addView(ic, FrameLayout.LayoutParams(MP, MP))
            }
            else -> {
                val t = ctx.label(date.dayOfMonth.toString(), 12f, if (st == DayState.TODAY) C.TEXT else C.TEXT2, st == DayState.TODAY)
                f.addView(t, FrameLayout.LayoutParams(WC, WC, Gravity.CENTER))
            }
        }
        val detail = if (st == DayState.NONE) {
            if (n > 0) trf("%s: %s dosya incelendi (hedef yoktu)", dateText, n) else trf("%s: hedef yoktu", dateText)
        } else {
            trf("%s: %s / %s dosya, %s", dateText, n, g, status)
        }
        f.contentDescription = detail
        f.isClickable = true
        f.setOnClickListener { ctx.toast(detail) }
        return f
    }

    private fun legendItem(ctx: Context, ico: Ico?, bg: Int, ring: Int, tint: Int, text: String): View {
        val l = LinearLayout(ctx)
        l.orientation = LinearLayout.HORIZONTAL
        l.gravity = Gravity.CENTER_VERTICAL
        val box = FrameLayout(ctx)
        box.background = if (ring != 0) rr(bg, ctx.dpf(7f), ring, ctx.dp(2)) else rr(bg, ctx.dpf(7f))
        if (ico != null) {
            val ic = IconView(ctx, ico, tint)
            ic.setPadding(ctx.dp(3), ctx.dp(3), ctx.dp(3), ctx.dp(3))
            box.addView(ic, FrameLayout.LayoutParams(MP, MP))
        }
        l.addView(box, ctx.lp(ctx.dp(18), ctx.dp(18)))
        l.addView(ctx.label(text, 12f, C.TEXT2), ctx.lp(WC, WC, l = 6))
        return l
    }

    /** Son [weeks] haftanın takvimi: tamamlanan, kaçırılan ve bugün. Renge ek olarak simge de kullanılır. */
    fun calendar(ctx: Context, weeks: Int = 8): View {
        val today = Goal.today()
        val start = Prefs.goalStart
        val goal = Prefs.goal
        val recs = Repo.days
        val dow = LocalDate.ofEpochDay(today).dayOfWeek.value - 1
        val first = today - dow - 7L * (weeks - 1)

        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL

        val head = LinearLayout(ctx)
        head.orientation = LinearLayout.HORIZONTAL
        for (nm in DAY_NAMES) {
            val t = ctx.label(nm, 11f, C.TEXT2)
            t.gravity = Gravity.CENTER
            head.addView(t, ctx.lp(0, WC, weight = 1f))
        }
        col.addView(head, ctx.lp(MP, WC, b = 4))

        for (w in 0 until weeks) {
            val row = LinearLayout(ctx)
            row.orientation = LinearLayout.HORIZONTAL
            for (d in 0 until 7) {
                val day = first + w * 7L + d
                row.addView(cell(ctx, day, today, start, goal, recs), ctx.lp(0, ctx.dp(40), 2, 2, 2, 2, 1f))
            }
            col.addView(row, ctx.lp(MP, WC))
        }

        val legend = LinearLayout(ctx)
        legend.orientation = LinearLayout.HORIZONTAL
        legend.addView(legendItem(ctx, Ico.CHECK, C.GREEN, 0, C.INK_ON_GREEN, tr("Tamamlandı")), ctx.lp(WC, WC))
        legend.addView(legendItem(ctx, Ico.CLOSE, (C.ROSE and 0x00FFFFFF) or 0x38000000, 0, C.ink(C.ROSE), tr("Kaçırıldı")), ctx.lp(WC, WC, l = 14))
        legend.addView(legendItem(ctx, null, 0, C.VIOLET, 0, tr("Bugün")), ctx.lp(WC, WC, l = 14))
        col.addView(legend, ctx.lp(MP, WC, t = 10))
        return col
    }

    // ---------- ayar penceresi ----------

    fun showSheet(a: Activity, onChanged: () -> Unit) {
        val s = Sheet(a)
        s.dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN)
        val remaining = Repo.undecided()
        val cur = Prefs.goal
        s.title(tr("Günlük hedef"), tr("Her gün en az bu kadar dosyayı incele. Uygulama bitiş gününü hesaplar."))

        if (cur > 0) {
            val done = Repo.doneToday()
            val m = Meter(a)
            m.value = if (cur > 0) done.toFloat() / cur else 0f
            m.fill = if (done >= cur) C.GREEN else C.VIOLET
            s.add(a.label(trf("Bugün: %s / %s", fmtNum(done), fmtNum(cur)), 14f, C.TEXT, true), 16)
            s.add(m, 8)
            (m.layoutParams as LinearLayout.LayoutParams).height = a.dp(8)
        }

        val et = EditText(a)
        et.inputType = InputType.TYPE_CLASS_NUMBER
        et.filters = arrayOf<InputFilter>(InputFilter.LengthFilter(5))
        et.setSingleLine()
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        et.setTextColor(C.TEXT)
        et.setHintTextColor(C.TEXT2)
        et.hint = tr("Günlük hedef (dosya sayısı)")
        et.minimumHeight = a.dp(52)
        et.setPadding(a.dp(16), a.dp(12), a.dp(16), a.dp(12))
        et.background = rr(C.SURFACE2, a.dpf(16f))
        et.imeOptions = EditorInfo.IME_ACTION_DONE
        et.contentDescription = tr("Günlük hedef dosya sayısı")
        if (cur > 0) et.setText(cur.toString())

        val chips = ArrayList<TextView>()
        val chipRow = LinearLayout(a)
        chipRow.orientation = LinearLayout.HORIZONTAL
        for (p in PRESETS) {
            val c = a.chip(fmtNum(p), p == cur)
            c.setOnClickListener { et.setText(p.toString()); et.setSelection(et.text.length) }
            chips.add(c)
            chipRow.addView(c, a.lp(WC, WC, r = 8))
        }
        val hs = HorizontalScrollView(a)
        hs.isHorizontalScrollBarEnabled = false
        hs.addView(chipRow)
        s.add(hs, 16)
        s.add(et, 12)

        val plan = a.label("", 13f, C.TEXT2)
        plan.setLineSpacing(0f, 1.15f)
        s.add(plan, 12)

        val save = a.button(tr("Kaydet"), C.VIOLET, Color.WHITE)
        fun valueNow(): Int = et.text.toString().toIntOrNull() ?: 0
        fun refresh() {
            val g = valueNow()
            for (i in chips.indices) a.styleChip(chips[i], PRESETS[i] == g)
            plan.text = when {
                g <= 0 -> tr("Bir sayı yaz ya da yukarıdan seç. Örnek: 500 yazarsan 20.000 dosya 40 günde biter.")
                g > MAX_GOAL -> trf("En fazla %s yazabilirsin.", fmtNum(MAX_GOAL))
                else -> planText(remaining, g) ?: ""
            }
            save.alpha = if (g in 1..MAX_GOAL) 1f else 0.4f
        }
        et.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { refresh() }
        })
        refresh()

        save.setOnClickListener {
            val g = valueNow()
            if (g !in 1..MAX_GOAL) {
                a.toast(trf("1 ile %s arasında bir sayı yaz", fmtNum(MAX_GOAL)))
            } else {
                Prefs.applyGoal(g)
                Repo.stampGoalToday()
                s.dismiss()
                a.toast(trf("Günlük hedef: %s dosya", fmtNum(g)))
                onChanged()
            }
        }
        s.add(save, 14)

        if (cur > 0) {
            s.add(a.sectionTitle(tr("Son 8 hafta")), 22)
            s.add(calendar(a), 10)
            s.add(statGrid(a), 16)
            s.button(tr("Hedefi kapat"), C.SURFACE2, C.ink(C.ROSE)) {
                confirmDialog(
                    a, tr("Hedef kapatılsın mı?"),
                    tr("Seri sıfırlanır. Hedefi sonra yeniden açarsan seri o günden başlar. Dosyalarına ve kararlarına dokunulmaz."),
                    tr("Evet, kapat"), C.ROSE_D, Color.WHITE
                ) {
                    Prefs.applyGoal(0)
                    s.dismiss()
                    onChanged()
                }
            }
        }
        s.body.isFocusableInTouchMode = true
        s.body.requestFocus()
        s.show()
    }
}
