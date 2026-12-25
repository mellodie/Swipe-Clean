package com.swipeclean.app

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Renk matematiği (Android'e bağlı değil; testlenebilir). Renkler ARGB Int. */
object Col {
    const val WHITE = -1 // 0xFFFFFFFF
    val INK: Int = argb(0x0B, 0x0B, 0x0F)

    fun argb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    fun r(c: Int): Int = (c shr 16) and 0xFF
    fun g(c: Int): Int = (c shr 8) and 0xFF
    fun b(c: Int): Int = c and 0xFF

    private fun lin(v: Int): Double {
        val x = v / 255.0
        return if (x <= 0.03928) x / 12.92 else ((x + 0.055) / 1.055).pow(2.4)
    }

    /** WCAG göreli parlaklık (0 = siyah, 1 = beyaz). */
    fun lum(c: Int): Double = 0.2126 * lin(r(c)) + 0.7152 * lin(g(c)) + 0.0722 * lin(b(c))

    /** WCAG kontrast oranı (1..21). */
    fun contrast(a: Int, b: Int): Double {
        val la = lum(a)
        val lb = lum(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    fun minContrast(c: Int, stops: List<Int>): Double {
        var m = 21.0
        for (s in stops) m = min(m, contrast(c, s))
        return m
    }

    /** [t]=0 → a, [t]=1 → b */
    fun mix(a: Int, b: Int, t: Double): Int {
        val k = t.coerceIn(0.0, 1.0)
        return argb(
            (r(a) + (r(b) - r(a)) * k).toInt(),
            (g(a) + (g(b) - g(a)) * k).toInt(),
            (b(a) + (b(b) - b(a)) * k).toInt()
        )
    }

    fun average(stops: List<Int>): Int {
        if (stops.isEmpty()) return 0xFF000000.toInt()
        var rr = 0
        var gg = 0
        var bb = 0
        for (s in stops) {
            rr += r(s)
            gg += g(s)
            bb += b(s)
        }
        return argb(rr / stops.size, gg / stops.size, bb / stops.size)
    }

    /** h: 0..360, s: 0..1, v: 0..1 */
    fun toHsv(c: Int): FloatArray {
        val rf = r(c) / 255f
        val gf = g(c) / 255f
        val bf = b(c) / 255f
        val mx = max(rf, max(gf, bf))
        val mn = min(rf, min(gf, bf))
        val d = mx - mn
        var h = 0f
        if (d > 0f) {
            h = when (mx) {
                rf -> ((gf - bf) / d) % 6f
                gf -> (bf - rf) / d + 2f
                else -> (rf - gf) / d + 4f
            } * 60f
            if (h < 0f) h += 360f
        }
        val s = if (mx <= 0f) 0f else d / mx
        return floatArrayOf(h, s, mx)
    }

    fun fromHsv(h: Float, s: Float, v: Float): Int {
        val hh = ((h % 360f) + 360f) % 360f / 60f
        val ss = s.coerceIn(0f, 1f)
        val vv = v.coerceIn(0f, 1f)
        val i = hh.toInt()
        val f = hh - i
        val p = vv * (1f - ss)
        val q = vv * (1f - ss * f)
        val t = vv * (1f - ss * (1f - f))
        val (rf, gf, bf) = when (i % 6) {
            0 -> Triple(vv, t, p)
            1 -> Triple(q, vv, p)
            2 -> Triple(p, vv, t)
            3 -> Triple(p, q, vv)
            4 -> Triple(t, p, vv)
            else -> Triple(vv, p, q)
        }
        return argb(Math.round(rf * 255f), Math.round(gf * 255f), Math.round(bf * 255f))
    }

    fun hex(c: Int): String = "#" + "%02X%02X%02X".format(r(c), g(c), b(c))

    /** "#RRGGBB", "RRGGBB", "#RGB" kabul eder; geçersizse null. */
    fun parseHex(s: String): Int? {
        var t = s.trim().removePrefix("#")
        if (t.length == 3) t = "" + t[0] + t[0] + t[1] + t[1] + t[2] + t[2]
        if (t.length != 6) return null
        for (ch in t) if (ch !in '0'..'9' && ch !in 'a'..'f' && ch !in 'A'..'F') return null
        val v = t.toInt(16)
        return argb((v shr 16) and 0xFF, (v shr 8) and 0xFF, v and 0xFF)
    }

    /** [c] rengini, [stops] zeminlerinin hepsinde en az [min] kontrastla okunacak şekilde açar/koyulaştırır. */
    fun readableOn(c: Int, stops: List<Int>, min: Double = 4.5): Int {
        if (minContrast(c, stops) >= min) return c
        var sum = 0.0
        for (s in stops) sum += lum(s)
        // zemin koyuysa önce açmayı, açıksa önce koyulaştırmayı dene; olmazsa öbür yönü
        val dirs = if (sum / max(1, stops.size) < 0.4) listOf(WHITE, INK) else listOf(INK, WHITE)
        for (toward in dirs) {
            for (i in 1..14) {
                val cur = mix(c, toward, i * 0.07)
                if (minContrast(cur, stops) >= min) return cur
            }
        }
        return if (minContrast(WHITE, stops) >= minContrast(INK, stops)) WHITE else INK
    }

    /** Dolgu rengi [stops] üstüne yazılacak yazı/ikon rengi: tercihen beyaz; olmazsa koyu; ikisi de yetmezse daha iyisi. */
    fun onColor(stops: List<Int>): Int {
        val w = minContrast(WHITE, stops)
        val k = minContrast(INK, stops)
        return if (w >= 4.5) WHITE else if (k >= 4.5) INK else if (w >= k) WHITE else INK
    }

    /** [c] rengini, [on] yazısıyla en az [min] kontrast verene dek koyulaştırır (dolu düğme zemini için). */
    fun darkenFor(c: Int, on: Int, min: Double = 4.5): Int {
        if (contrast(c, on) >= min) return c
        for (i in 1..16) {
            val cur = mix(c, 0xFF000000.toInt(), i * 0.05)
            if (contrast(cur, on) >= min) return cur
        }
        return mix(c, 0xFF000000.toInt(), 0.8)
    }
}

/** Bir dolgu: düz renk ya da 2-3 renkli doğrusal geçiş. [c3] = 0: üçüncü renk yok. */
class Fill(var gradient: Boolean, var c1: Int, var c2: Int, var c3: Int, var dir: Int) {
    companion object {
        const val DIRS = 8

        fun solid(c: Int) = Fill(false, c, c, 0, 0)

        fun grad(a: Int, b: Int, dir: Int = 4, c: Int = 0) = Fill(true, a, b, c, dir)

        fun decode(s: String): Fill? {
            val p = s.split(',')
            if (p.size != 5) return null
            val g = p[0] == "1"
            val a = hexInt(p[1]) ?: return null
            val b = hexInt(p[2]) ?: return null
            val c = hexInt(p[3]) ?: return null
            val d = p[4].toIntOrNull() ?: return null
            return Fill(g, a, b, c, d.coerceIn(0, DIRS - 1))
        }
    }

    /** Boyanacak renkler sırayla (düz ise tek renk). */
    fun stops(): List<Int> = if (!gradient) listOf(c1) else if (c3 != 0) listOf(c1, c2, c3) else listOf(c1, c2)

    /** Tek bir renk gereken yerler için temsilci renk (geçişte ortalama). */
    fun mid(): Int = if (!gradient) c1 else Col.average(stops())

    fun copy() = Fill(gradient, c1, c2, c3, dir)

    fun encode(): String = (if (gradient) "1" else "0") + "," + hexStr(c1) + "," + hexStr(c2) + "," + hexStr(c3) + "," + dir
}

internal fun hexStr(c: Int): String = Integer.toHexString(c)

internal fun hexInt(s: String): Int? = try { java.lang.Long.parseLong(s, 16).toInt() } catch (e: Exception) { null }

/**
 * Özel tema. 0 olan renkler "otomatik" demektir (yazı ve ikincil yüzey zemine göre hesaplanır).
 * Düz / geçişli dolgu: [bg] arka plan, [card] kartlar ve çubuklar, [accent] düğmeler ve vurgu.
 */
class ThemeSpec(
    var name: String,
    var bg: Fill,
    var card: Fill,
    var accent: Fill,
    var surface2: Int,
    var text: Int,
    var text2: Int,
    var green: Int,
    var rose: Int,
    var amber: Int,
    var pink: Int,
    var blue: Int
) {
    fun copy() = ThemeSpec(name, bg.copy(), card.copy(), accent.copy(), surface2, text, text2, green, rose, amber, pink, blue)

    fun encode(): String = listOf(
        "v1", name.replace(';', ' ').replace(',', ' '), bg.encode(), card.encode(), accent.encode(),
        hexStr(surface2), hexStr(text), hexStr(text2), hexStr(green), hexStr(rose), hexStr(amber), hexStr(pink), hexStr(blue)
    ).joinToString(";")

    companion object {
        val DEF_GREEN: Int = 0xFF34D399.toInt()
        val DEF_ROSE: Int = 0xFFF43F5E.toInt()
        val DEF_AMBER: Int = 0xFFFBBF24.toInt()
        val DEF_PINK: Int = 0xFFFF5C8A.toInt()
        val DEF_BLUE: Int = 0xFF2F80FF.toInt()
        val DEF_VIOLET: Int = 0xFF6D4CFF.toInt()

        fun decode(s: String): ThemeSpec? {
            val p = s.split(';')
            if (p.size != 13 || p[0] != "v1") return null
            val bg = Fill.decode(p[2]) ?: return null
            val card = Fill.decode(p[3]) ?: return null
            val ac = Fill.decode(p[4]) ?: return null
            val n = IntArray(8)
            for (i in 0 until 8) n[i] = hexInt(p[5 + i]) ?: return null
            return ThemeSpec(p[1], bg, card, ac, n[0], n[1], n[2], n[3], n[4], n[5], n[6], n[7])
        }
    }
}

/** Hazır temalar. Adlar Türkçe anahtar; arayüzde tr() ile gösterilir. */
object Presets {
    private fun c(v: Long): Int = v.toInt()

    fun darkDefault() = ThemeSpec(
        trKey("Koyu"), Fill.solid(c(0xFF0B0D12)), Fill.solid(c(0xFF151823)), Fill.solid(ThemeSpec.DEF_VIOLET),
        c(0xFF232736), 0, 0, ThemeSpec.DEF_GREEN, ThemeSpec.DEF_ROSE, ThemeSpec.DEF_AMBER, ThemeSpec.DEF_PINK, ThemeSpec.DEF_BLUE
    )

    fun lightDefault() = ThemeSpec(
        trKey("Açık"), Fill.solid(c(0xFFF3F4F9)), Fill.solid(c(0xFFFFFFFF)), Fill.solid(ThemeSpec.DEF_VIOLET),
        c(0xFFE6E8F0), 0, 0, ThemeSpec.DEF_GREEN, ThemeSpec.DEF_ROSE, ThemeSpec.DEF_AMBER, ThemeSpec.DEF_PINK, ThemeSpec.DEF_BLUE
    )

    fun forMode(dark: Boolean) = if (dark) darkDefault() else lightDefault()

    fun all(): List<ThemeSpec> {
        val out = ArrayList<ThemeSpec>()
        out.add(darkDefault())
        out.add(lightDefault())
        out.add(
            ThemeSpec(
                trKey("AMOLED siyah"), Fill.solid(c(0xFF000000)), Fill.solid(c(0xFF0B0B0E)), Fill.solid(ThemeSpec.DEF_VIOLET),
                c(0xFF1A1B22), 0, 0, ThemeSpec.DEF_GREEN, ThemeSpec.DEF_ROSE, ThemeSpec.DEF_AMBER, ThemeSpec.DEF_PINK, ThemeSpec.DEF_BLUE
            )
        )
        out.add(
            ThemeSpec(
                trKey("Gece mavisi"), Fill.grad(c(0xFF0A1022), c(0xFF1A2B5E), 4), Fill.solid(c(0xFF121B36)),
                Fill.grad(c(0xFF1E6AE0), c(0xFF5A46E6), 2), c(0xFF202C50), 0, 0,
                ThemeSpec.DEF_GREEN, ThemeSpec.DEF_ROSE, ThemeSpec.DEF_AMBER, ThemeSpec.DEF_PINK, ThemeSpec.DEF_BLUE
            )
        )
        out.add(
            ThemeSpec(
                trKey("Gün batımı"), Fill.grad(c(0xFF1B0B2E), c(0xFF4A1458), 0, c(0xFF8A2350)), Fill.solid(c(0xFF2A1240)),
                Fill.grad(c(0xFFFF7A59), c(0xFFFF3D81), 2), c(0xFF3E1F57), 0, 0,
                ThemeSpec.DEF_GREEN, c(0xFFFF4D6D), ThemeSpec.DEF_AMBER, ThemeSpec.DEF_PINK, ThemeSpec.DEF_BLUE
            )
        )
        out.add(
            ThemeSpec(
                trKey("Orman"), Fill.grad(c(0xFF06140E), c(0xFF123524), 0), Fill.solid(c(0xFF0F2419)),
                Fill.grad(c(0xFF2FBF71), c(0xFF0E9F6E), 2), c(0xFF1B3A2B), 0, 0,
                c(0xFF4ADE80), ThemeSpec.DEF_ROSE, ThemeSpec.DEF_AMBER, ThemeSpec.DEF_PINK, ThemeSpec.DEF_BLUE
            )
        )
        out.add(
            ThemeSpec(
                trKey("Pastel"), Fill.grad(c(0xFFFDE7F3), c(0xFFE3E8FF), 4), Fill.solid(c(0xFFFFFFFF)),
                Fill.grad(c(0xFF7040F0), c(0xFFC0287C), 2), c(0xFFEDE7F6), 0, 0,
                ThemeSpec.DEF_GREEN, ThemeSpec.DEF_ROSE, ThemeSpec.DEF_AMBER, ThemeSpec.DEF_PINK, ThemeSpec.DEF_BLUE
            )
        )
        out.add(
            ThemeSpec(
                trKey("Okyanus"), Fill.grad(c(0xFFE0F2FE), c(0xFFECFDF5), 0), Fill.solid(c(0xFFFFFFFF)),
                Fill.grad(c(0xFF0369A1), c(0xFF0F766E), 2), c(0xFFDDEFF7), 0, 0,
                ThemeSpec.DEF_GREEN, ThemeSpec.DEF_ROSE, ThemeSpec.DEF_AMBER, ThemeSpec.DEF_PINK, ThemeSpec.DEF_BLUE
            )
        )
        return out
    }
}

/** Temanın hesaplanmış, uygulamada kullanılacak renkleri. */
class Resolved(
    val dark: Boolean,
    val bg: Int,
    val card: Int,
    val surface2: Int,
    val text: Int,
    val text2: Int,
    val onAccent: Int,
    val roseD: Int,
    val inkOnGreen: Int,
    val inkOnAmber: Int,
    val bgStops: List<Int>,
    val cardStops: List<Int>
)

/** Kontrast uyarısı: [code] hangi çiftin zayıf olduğunu, [ratio] ölçülen oranı verir. */
class ThemeWarn(val code: Int, val ratio: Double) {
    companion object {
        const val TEXT_ON_BG = 1
        const val TEXT_ON_CARD = 2
        const val TEXT2_ON_CARD = 3
        const val ACCENT_ON_BG = 4
        const val ACCENT_TEXT = 5
        const val SURFACE2_ON_CARD = 6
    }
}

object ThemeResolve {
    fun resolve(s: ThemeSpec): Resolved {
        val bgMid = s.bg.mid()
        val cardMid = s.card.mid()
        // geçişte ortadaki ton da (pencereler ve çubuklar ortalama rengi kullanır) kontrol edilir
        val bgStops = if (s.bg.gradient) s.bg.stops() + bgMid else s.bg.stops()
        val cardStops = if (s.card.gradient) s.card.stops() + cardMid else s.card.stops()
        val dark = Col.contrast(Col.WHITE, bgMid) >= Col.contrast(Col.INK, bgMid)
        val all = bgStops + cardStops

        val text = if (s.text != 0) s.text else {
            val cand = if (dark) 0xFFF3F4F8.toInt() else 0xFF14161F.toInt()
            if (Col.minContrast(cand, all) >= 4.5) cand
            else if (Col.minContrast(Col.WHITE, all) >= Col.minContrast(Col.INK, all)) Col.WHITE else Col.INK
        }
        val surface2 = if (s.surface2 != 0) s.surface2 else Col.mix(cardMid, text, 0.12)
        val text2 = if (s.text2 != 0) s.text2 else {
            val cand = if (dark) 0xFF9AA1B5.toInt() else 0xFF565D72.toInt()
            // seçilmemiş düğmelerin (ikinci yüzey) üstünde de okunmalı
            Col.readableOn(cand, all + surface2, 4.5)
        }
        val onAccent = Col.onColor(s.accent.stops())
        val roseD = if (s.rose == ThemeSpec.DEF_ROSE) 0xFFE11D48.toInt() else Col.darkenFor(s.rose, Col.WHITE, 4.5)
        return Resolved(
            dark, bgMid, cardMid, surface2, text, text2, onAccent, roseD,
            Col.onColor(listOf(s.green)), Col.onColor(listOf(s.amber)), bgStops, cardStops
        )
    }

    fun warnings(s: ThemeSpec): List<ThemeWarn> {
        val r = resolve(s)
        val out = ArrayList<ThemeWarn>()
        val tb = Col.minContrast(r.text, r.bgStops)
        if (tb < 4.5) out.add(ThemeWarn(ThemeWarn.TEXT_ON_BG, tb))
        val tc = Col.minContrast(r.text, r.cardStops)
        if (tc < 4.5) out.add(ThemeWarn(ThemeWarn.TEXT_ON_CARD, tc))
        val t2 = Col.minContrast(r.text2, r.cardStops)
        if (t2 < 3.0) out.add(ThemeWarn(ThemeWarn.TEXT2_ON_CARD, t2))
        val ab = Col.minContrast(s.accent.mid(), r.bgStops)
        if (ab < 1.5) out.add(ThemeWarn(ThemeWarn.ACCENT_ON_BG, ab))
        val at = Col.minContrast(r.onAccent, s.accent.stops())
        if (at < 4.5) out.add(ThemeWarn(ThemeWarn.ACCENT_TEXT, at))
        val sc = Col.contrast(r.surface2, r.card)
        if (sc < 1.08) out.add(ThemeWarn(ThemeWarn.SURFACE2_ON_CARD, sc))
        return out
    }

    /** Yazı renklerini otomatiğe alır (en sık görülen kontrast sorununun çaresi). */
    fun autoFix(s: ThemeSpec) {
        s.text = 0
        s.text2 = 0
    }
}
