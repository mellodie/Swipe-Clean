package com.swipeclean.app

import java.util.Locale

/**
 * Dil desteği. Arayüz metinleri Türkçe yazılır; tr("...") bu metni İngilizce seçiliyse sözlükten çevirir.
 * Sözlükte yoksa Türkçe metin aynen gösterilir (hiçbir zaman boş ya da çökme olmaz).
 */
object I18n {
    const val SYSTEM = 0
    const val TR = 1
    const val EN = 2

    @Volatile var mode = SYSTEM
    @Volatile var systemIsTurkish = true

    val isEn: Boolean
        get() = when (mode) {
            EN -> true
            TR -> false
            else -> !systemIsTurkish
        }

    val locale: Locale
        get() = if (isEn) Locale.ENGLISH else Locale("tr", "TR")

    /** Uygulama açılırken bir kez: kayıtlı seçim + telefonun dili. */
    fun init(savedMode: Int, systemLanguage: String) {
        mode = if (savedMode == TR || savedMode == EN) savedMode else SYSTEM
        systemIsTurkish = systemLanguage.lowercase(Locale.ROOT).startsWith("tr")
    }
}

/** Türkçe metni, seçili dile çevirir. */
fun tr(s: String): String {
    if (!I18n.isEn) return s
    return EnDict.get(s) ?: s
}

/**
 * Çevirisi SONRA yapılacak metni işaretler (kendisi hiçbir şey yapmaz, metni aynen verir).
 * Örnek: sabit bir listedeki ya da enum içindeki Türkçe metin, ekranda gösterilirken tr(...) ile çevrilir.
 * Çeviri sözlüğü testi bu işaretli metinleri de kontrol eder.
 */
fun trKey(s: String): String = s

private val PLURAL = Regex("\\{(\\d):([^|}]*)\\|([^}]*)\\}")

private fun isOne(a: Any?): Boolean = when (a) {
    is Number -> a.toDouble() == 1.0
    is String -> a == "1"
    else -> false
}

/** İngilizce şablondaki {0:file|files} kalıbını, 0. değer 1 ise ilk, değilse ikinci biçimle değiştirir. */
private fun plural(t: String, args: Array<out Any?>): String =
    PLURAL.replace(t) { m ->
        val i = m.groupValues[1].toInt()
        if (i < args.size && isOne(args[i])) m.groupValues[2] else m.groupValues[3]
    }

/**
 * Şablonlu metin: tr() ile çevirir, sonra %s / %d / %.1f yerlerine değerleri koyar.
 * İngilizce şablonda "{0:file|files}" çoğul kalıbı kullanılabilir (0. değer 1 ise "file").
 */
fun trf(template: String, vararg args: Any?): String {
    val en = I18n.isEn
    val t0 = if (en) (EnDict.get(template) ?: template) else template
    val t = if (en && t0.indexOf('{') >= 0) plural(t0, args) else t0
    return try {
        String.format(I18n.locale, t, *args)
    } catch (e: Exception) {
        // çeviri şablonu bozuksa (örn. eksik %d) çökme yerine Türkçe şablona dön
        try { String.format(Locale("tr", "TR"), template, *args) } catch (e2: Exception) { template }
    }
}
