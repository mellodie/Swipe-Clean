package com.swipeclean.app

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Bir günün kaydı: o gün kaç dosya incelendi ve o günkü hedef neydi. */
class DayRec(val day: Long, val n: Int, val goal: Int)

/** Hedefe göre tahmini bitiş planı. [days]: kaç gün sürer (bugün dahil), [finishDay]: bitiş günü. */
class Plan(val days: Int, val finishDay: Long)

class StreakInfo(
    val current: Int,
    val best: Int,
    val completed: Int,
    val missed: Int,
    val total: Int
)

enum class DayState { DONE, MISSED, TODAY, TODAY_DONE, NONE }

/**
 * Günlük hedef ve seri hesapları. Hepsi saf fonksiyon (Android'e bağlı değil), bu yüzden JVM'de test edildi.
 * Gün = yerel saate göre "epoch day".
 *
 * Kurallar:
 *  - Bir gün, o gün incelenen dosya sayısı hedefe ulaştıysa TAMAMLANDI.
 *  - Hedef açıkken geçmiş bir gün hedefe ulaşmadıysa KAÇIRILDI (hiç açılmayan günler dahil).
 *  - Bugün henüz bitmediyse seriyi bozmaz.
 *  - Hedefin açıldığı günden önceki günler ne tamamlandı ne kaçırıldı sayılır.
 */
object Goal {
    fun today(): Long = LocalDate.now().toEpochDay()

    fun plan(remaining: Int, goal: Int, doneToday: Int, today: Long): Plan? {
        if (goal <= 0) return null
        if (remaining <= 0) return Plan(0, today)
        val quotaLeft = maxOf(0, goal - doneToday)
        val afterToday = maxOf(0, remaining - quotaLeft)
        val extra = (afterToday + goal - 1) / goal
        val todayWork = quotaLeft > 0
        return Plan(extra + (if (todayWork) 1 else 0), today + extra)
    }

    /** [day] gününe ait hedef: o günün kaydı varsa onun hedefi, yoksa bundan önceki en yakın kaydın hedefi, yoksa şimdiki hedef. */
    private fun goalOn(day: Long, today: Long, current: Int, recs: Map<Long, DayRec>, last: Int): Int {
        if (day == today) return current
        val r = recs[day]
        return if (r != null && r.goal > 0) r.goal else last
    }

    fun stateOf(day: Long, today: Long, start: Long, goal: Int, recs: Map<Long, DayRec>): DayState {
        if (goal <= 0 || start <= 0L || day < start || day > today) return DayState.NONE
        val n = recs[day]?.n ?: 0
        if (day == today) return if (n >= goal) DayState.TODAY_DONE else DayState.TODAY
        // geçmiş gün: o günün hedefini bul
        var g = goal
        var d = start
        var last = goal
        while (d <= day) {
            g = goalOn(d, today, goal, recs, last)
            last = g
            d++
        }
        return if (n >= g) DayState.DONE else DayState.MISSED
    }

    fun info(today: Long, start: Long, goal: Int, recs: Map<Long, DayRec>): StreakInfo {
        var total = 0
        for (r in recs.values) total += r.n
        if (goal <= 0 || start <= 0L || start > today) return StreakInfo(0, 0, 0, 0, total)
        var run = 0
        var best = 0
        var done = 0
        var missed = 0
        var last = goal
        var d = start
        while (d < today) {
            val g = goalOn(d, today, goal, recs, last)
            last = g
            val n = recs[d]?.n ?: 0
            if (n >= g) {
                run++
                done++
                if (run > best) best = run
            } else {
                run = 0
                missed++
            }
            d++
        }
        val nt = recs[today]?.n ?: 0
        if (nt >= goal) {
            run++
            done++
            if (run > best) best = run
        }
        return StreakInfo(run, best, done, missed, total)
    }

    private val fmt: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("tr-TR"))

    fun dateText(day: Long): String = try { fmt.format(LocalDate.ofEpochDay(day)) } catch (e: Exception) { "" }
}
