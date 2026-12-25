package com.swipeclean.app

import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * Sayı, tarih, süre ve büyük harf biçimleri. Hepsi telefonun dilini değil, uygulamada seçili dili izler
 * (Türkçe: 1.234 · 25 Ara 2026 · "BİLGİ", English: 1,234 · Dec 25, 2026 · "INFO").
 * Android'e bağlı değildir; bu yüzden bilgisayarda da test edilir.
 */
private val TR_LOCALE: Locale = Locale.forLanguageTag("tr-TR")
private val DATE_TR: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", TR_LOCALE)
private val DATE_EN: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH)
private val LONG_TR: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", TR_LOCALE)
private val LONG_EN: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH)

/** 20000 -> "20.000" (Türkçe) ya da "20,000" (English). */
fun fmtNum(n: Int): String = NumberFormat.getIntegerInstance(I18n.locale).format(n.toLong())

/** "25 Ara 2026" ya da "Dec 25, 2026". Geçersiz değerde boş metin. */
fun fmtDate(ms: Long): String =
    try { (if (I18n.isEn) DATE_EN else DATE_TR).format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())) } catch (e: Exception) { "" }

/** "25 Aralık 2026" ya da "December 25, 2026" (gün numarası: 1970-01-01'den beri geçen gün). */
fun fmtDateLong(epochDay: Long): String =
    try { (if (I18n.isEn) LONG_EN else LONG_TR).format(LocalDate.ofEpochDay(epochDay)) } catch (e: Exception) { "" }

/** Süre: "1:05". Rakamlar telefonun dilinden bağımsız hep 0-9 yazılır. */
fun fmtDur(ms: Long): String {
    val s = ms / 1000
    return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
}

/** Ay başlığı: anahtar = yıl*100 + ay (örn. 202612) -> "Aralık 2026" ya da "December 2026". */
fun monthTitle(key: Int): String {
    if (key % 100 !in 1..12) return key.toString()   // bozuk anahtarda çökme yerine sayıyı göster
    val loc = I18n.locale
    val name = Month.of(key % 100).getDisplayName(TextStyle.FULL_STANDALONE, loc)
    return name.replaceFirstChar { it.titlecase(loc) } + " " + (key / 100)
}

/** Seçili dile göre büyük harf: Türkçede i -> İ, İngilizcede i -> I. */
fun upperCase(s: String): String = s.uppercase(I18n.locale)
